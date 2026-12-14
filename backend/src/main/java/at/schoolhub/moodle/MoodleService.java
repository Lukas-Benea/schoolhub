package at.schoolhub.moodle;

import at.schoolhub.common.ApiException;
import at.schoolhub.common.CryptoService;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.files.ContentTypes;
import at.schoolhub.files.FileStorage;
import at.schoolhub.moodle.MoodleDtos.AssignmentDetail;
import at.schoolhub.moodle.MoodleDtos.AssignmentDto;
import at.schoolhub.moodle.MoodleDtos.AssignmentList;
import at.schoolhub.moodle.MoodleDtos.CachedAssignment;
import at.schoolhub.moodle.MoodleDtos.ConnectRequest;
import at.schoolhub.moodle.MoodleDtos.FileDto;
import at.schoolhub.moodle.MoodleDtos.Status;
import at.schoolhub.moodle.MoodleModels.Assignment;
import at.schoolhub.moodle.MoodleModels.Course;
import at.schoolhub.moodle.MoodleModels.MoodleLogin;
import at.schoolhub.moodle.MoodleModels.SiteInfo;
import at.schoolhub.moodle.MoodleModels.Submission;
import at.schoolhub.moodle.MoodleModels.UploadFile;
import at.schoolhub.untis.UntisCache;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import com.fasterxml.jackson.core.type.TypeReference;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Moodle-Anbindung: verbinden, Aufgaben mit eigenem Abgabestand anzeigen, Dateien als Entwurf
 * hochladen und endgültig abgeben. Die Aufgabenliste wird höchstens alle 15 Minuten neu geholt
 * (nach eigenen Änderungen sofort).
 */
@ApplicationScoped
public class MoodleService {

    static final String CACHE_KEY = "moodle:assignments";
    private static final TypeReference<List<CachedAssignment>> LIST = new TypeReference<>() {
    };
    private static final TypeReference<List<Course>> COURSES = new TypeReference<>() {
    };
    private static final TypeReference<List<MoodleModels.Section>> SECTIONS = new TypeReference<>() {
    };
    static final String COURSES_KEY = "moodle:courses";

    @Inject
    MoodleGatewaySelector moodle;
    @Inject
    CryptoService crypto;
    @Inject
    UntisCache cache;
    @Inject
    FileStorage storage;
    @Inject
    TimeProvider time;

    // ── Verbindung ────────────────────────────────────────────

    public Status status(AppUser me) {
        MoodleAccount a = QuarkusTransaction.requiringNew().call(() -> MoodleAccount.findById(me.id));
        return new Status(moodle.isMock() ? "mock" : "real", a != null, a == null ? null : a.baseUrl, moodle.defaultUrl(),
                a == null ? null : a.siteName, a == null ? null : a.fullName, a == null ? null : a.connectedAt);
    }

    public Status connect(AppUser me, ConnectRequest req) {
        if (me.role == Role.ADMIN) throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", "Admin-Konten verbinden kein Moodle.");
        String baseUrl = moodle.isMock() ? moodle.defaultUrl()
                : MoodleClient.normalize(req != null && req.baseUrl() != null && !req.baseUrl().isBlank() ? req.baseUrl() : moodle.defaultUrl());
        String token;
        if (req != null && req.token() != null && !req.token().isBlank()) {
            token = req.token().strip();
        } else if (req != null && req.username() != null && !req.username().isBlank()) {
            if (req.password() == null || req.password().isEmpty()) throw ApiException.badRequest("PASSWORD", "Bitte das Moodle-Passwort eingeben.");
            String user = req.username().strip();
            token = call(() -> moodle.get().login(baseUrl, user, req.password()));
        } else if (moodle.isMock()) {
            token = "mock-" + me.username; // Demo: ohne Zugangsdaten verbinden
        } else {
            throw ApiException.badRequest("CREDENTIALS", "Bitte Benutzername und Passwort oder einen Sicherheitsschlüssel angeben.");
        }
        final String tok = token;
        SiteInfo info = call(() -> moodle.get().siteInfo(new MoodleLogin(baseUrl, tok))); // prüft den Token
        QuarkusTransaction.requiringNew().run(() -> {
            MoodleAccount a = MoodleAccount.findById(me.id);
            if (a == null) {
                a = new MoodleAccount();
                a.userId = me.id;
            }
            a.baseUrl = baseUrl;
            a.tokenEnc = crypto.encrypt(token);
            a.moodleUserId = info.userId();
            a.fullName = info.fullName();
            a.siteName = info.siteName();
            a.connectedAt = Instant.now();
            a.persist();
        });
        cache.evictMoodle(me.id);
        return status(me);
    }

    public void disconnect(AppUser me) {
        QuarkusTransaction.requiringNew().run(() -> MoodleAccount.deleteById(me.id));
        cache.evictMoodle(me.id);
    }

    public boolean connected(Long userId) {
        return QuarkusTransaction.requiringNew().call(() -> MoodleAccount.findById(userId) != null);
    }

    // ── Aufgaben ──────────────────────────────────────────────

    public AssignmentList list(AppUser me) {
        Account acc = account(me.id);
        UntisCache.Cached<List<CachedAssignment>> c = cached(me.id, acc);
        boolean student = me.role == Role.SCHUELER;
        List<AssignmentDto> list = c.value().stream().map(a -> dto(a, acc.baseUrl(), student))
                .sorted(ORDER).toList();
        return new AssignmentList(list, c.fetchedAt(), acc.siteName());
    }

    /** Für Kalender und Startseite; leer, wenn nicht verbunden oder Moodle gerade nicht antwortet. */
    public List<AssignmentDto> listQuietly(AppUser me) {
        if (me.role == Role.ADMIN || !connected(me.id)) return List.of();
        try {
            return list(me).assignments();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    public AssignmentDetail detail(AppUser me, long assignmentId) {
        Account acc = account(me.id);
        CachedAssignment c = find(me.id, acc, assignmentId);
        Submission s = call(() -> moodle.get().submission(acc.login(), assignmentId));
        boolean student = me.role == Role.SCHUELER;
        CachedAssignment fresh = new CachedAssignment(c.assignment(), c.courseShort(), c.courseName(), s.status(),
                s.graded(), s.gradeText(), s.files().size(), s.modified());
        AssignmentDto dto = dto(fresh, acc.baseUrl(), student);
        Assignment a = c.assignment();
        return new AssignmentDetail(dto, a.introHtml(),
                s.files().stream().map(f -> new FileDto(f.name(), f.size(), f.modified())).toList(),
                a.maxFiles(), effectiveMaxBytes(a), a.fileTypes(),
                student && s.canEdit() && dto.canSubmit(), student && s.canSubmit() && dto.canSubmit(),
                a.requireStatement(), s.statement() != null ? s.statement()
                : a.requireStatement() ? "Ich bestätige, dass diese Abgabe meine eigene Arbeit ist." : null);
    }

    /** Dateien hochladen und als Entwurf speichern (ersetzt die bisherigen Entwurfsdateien). */
    public AssignmentDetail upload(AppUser me, long assignmentId, List<FileUpload> uploads) {
        AssignmentDetail before = detail(me, assignmentId);
        if (!before.canEdit()) throw new ApiException(Response.Status.CONFLICT, "LOCKED", "Diese Abgabe kann nicht mehr geändert werden.");
        if (uploads == null || uploads.isEmpty()) throw ApiException.badRequest("FILES", "Bitte mindestens eine Datei auswählen.");
        if (before.maxFiles() > 0 && uploads.size() > before.maxFiles()) {
            throw ApiException.badRequest("FILES", "Für diese Aufgabe sind höchstens " + before.maxFiles() + " Dateien erlaubt.");
        }
        List<UploadFile> files = new ArrayList<>();
        for (FileUpload u : uploads) {
            if (u.size() > before.maxBytes()) {
                throw new ApiException(Response.Status.REQUEST_ENTITY_TOO_LARGE, "TOO_LARGE",
                        "„" + ContentTypes.cleanName(u.fileName()) + "“ ist größer als " + before.maxBytes() / 1024 / 1024 + " MB.");
            }
            try {
                String name = ContentTypes.cleanName(u.fileName());
                files.add(new UploadFile(name, ContentTypes.forName(name), Files.readAllBytes(u.uploadedFile())));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        Account acc = account(me.id);
        call(() -> {
            moodle.get().saveDraft(acc.login(), assignmentId, files);
            return null;
        });
        cache.evict(me.id, CACHE_KEY);
        cache.evict(me.id, "moodle:contents:" + before.assignment().courseId());
        return detail(me, assignmentId);
    }

    /** Endgültige Abgabe. Erfordert die ausdrückliche Bestätigung aus dem Dialog. */
    public AssignmentDetail submit(AppUser me, long assignmentId, boolean confirmed, boolean acceptStatement) {
        if (!confirmed) throw ApiException.badRequest("CONFIRM", "Die endgültige Abgabe muss bestätigt werden.");
        AssignmentDetail before = detail(me, assignmentId);
        if (!before.canSubmit()) {
            throw new ApiException(Response.Status.CONFLICT, "NOT_SUBMITTABLE",
                    before.files().isEmpty() ? "Lade zuerst mindestens eine Datei hoch." : "Diese Aufgabe kann nicht (mehr) abgegeben werden.");
        }
        if (before.requiresStatement() && !acceptStatement) {
            throw ApiException.badRequest("STATEMENT", "Bitte die Erklärung zur Abgabe bestätigen.");
        }
        Account acc = account(me.id);
        call(() -> {
            moodle.get().submit(acc.login(), assignmentId, acceptStatement);
            return null;
        });
        cache.evict(me.id, CACHE_KEY);
        cache.evict(me.id, "moodle:contents:" + before.assignment().courseId());
        return detail(me, assignmentId);
    }

    // ── intern ────────────────────────────────────────────────

    record Account(MoodleLogin login, long moodleUserId, String siteName, String baseUrl) {
    }

    // ── Kurse ─────────────────────────────────────────────────

    /** Eigene Moodle-Kurse (15 Minuten im Cache). */
    public List<Course> courses(AppUser me) {
        Account acc = account(me.id);
        return call(() -> cache.get(me.id, COURSES_KEY, cache.timetableTtl(), COURSES,
                () -> moodle.get().courses(acc.login(), acc.moodleUserId())).value());
    }

    /**
     * Schuljahr eines Moodle-Kurses. Reihenfolge: Schuljahr im Kursnamen ("2025/26", "2627"), Klasse im Namen
     * ("1BHITM" bei eigenem Jahrgang 4 → drei Jahre zurück), Enddatum in Moodle, sonst das laufende Schuljahr.
     */
    public int schoolYearOf(Course c, AppUser me) {
        int current = at.schoolhub.course.SchoolYear.of(time.today());
        Integer grade = me.role == Role.SCHUELER ? at.schoolhub.course.SchoolYear.gradeOf(me.klasse) : null;
        Integer byName = at.schoolhub.course.SchoolYear.fromCourseName(c.fullName() + " " + c.shortName(), current, grade);
        if (byName != null) return byName;
        if (c.endDate() == null) return current;
        LocalDate end = c.endDate().atZone(time.zone()).toLocalDate();
        LocalDate currentStart = LocalDate.of(current, 9, 1);
        return end.isBefore(currentStart) ? at.schoolhub.course.SchoolYear.of(end) : current;
    }

    public MoodleDtos.MoodleCourseDto course(AppUser me, long courseId) {
        Account acc = account(me.id);
        Course c = courses(me).stream().filter(x -> x.id() == courseId).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diesen Moodle-Kurs gibt es nicht oder du bist nicht eingeschrieben."));
        UntisCache.Cached<List<MoodleModels.Section>> sections = sections(me.id, acc, courseId);
        boolean student = me.role == Role.SCHUELER;
        Map<Long, AssignmentDto> byAssignment = listQuietly(me).stream()
                .collect(Collectors.toMap(AssignmentDto::id, Function.identity(), (a, b) -> a));
        List<MoodleDtos.SectionDto> out = new ArrayList<>();
        for (MoodleModels.Section s : sections.value()) {
            if (!s.visible()) continue;
            List<MoodleDtos.ModuleDto> mods = new ArrayList<>();
            for (MoodleModels.Module m : s.modules()) {
                if (!m.visible()) continue;
                List<MoodleDtos.ModuleFileDto> files = new ArrayList<>();
                for (int i = 0; i < m.files().size(); i++) {
                    MoodleModels.ModuleFile f = m.files().get(i);
                    files.add(new MoodleDtos.ModuleFileDto(i, f.name(), f.path(), f.size(), f.mimeType(), f.modified()));
                }
                boolean assign = "assign".equals(m.modName());
                mods.add(new MoodleDtos.ModuleDto(m.cmid(), m.modName(), m.name(), m.descriptionHtml(), m.url(),
                        safeExternal(m.externalUrl()), files, assign ? m.instance() : null,
                        assign ? byAssignment.get(m.instance()) : null, m.completionState()));
            }
            // Leere Abschnitte ohne Text (Moodle legt viele "Thema 7" usw. an) weglassen
            if (mods.isEmpty() && (s.summaryHtml() == null || s.summaryHtml().isBlank()) && s.number() > 0) continue;
            out.add(new MoodleDtos.SectionDto(s.id(), s.number(), s.name().isBlank() ? "Abschnitt " + s.number() : s.name(),
                    s.summaryHtml(), mods));
        }
        int year = schoolYearOf(c, me);
        return new MoodleDtos.MoodleCourseDto(c.id(), c.shortName(), c.fullName(), c.summaryHtml(), c.teachers(), year,
                at.schoolhub.course.SchoolYear.label(year), acc.baseUrl() + "/course/view.php?id=" + c.id(), acc.siteName(),
                out, sections.fetchedAt());
    }

    /** Ein Inhalt mit Umfeld (Abschnitt, vorheriger/nächster Inhalt) – für die Inhaltsseite. */
    public MoodleDtos.ActivityDto activity(AppUser me, long courseId, long cmid) {
        MoodleDtos.MoodleCourseDto c = course(me, courseId);
        List<MoodleDtos.NavItem> order = new ArrayList<>();
        MoodleDtos.SectionDto section = null;
        MoodleDtos.ModuleDto module = null;
        for (MoodleDtos.SectionDto s : c.sections()) {
            for (MoodleDtos.ModuleDto m : s.modules()) {
                if ("label".equals(m.modName())) continue;
                order.add(new MoodleDtos.NavItem(m.cmid(), m.name(), m.modName()));
                if (m.cmid() == cmid) {
                    section = s;
                    module = m;
                }
            }
        }
        if (module == null) throw ApiException.notFound("Diesen Inhalt gibt es in diesem Kurs nicht.");
        int i = order.stream().map(MoodleDtos.NavItem::cmid).toList().indexOf(cmid);
        Account acc = account(me.id);
        String page = null;
        List<MoodleDtos.DiscussionDto> discussions = null;
        long instance = instanceOf(me.id, acc, courseId, cmid);
        if ("page".equals(module.modName())) {
            page = call(() -> cache.get(me.id, "moodle:page:" + cmid, cache.timetableTtl(), new TypeReference<String>() {
            }, () -> {
                String html = moodle.get().pageContent(acc.login(), courseId, cmid);
                return html == null ? "" : html;
            }).value());
        } else if ("forum".equals(module.modName())) {
            discussions = forum(me.id, acc, instance).stream().map(d -> new MoodleDtos.DiscussionDto(d.id(), d.subject(), d.author(),
                    d.created(), d.modified(), d.replies(), d.messageHtml(), d.pinned())).toList();
        }
        return new MoodleDtos.ActivityDto(c.id(), c.fullName(), c.schoolYear(), section.id(), section.name(), module,
                i > 0 ? order.get(i - 1) : null, i < order.size() - 1 ? order.get(i + 1) : null, page, discussions);
    }

    /** Beiträge einer Diskussion – nur, wenn sie zum Forum dieses Inhalts gehört. */
    public List<MoodleDtos.PostDto> discussion(AppUser me, long courseId, long cmid, long discussionId) {
        MoodleDtos.ActivityDto a = activity(me, courseId, cmid);
        if (a.discussions() == null || a.discussions().stream().noneMatch(d -> d.id() == discussionId)) {
            throw ApiException.notFound("Diese Diskussion gibt es nicht.");
        }
        Account acc = account(me.id);
        return call(() -> cache.get(me.id, "moodle:posts:" + discussionId, cache.timetableTtl(),
                new TypeReference<List<MoodleModels.ForumPost>>() {
                }, () -> moodle.get().posts(acc.login(), discussionId)).value()).stream()
                .map(p -> new MoodleDtos.PostDto(p.id(), p.parentId(), p.subject(), p.author(), p.created(), p.messageHtml()))
                .toList();
    }

    private List<MoodleModels.ForumDiscussion> forum(Long userId, Account acc, long forumId) {
        return call(() -> cache.get(userId, "moodle:forum:" + forumId, cache.timetableTtl(),
                new TypeReference<List<MoodleModels.ForumDiscussion>>() {
                }, () -> moodle.get().discussions(acc.login(), forumId)).value());
    }

    private long instanceOf(Long userId, Account acc, long courseId, long cmid) {
        return sections(userId, acc, courseId).value().stream().flatMap(s -> s.modules().stream())
                .filter(m -> m.cmid() == cmid).findFirst().map(MoodleModels.Module::instance).orElse(0L);
    }

    /** Datei aus einem Kursinhalt – nur Dateien, die Moodle für genau diesen Inhalt gemeldet hat. */
    public MoodleModels.Download file(AppUser me, long courseId, long cmid, int index) {
        Account acc = account(me.id);
        if (courses(me).stream().noneMatch(x -> x.id() == courseId)) throw ApiException.notFound("Diesen Moodle-Kurs gibt es nicht.");
        MoodleModels.ModuleFile f = sections(me.id, acc, courseId).value().stream()
                .filter(MoodleModels.Section::visible)
                .flatMap(s -> s.modules().stream()).filter(m -> m.cmid() == cmid && m.visible())
                .findFirst().filter(m -> index >= 0 && index < m.files().size()).map(m -> m.files().get(index))
                .orElseThrow(() -> ApiException.notFound("Diese Datei gibt es nicht."));
        return call(() -> moodle.get().download(acc.login(), f));
    }

    private UntisCache.Cached<List<MoodleModels.Section>> sections(Long userId, Account acc, long courseId) {
        return call(() -> cache.get(userId, "moodle:contents:" + courseId, cache.timetableTtl(), SECTIONS,
                () -> moodle.get().contents(acc.login(), courseId)));
    }

    private static final java.util.regex.Pattern LEADING_CODE =
            java.util.regex.Pattern.compile("^([A-ZÄÖÜ][A-ZÄÖÜ0-9]{0,6})(?=[\\s_\\-]|$)");

    /**
     * Fachkürzel eines Moodle-Kurses: "AM 3BHITM …" → AM, "MEDPR_1BHITM_…" → MEDPR, "4BHITM-POS" → POS. Sonst null.
     */
    public static String subjectCodeOf(Course c) {
        java.util.regex.Matcher m = LEADING_CODE.matcher(c.fullName().strip());
        if (m.find()) return m.group(1);
        String s = c.shortName();
        String tail = s.contains("-") ? s.substring(s.lastIndexOf('-') + 1).strip() : "";
        return tail.matches("^[A-Za-z][A-Za-z0-9]{0,5}$") ? tail.toUpperCase(java.util.Locale.ROOT) : null;
    }

    /** Externe Links nur mit http(s) – kein javascript: o. Ä. */
    static String safeExternal(String url) {
        if (url == null) return null;
        String u = url.strip();
        return u.startsWith("https://") || u.startsWith("http://") ? u : null;
    }

    private static final Comparator<AssignmentDto> ORDER = Comparator
            .comparing((AssignmentDto a) -> a.dueDate() == null ? Instant.MAX : a.dueDate());

    private Account account(Long userId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            MoodleAccount a = MoodleAccount.findById(userId);
            if (a == null) {
                throw new ApiException(Response.Status.CONFLICT, "NO_MOODLE", "Dein Konto ist noch nicht mit Moodle verbunden.");
            }
            return new Account(new MoodleLogin(a.baseUrl, crypto.decrypt(a.tokenEnc)), a.moodleUserId, a.siteName, a.baseUrl);
        });
    }

    private UntisCache.Cached<List<CachedAssignment>> cached(Long userId, Account acc) {
        return call(() -> cache.get(userId, CACHE_KEY, cache.timetableTtl(), LIST, () -> load(acc)));
    }

    private List<CachedAssignment> load(Account acc) {
        MoodleGateway g = moodle.get();
        List<Course> courses = g.courses(acc.login(), acc.moodleUserId());
        Map<Long, Course> byId = courses.stream().collect(Collectors.toMap(Course::id, Function.identity(), (a, b) -> a));
        List<Assignment> assignments = g.assignments(acc.login(), courses.stream().map(Course::id).toList());
        List<CachedAssignment> out = new ArrayList<>();
        var seen = new java.util.HashSet<Long>();
        for (Assignment a : assignments) {
            if (!seen.add(a.id())) continue;
            Course c = byId.get(a.courseId());
            Submission s = g.submission(acc.login(), a.id());
            out.add(new CachedAssignment(a, c == null ? "" : c.shortName(), c == null ? "" : c.fullName(), s.status(),
                    s.graded(), s.gradeText(), s.files().size(), s.modified()));
        }
        return out;
    }

    private CachedAssignment find(Long userId, Account acc, long assignmentId) {
        return cached(userId, acc).value().stream().filter(c -> c.assignment().id() == assignmentId).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diese Aufgabe gibt es nicht."));
    }

    AssignmentDto dto(CachedAssignment c, String baseUrl, boolean student) {
        Assignment a = c.assignment();
        Instant now = time.now();
        String state;
        if ("submitted".equals(c.status())) state = c.graded() ? "GRADED" : "SUBMITTED";
        else if (a.allowFrom() != null && now.isBefore(a.allowFrom())) state = "NOT_OPEN";
        else if (a.cutoffDate() != null && now.isAfter(a.cutoffDate())) state = "CLOSED";
        else if (a.dueDate() != null && now.isAfter(a.dueDate())) state = "OVERDUE";
        else if ("draft".equals(c.status())) state = "DRAFT";
        else state = "OPEN";
        LocalDate today = time.today();
        Long daysLeft = a.dueDate() == null ? null
                : ChronoUnit.DAYS.between(today, a.dueDate().atZone(time.zone()).toLocalDate());
        boolean canSubmit = student && a.fileSubmissions() && (state.equals("OPEN") || state.equals("DRAFT") || state.equals("OVERDUE"));
        return new AssignmentDto(a.id(), a.cmid(), a.courseId(), c.courseShort(), c.courseName(), a.name(), a.dueDate(),
                a.cutoffDate(), a.allowFrom(), state, daysLeft, c.status(), c.fileCount(), c.modified(), c.grade(), canSubmit,
                state.equals("OVERDUE"), baseUrl + "/mod/assign/view.php?id=" + a.cmid());
    }

    /** Kleinstes Limit aus Moodle-Einstellung und SchoolHub-Upload-Limit. */
    private long effectiveMaxBytes(Assignment a) {
        long ours = storage.maxBytes();
        return a.maxBytes() > 0 ? Math.min(a.maxBytes(), ours) : ours;
    }

    /** Moodle-Fehler in API-Fehler übersetzen. */
    private <T> T call(java.util.function.Supplier<T> work) {
        try {
            return work.get();
        } catch (MoodleException e) {
            Response.Status status = switch (e.kind()) {
                case BAD_CREDENTIALS -> Response.Status.UNAUTHORIZED;
                case INVALID_TOKEN -> Response.Status.CONFLICT;
                case NOT_ALLOWED -> Response.Status.FORBIDDEN;
                case NOT_CONFIGURED -> Response.Status.SERVICE_UNAVAILABLE;
                default -> Response.Status.BAD_GATEWAY;
            };
            String code = e.kind() == MoodleException.Kind.INVALID_TOKEN ? "MOODLE_RECONNECT" : "MOODLE_" + e.kind().name();
            throw new ApiException(status, code, e.getMessage());
        }
    }
}
