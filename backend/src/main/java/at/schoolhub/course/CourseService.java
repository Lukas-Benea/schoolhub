package at.schoolhub.course;

import at.schoolhub.classroom.ClassRole;
import at.schoolhub.classroom.Classroom;
import at.schoolhub.classroom.ClassroomMember;
import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.course.CourseDtos.CourseDetail;
import at.schoolhub.course.CourseDtos.CourseInput;
import at.schoolhub.course.CourseDtos.CourseList;
import at.schoolhub.course.CourseDtos.CourseSummary;
import at.schoolhub.course.CourseDtos.FileInfo;
import at.schoolhub.course.CourseDtos.ItemDto;
import at.schoolhub.course.CourseDtos.ItemInput;
import at.schoolhub.course.CourseDtos.MySubmission;
import at.schoolhub.course.CourseDtos.RecentFile;
import at.schoolhub.course.CourseDtos.SectionDto;
import at.schoolhub.course.CourseDtos.SubmissionOverview;
import at.schoolhub.course.CourseDtos.SubmissionRow;
import at.schoolhub.course.CourseDtos.UpcomingAssignment;
import at.schoolhub.course.CourseDtos.YearTab;
import at.schoolhub.files.BlobStore;
import at.schoolhub.files.ContentTypes;
import at.schoolhub.files.FileService;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Kurse mit Abschnitten, Inhalten und Abgaben. Alle Rechte werden hier geprüft:
 * <ul>
 *   <li>Lehrkraft des Kurses (oder Admin): alles sehen und bearbeiten, alle Abgaben.</li>
 *   <li>Schüler:in: nur sichtbare Abschnitte und freigegebene Inhalte, nur die eigene Abgabe.</li>
 *   <li>Wer nicht im Kurs ist, bekommt 404 – fremde Kurse sind nicht erratbar.</li>
 * </ul>
 * Alle öffentlichen Methoden müssen in einer Transaktion laufen.
 */
@ApplicationScoped
public class CourseService {

    static final int MAX_SUBMISSION_FILES = 10;

    @Inject
    jakarta.persistence.EntityManager em;
    @Inject
    TimeProvider time;
    @Inject
    FileService files;
    @Inject
    BlobStore blobs;

    /** Effektive Rolle im Kurs. */
    public record Access(Course course, boolean teacher, boolean admin) {
        public boolean canEdit() {
            return teacher || admin;
        }
    }

    public Access require(Long courseId, AppUser me) {
        Course c = Course.findById(courseId);
        if (c == null) throw ApiException.notFound("Diesen Kurs gibt es nicht.");
        if (me.role == Role.ADMIN) return new Access(c, false, true);
        CourseMember m = CourseMember.of(courseId, me.id).orElseThrow(() -> ApiException.notFound("Diesen Kurs gibt es nicht."));
        return new Access(c, m.role == CourseMember.Role.TEACHER, false);
    }

    public Access requireEdit(Long courseId, AppUser me) {
        Access a = require(courseId, me);
        if (!a.canEdit()) throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", "Nur die Lehrkraft kann diesen Kurs bearbeiten.");
        return a;
    }

    // ── Übersicht ─────────────────────────────────────────────

    public CourseList list(AppUser me, Integer requestedYear, String query) {
        return list(me, requestedYear, query, List.of(), "NOT_CONNECTED", null);
    }

    /** Wie oben, plus Kurse aus anderen Quellen (Moodle), die im selben Schuljahr-Filter erscheinen. */
    public CourseList list(AppUser me, Integer requestedYear, String query, List<CourseSummary> external, String moodle,
                           String moodleError) {
        int current = SchoolYear.of(time.today());
        List<Course> all = me.role == Role.ADMIN
                ? Course.list("school = ?1", me.school)
                : Course.list("id in (select m.id.courseId from CourseMember m where m.id.userId = ?1)", me.id);
        Set<Integer> years = all.stream().map(c -> c.schoolYear).collect(Collectors.toSet());
        external.forEach(e -> years.add(e.schoolYear()));
        List<YearTab> tabs = tabs(me, current, years);
        int year = requestedYear != null ? requestedYear : current;
        String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        List<Course> inYear = all.stream()
                .filter(c -> c.schoolYear == year)
                .filter(c -> q.isEmpty() || c.name.toLowerCase(Locale.ROOT).contains(q)
                        || (c.subjectCode != null && c.subjectCode.toLowerCase(Locale.ROOT).contains(q)))
                .sorted(Comparator.comparing((Course c) -> c.name.toLowerCase(Locale.ROOT)))
                .toList();
        Map<Long, CourseMember.Role> roles = roles(me, inYear);
        List<CourseSummary> out = new ArrayList<>(inYear.stream().map(c -> summary(c, me, roles.get(c.id))).toList());
        external.stream()
                .filter(e -> e.schoolYear() == year)
                .filter(e -> q.isEmpty() || e.name().toLowerCase(Locale.ROOT).contains(q)
                        || (e.subjectCode() != null && e.subjectCode().toLowerCase(Locale.ROOT).contains(q)))
                .forEach(out::add);
        out.sort(Comparator.comparing((CourseSummary c) -> c.name().toLowerCase(Locale.ROOT)));
        return new CourseList(current, year, tabs, out, me.role != Role.SCHUELER, moodle, moodleError);
    }

    /**
     * Reiter des Schuljahr-Filters. Schüler:innen: "1. Jahr" bis zum aktuellen Jahrgang (aus dem Klassennamen),
     * dazu Jahre mit Kursen außerhalb dieser Reihe. Lehrkräfte: alle Schuljahre mit Kursen plus das aktuelle.
     */
    static List<YearTab> tabs(AppUser me, int current, Set<Integer> yearsWithCourses) {
        Map<Integer, YearTab> tabs = new HashMap<>();
        Integer grade = me.role == Role.SCHUELER ? SchoolYear.gradeOf(me.klasse) : null;
        if (grade != null) {
            for (int n = 1; n <= grade; n++) {
                int y = current - (grade - n);
                tabs.put(y, new YearTab(y, n + ". Jahr", SchoolYear.label(y), y == current));
            }
        }
        Set<Integer> years = new TreeSet<>(yearsWithCourses);
        years.add(current);
        for (int y : years) {
            if (y > current) continue;
            tabs.putIfAbsent(y, new YearTab(y, SchoolYear.label(y), SchoolYear.label(y), y == current));
        }
        return tabs.values().stream().sorted(Comparator.comparingInt(YearTab::year)).toList();
    }

    private Map<Long, CourseMember.Role> roles(AppUser me, List<Course> courses) {
        if (courses.isEmpty()) return Map.of();
        List<CourseMember> ms = CourseMember.list("id.userId = ?1 and id.courseId in ?2", me.id,
                courses.stream().map(c -> c.id).toList());
        return ms.stream().collect(Collectors.toMap(m -> m.id.courseId, m -> m.role));
    }

    private CourseSummary summary(Course c, AppUser me, CourseMember.Role role) {
        boolean student = role == CourseMember.Role.STUDENT;
        Instant now = time.now();
        int open;
        if (student) {
            List<CourseItem> assignments = visibleAssignments(c.id, now);
            Set<Long> done = submittedItemIds(me.id, assignments);
            open = (int) assignments.stream().filter(i -> !done.contains(i.id)).count();
        } else {
            open = (int) CourseItem.count("courseId = ?1 and kind = ?2 and dueAt > ?3", c.id, CourseItem.Kind.ASSIGNMENT, now);
        }
        return new CourseSummary(c.id, c.name, c.description, c.subjectCode, c.color, c.schoolYear,
                SchoolYear.label(c.schoolYear), teacherName(c), classroomName(c), open,
                role == null ? "ADMIN" : role.name(), "SCHOOLHUB");
    }

    // ── Kurs ──────────────────────────────────────────────────

    public Course create(AppUser me, CourseInput in) {
        if (me.role == Role.SCHUELER) throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", "Nur Lehrkräfte können Kurse anlegen.");
        Course c = new Course();
        c.school = me.school;
        c.ownerId = me.id;
        c.schoolYear = in.schoolYear() != null ? in.schoolYear() : SchoolYear.of(time.today());
        apply(c, in);
        if (in.classroomId() != null) {
            Classroom room = Classroom.findById(in.classroomId());
            boolean teaches = room != null && (me.role == Role.ADMIN || ClassroomMember.of(room.id, me.id)
                    .map(m -> m.role == ClassRole.TEACHER).orElse(false));
            if (!teaches) throw ApiException.badRequest("CLASSROOM", "Du unterrichtest in dieser Klasse nicht.");
            c.classroomId = room.id;
        }
        c.persist();
        CourseMember.create(c.id, me.id, CourseMember.Role.TEACHER);
        if (c.classroomId != null) enrollClassroom(c);
        CourseSection first = new CourseSection();
        first.courseId = c.id;
        first.title = "Allgemeines";
        first.persist();
        return c;
    }

    /** Übernimmt alle Schüler:innen und Lehrkräfte der Klasse (bestehende bleiben). Liefert die Zahl der neuen. */
    public int enrollClassroom(Course c) {
        if (c.classroomId == null) return 0;
        int added = 0;
        for (ClassroomMember m : ClassroomMember.ofClassroom(c.classroomId)) {
            if (CourseMember.of(c.id, m.id.userId).isPresent()) continue;
            // Andere Lehrkräfte der Klasse werden nicht automatisch Mit-Lehrkraft des Kurses
            if (m.role == ClassRole.TEACHER) continue;
            CourseMember.create(c.id, m.id.userId, CourseMember.Role.STUDENT);
            added++;
        }
        return added;
    }

    public void update(Access a, CourseInput in) {
        apply(a.course(), in);
        if (in.schoolYear() != null) a.course().schoolYear = in.schoolYear();
    }

    private static void apply(Course c, CourseInput in) {
        String name = in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 120) throw ApiException.badRequest("NAME", "Bitte einen Kursnamen (bis 120 Zeichen) eingeben.");
        c.name = name;
        c.description = blankToNull(in.description(), 2000, "Beschreibung");
        String code = blankToNull(in.subjectCode(), 40, "Fach");
        c.subjectCode = code == null ? null : code.toUpperCase(Locale.ROOT);
        String color = blankToNull(in.color(), 9, "Farbe");
        if (color != null && !color.matches("^#[0-9a-fA-F]{6}$")) throw ApiException.badRequest("COLOR", "Farbe bitte als #RRGGBB.");
        c.color = color;
    }

    /** Löschen darf nur, wer den Kurs angelegt hat (oder Admin) – Mit-Lehrkräfte nur bearbeiten. */
    public void delete(Access a, AppUser me) {
        Course c = a.course();
        if (!a.admin() && !c.ownerId.equals(me.id)) {
            throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", "Nur wer den Kurs angelegt hat, kann ihn löschen.");
        }
        List<CourseItem> items = CourseItem.list("courseId", c.id);
        for (CourseItem i : items) deleteBlobs(i);
        c.delete();
    }

    public CourseDetail detail(Access a, AppUser me) {
        Course c = a.course();
        Instant now = time.now();
        boolean edit = a.canEdit();
        List<CourseSection> sections = CourseSection.list("courseId = ?1 order by position, id", c.id);
        List<CourseItem> items = CourseItem.list("courseId = ?1 order by position, id", c.id);
        if (!edit) {
            Set<Long> visibleSections = sections.stream().filter(s -> s.visible).map(s -> s.id).collect(Collectors.toSet());
            sections = sections.stream().filter(s -> s.visible).toList();
            items = items.stream().filter(i -> visibleSections.contains(i.sectionId) && i.releasedAt(now)).toList();
        }
        Map<Long, CourseSubmission> mine = Map.of();
        Map<Long, Long> counts = Map.of();
        List<Long> assignmentIds = items.stream().filter(i -> i.kind == CourseItem.Kind.ASSIGNMENT).map(i -> i.id).toList();
        if (!assignmentIds.isEmpty()) {
            if (edit) {
                counts = CourseSubmission.<CourseSubmission>list("itemId in ?1", assignmentIds).stream()
                        .collect(Collectors.groupingBy(s -> s.itemId, Collectors.counting()));
            } else {
                mine = CourseSubmission.<CourseSubmission>list("itemId in ?1 and studentId = ?2", assignmentIds, me.id).stream()
                        .collect(Collectors.toMap(s -> s.itemId, Function.identity()));
            }
        }
        Map<Long, List<CourseSubmissionFile>> filesBySubmission = filesOf(mine.values().stream().map(s -> s.id).toList());
        Map<Long, CourseSubmission> mineF = mine;
        Map<Long, Long> countsF = counts;
        Set<Long> completed = edit ? Set.of() : new java.util.HashSet<>(em.createNativeQuery("""
                select m.item_id from course_completion m join course_item i on i.id = m.item_id
                where m.student_id = :student and i.course_id = :course
                """, Long.class).setParameter("student", me.id).setParameter("course", c.id).getResultList());
        Map<Long, List<ItemDto>> bySection = items.stream()
                .map(i -> itemDto(i, now, edit, mineF.get(i.id), filesBySubmission, countsF.get(i.id), completed.contains(i.id)))
                .collect(Collectors.groupingBy(ItemDto::sectionId));
        List<SectionDto> sectionDtos = sections.stream()
                .map(s -> new SectionDto(s.id, s.title, s.position, s.visible, bySection.getOrDefault(s.id, List.of())))
                .toList();
        long students = CourseMember.count("id.courseId = ?1 and role = ?2", c.id, CourseMember.Role.STUDENT);
        return new CourseDetail(c.id, c.name, c.description, c.subjectCode, c.color, c.schoolYear, SchoolYear.label(c.schoolYear),
                teacherName(c), classroomName(c), c.classroomId, edit, (int) students, blobs.maxBytes() / 1024 / 1024, sectionDtos);
    }

    private ItemDto itemDto(CourseItem i, Instant now, boolean teacherView, CourseSubmission mine,
                            Map<Long, List<CourseSubmissionFile>> files, Long count, boolean completed) {
        FileInfo file = i.kind == CourseItem.Kind.FILE && i.fileKey != null
                ? new FileInfo(i.id, i.fileName, i.fileType, i.fileSize == null ? 0 : i.fileSize) : null;
        String state = null;
        MySubmission my = null;
        if (i.kind == CourseItem.Kind.ASSIGNMENT && !teacherView) {
            state = stateOf(i, mine, now);
            if (mine != null) {
                my = new MySubmission(mine.submittedAt, mine.status.name(),
                        files.getOrDefault(mine.id, List.of()).stream().map(CourseService::fileInfo).toList());
            }
        }
        return new ItemDto(i.id, i.sectionId, i.kind.name(), i.title, i.description, i.url, i.position, i.visible, i.visibleFrom,
                i.releasedAt(now), i.dueAt, types(i.allowedTypes), i.maxMb, file, state, my,
                teacherView && i.kind == CourseItem.Kind.ASSIGNMENT ? (count == null ? 0 : count.intValue()) : null, i.createdAt, completed || mine != null);
    }

    static String stateOf(CourseItem i, CourseSubmission mine, Instant now) {
        if (mine != null) return mine.status.name();
        return i.dueAt != null && now.isAfter(i.dueAt) ? "OVERDUE" : "OPEN";
    }

    // ── Abschnitte ────────────────────────────────────────────

    public CourseSection addSection(Access a, String title) {
        CourseSection s = new CourseSection();
        s.courseId = a.course().id;
        s.title = title(title, 160, "Bitte einen Abschnittstitel eingeben.");
        Integer max = CourseSection.find("select max(s.position) from CourseSection s where s.courseId = ?1", s.courseId)
                .project(Integer.class).firstResult();
        s.position = max == null ? 0 : max + 1;
        s.persist();
        return s;
    }

    public CourseSection section(Access a, Long sectionId) {
        CourseSection s = CourseSection.findById(sectionId);
        if (s == null || !s.courseId.equals(a.course().id)) throw ApiException.notFound("Diesen Abschnitt gibt es nicht.");
        return s;
    }

    public void updateSection(CourseSection s, CourseDtos.SectionInput in) {
        if (in.title() != null) s.title = title(in.title(), 160, "Bitte einen Abschnittstitel eingeben.");
        if (in.visible() != null) s.visible = in.visible();
    }

    public void deleteSection(Access a, CourseSection s) {
        if (CourseSection.count("courseId", a.course().id) <= 1) {
            throw ApiException.badRequest("LAST_SECTION", "Ein Kurs braucht mindestens einen Abschnitt.");
        }
        for (CourseItem i : CourseItem.<CourseItem>list("sectionId", s.id)) deleteBlobs(i);
        CourseItem.delete("sectionId", s.id);
        s.delete();
    }

    public void orderSections(Access a, List<Long> ids) {
        Map<Long, CourseSection> own = CourseSection.<CourseSection>list("courseId", a.course().id).stream()
                .collect(Collectors.toMap(s -> s.id, Function.identity()));
        if (ids == null || ids.size() != own.size() || !own.keySet().containsAll(ids)) {
            throw ApiException.badRequest("ORDER", "Die Reihenfolge passt nicht zu den Abschnitten des Kurses.");
        }
        for (int p = 0; p < ids.size(); p++) own.get(ids.get(p)).position = p;
    }

    // ── Inhalte ───────────────────────────────────────────────

    public CourseItem item(Access a, Long itemId) {
        CourseItem i = CourseItem.findById(itemId);
        if (i == null || !i.courseId.equals(a.course().id)) throw ApiException.notFound("Diesen Inhalt gibt es nicht.");
        return i;
    }

    /** Wie {@link #item}, für Schüler:innen nur freigegebene Inhalte in sichtbaren Abschnitten. */
    public CourseItem visibleItem(Access a, Long itemId) {
        CourseItem i = item(a, itemId);
        if (a.canEdit()) return i;
        CourseSection s = CourseSection.findById(i.sectionId);
        if (s == null || !s.visible || !i.releasedAt(time.now())) throw ApiException.notFound("Diesen Inhalt gibt es nicht.");
        return i;
    }

    public CourseItem addItem(Access a, CourseSection s, ItemInput in) {
        CourseItem.Kind kind = kind(in.kind());
        if (kind == CourseItem.Kind.FILE) throw ApiException.badRequest("KIND", "Dateien werden über den Upload hinzugefügt.");
        CourseItem i = new CourseItem();
        i.courseId = a.course().id;
        i.sectionId = s.id;
        i.kind = kind;
        i.position = nextItemPosition(s.id);
        applyItem(i, in);
        i.persist();
        return i;
    }

    public CourseItem addFile(Access a, CourseSection s, FileUpload upload, String title, boolean visible) {
        if (upload == null) throw ApiException.badRequest("FILE", "Bitte eine Datei auswählen.");
        FileService.Stored stored = files.store(upload);
        CourseItem i = new CourseItem();
        i.courseId = a.course().id;
        i.sectionId = s.id;
        i.kind = CourseItem.Kind.FILE;
        i.title = title != null && !title.isBlank() ? title(title, 200, "") : stored.name();
        i.position = nextItemPosition(s.id);
        i.visible = visible;
        i.fileName = stored.name();
        i.fileType = stored.contentType();
        i.fileSize = stored.size();
        i.fileKey = stored.key();
        i.persist();
        return i;
    }

    public void updateItem(CourseItem i, ItemInput in) {
        applyItem(i, in);
    }

    private void applyItem(CourseItem i, ItemInput in) {
        if (in.title() != null || i.title == null) i.title = title(in.title(), 200, "Bitte einen Titel eingeben.");
        if (in.description() != null) i.description = blankToNull(in.description(), 8000, "Beschreibung");
        if (in.visible() != null) i.visible = in.visible();
        i.visibleFrom = in.visibleFrom();
        if (i.kind == CourseItem.Kind.LINK) {
            String url = in.url() == null ? (i.url == null ? "" : i.url) : in.url().strip();
            if (!isWebUrl(url)) throw ApiException.badRequest("URL", "Bitte eine Adresse mit http:// oder https:// eingeben.");
            i.url = url;
        }
        if (i.kind == CourseItem.Kind.ASSIGNMENT) {
            i.dueAt = in.dueAt();
            i.allowedTypes = normalizeTypes(in.allowedTypes());
            Integer mb = in.maxMb();
            long limit = blobs.maxBytes() / 1024 / 1024;
            if (mb != null && (mb < 1 || mb > limit)) throw ApiException.badRequest("MAX_MB", "Maximale Größe: 1 bis " + limit + " MB.");
            i.maxMb = mb;
        }
    }

    public void deleteItem(CourseItem i) {
        deleteBlobs(i);
        i.delete();
    }

    /** Neue Reihenfolge in einem Abschnitt; Inhalte aus anderen Abschnitten werden dabei verschoben. */
    public void orderItems(Access a, Long sectionId, List<Long> ids) {
        CourseSection target = section(a, sectionId);
        if (ids == null) throw ApiException.badRequest("ORDER", "Reihenfolge fehlt.");
        Map<Long, CourseItem> items = CourseItem.<CourseItem>list("courseId", a.course().id).stream()
                .collect(Collectors.toMap(i -> i.id, Function.identity()));
        if (!items.keySet().containsAll(ids) || ids.stream().distinct().count() != ids.size()) {
            throw ApiException.badRequest("ORDER", "Die Reihenfolge passt nicht zu den Inhalten des Kurses.");
        }
        Set<Long> moved = Set.copyOf(ids);
        boolean missing = items.values().stream().anyMatch(i -> i.sectionId.equals(target.id) && !moved.contains(i.id));
        if (missing) throw ApiException.badRequest("ORDER", "Alle Inhalte des Abschnitts müssen in der Reihenfolge stehen.");
        for (int p = 0; p < ids.size(); p++) {
            CourseItem i = items.get(ids.get(p));
            i.sectionId = target.id;
            i.position = p;
        }
    }

    private int nextItemPosition(Long sectionId) {
        Integer max = CourseItem.find("select max(i.position) from CourseItem i where i.sectionId = ?1", sectionId)
                .project(Integer.class).firstResult();
        return max == null ? 0 : max + 1;
    }

    private void deleteBlobs(CourseItem i) {
        if (i.fileKey != null) files.deleteAfterCommit(i.fileKey);
        List<CourseSubmission> subs = CourseSubmission.list("itemId", i.id);
        filesOf(subs.stream().map(s -> s.id).toList()).values().forEach(l -> l.forEach(f -> files.deleteAfterCommit(f.storageKey)));
    }

    // ── Abgaben ───────────────────────────────────────────────

    /** Neue Abgabe oder ersetzt die bisherige vollständig. */
    public CourseSubmission submit(Access a, CourseItem i, AppUser me, List<FileUpload> uploads) {
        if (a.canEdit()) throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", "Lehrkräfte geben keine Aufgaben ab.");
        if (i.kind != CourseItem.Kind.ASSIGNMENT) throw ApiException.badRequest("KIND", "Das ist keine Aufgabe.");
        validateUploads(i, uploads);

        CourseSubmission s = CourseSubmission.<CourseSubmission>find("itemId = ?1 and studentId = ?2", i.id, me.id).firstResult();
        if (s == null) {
            s = new CourseSubmission();
            s.itemId = i.id;
            s.studentId = me.id;
        } else {
            for (CourseSubmissionFile f : CourseSubmissionFile.<CourseSubmissionFile>list("submissionId", s.id)) {
                files.deleteAfterCommit(f.storageKey);
                f.delete();
            }
        }
        Instant now = time.now();
        s.submittedAt = now;
        s.status = i.dueAt != null && now.isAfter(i.dueAt) ? CourseSubmission.Status.LATE : CourseSubmission.Status.SUBMITTED;
        s.persist();
        for (FileUpload u : uploads) {
            FileService.Stored stored = files.store(u);
            CourseSubmissionFile f = new CourseSubmissionFile();
            f.submissionId = s.id;
            f.originalName = stored.name();
            f.contentType = stored.contentType();
            f.sizeBytes = stored.size();
            f.storageKey = stored.key();
            f.persist();
        }
        return s;
    }

    /** Prüft Anzahl, Dateityp und Größe – bevor irgendetwas gespeichert wird. */
    void validateUploads(CourseItem i, List<FileUpload> uploads) {
        List<FileUpload> list = uploads == null ? List.of() : uploads.stream().filter(u -> u != null && u.fileName() != null).toList();
        if (list.isEmpty()) throw ApiException.badRequest("NO_FILES", "Bitte mindestens eine Datei auswählen.");
        if (list.size() > MAX_SUBMISSION_FILES) throw ApiException.badRequest("TOO_MANY", "Höchstens " + MAX_SUBMISSION_FILES + " Dateien pro Abgabe.");
        List<String> allowed = types(i.allowedTypes);
        long limit = i.maxMb != null ? Math.min(i.maxMb * 1024L * 1024L, blobs.maxBytes()) : blobs.maxBytes();
        for (FileUpload u : list) {
            String name = ContentTypes.cleanName(u.fileName());
            if (!allowed.isEmpty() && !allowed.contains(extension(name))) {
                throw ApiException.badRequest("TYPE", "„" + name + "“ hat den falschen Dateityp. Erlaubt: " + String.join(", ", allowed) + ".");
            }
            if (u.size() > limit) {
                throw new ApiException(Response.Status.REQUEST_ENTITY_TOO_LARGE, "TOO_LARGE",
                        "„" + name + "“ ist größer als " + limit / 1024 / 1024 + " MB.");
            }
        }
    }

    public void withdraw(CourseItem i, AppUser me) {
        CourseSubmission s = CourseSubmission.<CourseSubmission>find("itemId = ?1 and studentId = ?2", i.id, me.id).firstResult();
        if (s == null) throw ApiException.notFound("Du hast hier noch nichts abgegeben.");
        if (i.dueAt != null && time.now().isAfter(i.dueAt)) {
            throw new ApiException(Response.Status.CONFLICT, "DUE", "Die Frist ist vorbei – die Abgabe kann nicht mehr zurückgezogen werden.");
        }
        for (CourseSubmissionFile f : CourseSubmissionFile.<CourseSubmissionFile>list("submissionId", s.id)) {
            files.deleteAfterCommit(f.storageKey);
        }
        s.delete();
    }

    public SubmissionOverview submissions(Access a, CourseItem i) {
        if (i.kind != CourseItem.Kind.ASSIGNMENT) throw ApiException.badRequest("KIND", "Das ist keine Aufgabe.");
        List<CourseMember> students = CourseMember.list("id.courseId = ?1 and role = ?2", a.course().id, CourseMember.Role.STUDENT);
        Map<Long, String> names = names(students.stream().map(m -> m.id.userId).toList());
        Map<Long, CourseSubmission> subs = CourseSubmission.<CourseSubmission>list("itemId", i.id).stream()
                .collect(Collectors.toMap(s -> s.studentId, Function.identity()));
        Map<Long, List<CourseSubmissionFile>> f = filesOf(subs.values().stream().map(s -> s.id).toList());
        Instant now = time.now();
        List<SubmissionRow> rows = students.stream().map(m -> {
            CourseSubmission s = subs.get(m.id.userId);
            return new SubmissionRow(m.id.userId, names.getOrDefault(m.id.userId, "?"), s == null ? null : s.submittedAt,
                    stateOf(i, s, now),
                    s == null ? List.of() : f.getOrDefault(s.id, List.of()).stream().map(CourseService::fileInfo).toList());
        }).sorted(Comparator.comparing(SubmissionRow::studentName)).toList();
        return new SubmissionOverview(i.id, i.title, i.dueAt, subs.size(), students.size(), rows);
    }

    /** Datei einer Abgabe: nur für Lehrkraft des Kurses oder die Schülerin bzw. den Schüler selbst. */
    public CourseSubmissionFile submissionFile(Long fileId, AppUser me) {
        CourseSubmissionFile f = CourseSubmissionFile.findById(fileId);
        if (f == null) throw ApiException.notFound("Diese Datei gibt es nicht.");
        CourseSubmission s = CourseSubmission.findById(f.submissionId);
        CourseItem i = CourseItem.findById(s.itemId);
        Access a = require(i.courseId, me);
        if (!a.canEdit() && !s.studentId.equals(me.id)) throw ApiException.notFound("Diese Datei gibt es nicht.");
        return f;
    }

    public void setCompletion(Access access, Long itemId, AppUser me, boolean completed) {
        CourseItem item = visibleItem(access, itemId);
        if (access.canEdit() || item.kind == CourseItem.Kind.ASSIGNMENT || item.kind == CourseItem.Kind.ANNOUNCEMENT)
            throw ApiException.badRequest("COMPLETION", "Nur eigene Lernmaterialien können markiert werden.");
        String sql = completed
                ? "insert into course_completion (student_id, item_id) values (:student,:item) on conflict do nothing"
                : "delete from course_completion where student_id = :student and item_id = :item";
        em.createNativeQuery(sql).setParameter("student", me.id).setParameter("item", itemId).executeUpdate();
    }

    public List<UpcomingAssignment> assignments(AppUser me) {
        var items = CourseItem.<CourseItem>list("""
                select i from CourseItem i, CourseMember m, CourseSection s
                where m.id.courseId = i.courseId and m.id.userId = ?1 and m.role = ?2
                  and s.id = i.sectionId and s.visible = true and i.visible = true
                  and (i.visibleFrom is null or i.visibleFrom <= ?3) and i.kind = ?4
                order by i.dueAt asc nulls last, i.id
                """, me.id, CourseMember.Role.STUDENT, time.now(), CourseItem.Kind.ASSIGNMENT);
        if (items.isEmpty()) return List.of();
        var courses = Course.<Course>list("id in ?1", items.stream().map(i -> i.courseId).distinct().toList()).stream()
                .collect(Collectors.toMap(c -> c.id, Function.identity()));
        var submissions = CourseSubmission.<CourseSubmission>list("studentId = ?1 and itemId in ?2", me.id,
                items.stream().map(i -> i.id).toList()).stream().collect(Collectors.toMap(s -> s.itemId, Function.identity()));
        Instant now = time.now();
        return items.stream().map(i -> {
            Course c = courses.get(i.courseId);
            return new UpcomingAssignment(c.id, c.name, c.subjectCode, c.color, i.id, i.title, i.dueAt,
                    stateOf(i, submissions.get(i.id), now));
        }).toList();
    }

    // ── Für "Heute" ───────────────────────────────────────────

    public List<UpcomingAssignment> upcoming(AppUser me, int limit) {
        Instant now = time.now();
        List<CourseMember> ms = CourseMember.list("id.userId", me.id);
        if (ms.isEmpty()) return List.of();
        Map<Long, CourseMember.Role> role = ms.stream().collect(Collectors.toMap(m -> m.id.courseId, m -> m.role));
        Map<Long, Course> courses = Course.<Course>list("id in ?1 and schoolYear = ?2", role.keySet(), SchoolYear.of(time.today())).stream()
                .collect(Collectors.toMap(c -> c.id, Function.identity()));
        if (courses.isEmpty()) return List.of();
        Set<Long> visibleSections = CourseSection.<CourseSection>list("courseId in ?1 and visible = true", courses.keySet()).stream()
                .map(s -> s.id).collect(Collectors.toSet());
        List<CourseItem> items = CourseItem.list("courseId in ?1 and kind = ?2 and dueAt is not null and dueAt > ?3 order by dueAt",
                courses.keySet(), CourseItem.Kind.ASSIGNMENT, now.minusSeconds(14 * 86400));
        Set<Long> done = submittedItemIds(me.id, items);
        List<UpcomingAssignment> out = new ArrayList<>();
        for (CourseItem i : items) {
            boolean student = role.get(i.courseId) == CourseMember.Role.STUDENT;
            if (student && (!visibleSections.contains(i.sectionId) || !i.releasedAt(now) || done.contains(i.id))) continue;
            if (!student && i.dueAt.isBefore(now)) continue;
            Course c = courses.get(i.courseId);
            out.add(new UpcomingAssignment(c.id, c.name, c.subjectCode, c.color, i.id, i.title, i.dueAt,
                    student ? stateOf(i, null, now) : "OPEN"));
            if (out.size() >= limit) break;
        }
        return out;
    }

    public List<RecentFile> recentFiles(AppUser me, int days, int limit) {
        Instant now = time.now();
        List<CourseMember> ms = CourseMember.list("id.userId", me.id);
        if (ms.isEmpty()) return List.of();
        Map<Long, CourseMember.Role> role = ms.stream().collect(Collectors.toMap(m -> m.id.courseId, m -> m.role));
        Map<Long, Course> courses = Course.<Course>list("id in ?1", role.keySet()).stream()
                .collect(Collectors.toMap(c -> c.id, Function.identity()));
        Set<Long> visibleSections = CourseSection.<CourseSection>list("courseId in ?1 and visible = true", courses.keySet()).stream()
                .map(s -> s.id).collect(Collectors.toSet());
        List<CourseItem> items = CourseItem.list("courseId in ?1 and kind = ?2 and createdAt > ?3 order by createdAt desc",
                courses.keySet(), CourseItem.Kind.FILE, now.minusSeconds(days * 86400L));
        return items.stream()
                .filter(i -> role.get(i.courseId) == CourseMember.Role.TEACHER
                        || (visibleSections.contains(i.sectionId) && i.releasedAt(now)))
                .limit(limit)
                .map(i -> {
                    Course c = courses.get(i.courseId);
                    // Bei geplanter Freigabe zählt für Schüler:innen der Freigabezeitpunkt als "neu"
                    Instant when = i.visibleFrom != null && i.visibleFrom.isAfter(i.createdAt) ? i.visibleFrom : i.createdAt;
                    return new RecentFile(c.id, c.name, c.subjectCode, c.color, i.id, i.title, i.fileName, i.fileType,
                            i.fileSize == null ? 0 : i.fileSize, when);
                })
                .toList();
    }

    public CourseDtos.Options options(AppUser me) {
        List<CourseDtos.Option> rooms = ClassroomMember.ofUser(me.id).stream()
                .filter(m -> me.role == Role.ADMIN || m.role == ClassRole.TEACHER)
                .map(m -> Classroom.<Classroom>findById(m.id.classroomId))
                .filter(java.util.Objects::nonNull)
                .map(c -> new CourseDtos.Option(c.id, c.name))
                .sorted(Comparator.comparing(CourseDtos.Option::name)).toList();
        return new CourseDtos.Options(rooms, List.of(), SchoolYear.of(time.today()));
    }

    // ── Hilfen ────────────────────────────────────────────────

    private List<CourseItem> visibleAssignments(Long courseId, Instant now) {
        Set<Long> visibleSections = CourseSection.<CourseSection>list("courseId = ?1 and visible = true", courseId).stream()
                .map(s -> s.id).collect(Collectors.toSet());
        return CourseItem.<CourseItem>list("courseId = ?1 and kind = ?2", courseId, CourseItem.Kind.ASSIGNMENT).stream()
                .filter(i -> visibleSections.contains(i.sectionId) && i.releasedAt(now)).toList();
    }

    private static Set<Long> submittedItemIds(Long studentId, List<CourseItem> items) {
        if (items.isEmpty()) return Set.of();
        return CourseSubmission.<CourseSubmission>list("studentId = ?1 and itemId in ?2", studentId,
                items.stream().map(i -> i.id).toList()).stream().map(s -> s.itemId).collect(Collectors.toSet());
    }

    private static Map<Long, List<CourseSubmissionFile>> filesOf(List<Long> submissionIds) {
        if (submissionIds.isEmpty()) return Map.of();
        return CourseSubmissionFile.<CourseSubmissionFile>list("submissionId in ?1 order by id", submissionIds).stream()
                .collect(Collectors.groupingBy(f -> f.submissionId));
    }

    private static FileInfo fileInfo(CourseSubmissionFile f) {
        return new FileInfo(f.id, f.originalName, f.contentType, f.sizeBytes);
    }

    private static Map<Long, String> names(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return AppUser.<AppUser>list("id in ?1", ids).stream().collect(Collectors.toMap(u -> u.id, u -> u.displayName));
    }

    private static String teacherName(Course c) {
        AppUser u = AppUser.findById(c.ownerId);
        return u == null ? "" : u.displayName;
    }

    private static String classroomName(Course c) {
        if (c.classroomId == null) return null;
        Classroom r = Classroom.findById(c.classroomId);
        return r == null ? null : r.name;
    }

    static CourseItem.Kind kind(String s) {
        try {
            return CourseItem.Kind.valueOf(s == null ? "" : s.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("KIND", "Unbekannte Art. Erlaubt: Datei, Aufgabe, Text, Link.");
        }
    }

    /** "PDF, .zip; java" → "pdf,zip,java". */
    static String normalizeTypes(String s) {
        if (s == null || s.isBlank()) return null;
        List<String> list = Arrays.stream(s.split("[,;\\s]+"))
                .map(t -> t.strip().toLowerCase(Locale.ROOT).replaceFirst("^\\.", ""))
                .filter(t -> !t.isEmpty()).distinct().toList();
        for (String t : list) {
            if (!t.matches("^[a-z0-9]{1,10}$")) throw ApiException.badRequest("TYPES", "Ungültiger Dateityp: „" + t + "“.");
        }
        if (list.size() > 20) throw ApiException.badRequest("TYPES", "Höchstens 20 Dateitypen.");
        return list.isEmpty() ? null : String.join(",", list);
    }

    static List<String> types(String s) {
        return s == null || s.isBlank() ? List.of() : List.of(s.split(","));
    }

    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static boolean isWebUrl(String url) {
        if (url == null || url.length() > 2000) return false;
        try {
            URI u = URI.create(url);
            return ("http".equals(u.getScheme()) || "https".equals(u.getScheme())) && u.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String title(String s, int max, String message) {
        String t = s == null ? "" : s.strip();
        if (t.isEmpty() || t.length() > max) throw ApiException.badRequest("TITLE", message.isEmpty() ? "Titel ist zu lang." : message);
        return t;
    }

    private static String blankToNull(String s, int max, String field) {
        if (s == null || s.isBlank()) return null;
        String t = s.strip();
        if (t.length() > max) throw ApiException.badRequest("TOO_LONG", field + " ist zu lang (max. " + max + " Zeichen).");
        return t;
    }
}
