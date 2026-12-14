package at.schoolhub.moodle;

import at.schoolhub.common.TimeProvider;
import at.schoolhub.moodle.MoodleModels.Assignment;
import at.schoolhub.moodle.MoodleModels.Course;
import at.schoolhub.moodle.MoodleModels.MoodleLogin;
import at.schoolhub.moodle.MoodleModels.SiteInfo;
import at.schoolhub.moodle.MoodleModels.Submission;
import at.schoolhub.moodle.MoodleModels.SubmittedFile;
import at.schoolhub.moodle.MoodleModels.UploadFile;
import at.schoolhub.untis.mock.MockSchool;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Demo-Moodle mit Kursen der 4BHITM und Aufgaben relativ zu heute. Abgaben werden im Speicher
 * gehalten (nach einem Neustart des Backends ist der Demo-Stand wieder frisch).
 * Token-Format: {@code mock-<benutzername>}.
 */
@ApplicationScoped
public class MockMoodleGateway implements MoodleGateway {

    public static final String SITE = "Moodle HTL Donaustadt (Demo)";
    private static final ZoneId VIENNA = ZoneId.of("Europe/Vienna");

    @Inject
    TimeProvider time;

    private record State(String status, List<SubmittedFile> files, Instant modified) {
    }

    private final Map<String, Map<Long, State>> state = new ConcurrentHashMap<>();

    @Override
    public String login(String baseUrl, String username, String password) {
        if (MockSchool.person(username).isEmpty() || !MockSchool.DEMO_PASSWORD.equals(password)) {
            throw MoodleException.fromError("invalidlogin", null);
        }
        return "mock-" + username;
    }

    @Override
    public SiteInfo siteInfo(MoodleLogin login) {
        String user = user(login);
        String name = MockSchool.person(user).map(MockSchool.Person::displayName).orElse(user);
        return new SiteInfo(Math.abs(user.hashCode() % 10000) + 100, name, SITE, user);
    }

    @Override
    public List<Course> courses(MoodleLogin login, long userId) {
        List<Course> all = List.of(
                course(11, "4BHITM-POS", "4BHITM Programmieren und Software Engineering", "Thomas Huber", 0),
                course(12, "4BHITM-DBI", "4BHITM Datenbanken und Informationssysteme", "Markus Steiner", 0),
                course(13, "4BHITM-WMC", "4BHITM Web- und Mobile Computing", "Julia Berger", 0),
                course(14, "4BHITM-D", "4BHITM Deutsch", "Eva Moser", 0),
                course(15, "4BHITM-ITP", "4BHITM Informationstechnische Projekte", "Thomas Huber", 0),
                course(16, "4BHITM-E", "4BHITM Englisch", "Katharina Pichler", 0),
                course(21, "3BHITM-POS", "3BHITM Programmieren und Software Engineering", "Thomas Huber", 1));
        if (isTeacher(user(login))) return all.stream().filter(c -> c.id() == 11 || c.id() == 15 || c.id() == 21).toList();
        return all;
    }

    /** {@code yearsAgo} 0 = laufendes Schuljahr. */
    private Course course(long id, String shortName, String fullName, String teacher, int yearsAgo) {
        LocalDate t = today();
        int start = (t.getMonthValue() >= 9 ? t.getYear() : t.getYear() - 1) - yearsAgo;
        Instant from = LocalDate.of(start, 9, 1).atStartOfDay(VIENNA).toInstant();
        Instant to = LocalDate.of(start + 1, 7, 10).atStartOfDay(VIENNA).toInstant();
        return new Course(id, shortName, fullName, from, to, "<p>Kursunterlagen für " + shortName + ".</p>", List.of(teacher));
    }

    @Override
    public List<at.schoolhub.moodle.MoodleModels.Section> contents(MoodleLogin login, long courseId) {
        Course c = courses(login, 0).stream().filter(x -> x.id() == courseId).findFirst()
                .orElseThrow(() -> new MoodleException(MoodleException.Kind.NOT_ALLOWED, "Kein Zugriff auf diesen Kurs."));
        String code = c.shortName().substring(c.shortName().indexOf('-') + 1);
        long base = courseId * 100;
        List<at.schoolhub.moodle.MoodleModels.Module> general = List.of(
                module(base + 1, "forum", "Ankündigungen", null, List.of(), null),
                module(base + 2, "resource", "Kursinformation " + code, null, List.of(file("Kursinformation " + code + ".pdf", 3)), null),
                module(base + 3, "url", "Digitales Schulbuch", null, List.of(), "https://www.digi4school.at/"));
        List<at.schoolhub.moodle.MoodleModels.Module> topic = new java.util.ArrayList<>(List.of(
                module(base + 11, "label", "Hinweis", "<p>Bitte vor der nächsten Stunde die Folien durchsehen.</p>", List.of(), null),
                module(base + 12, "resource", "Folien Kapitel 3", null, List.of(file("Folien Kapitel 3.pdf", 1)), null),
                module(base + 13, "folder", "Beispiele", null,
                        List.of(file("Beispiel 1.pdf", 2), file("Beispiel 2.pdf", 4)), null),
                module(base + 14, "page", "Lernziele", "<p>Ihr könnt die Inhalte erklären und an Beispielen anwenden.</p>", List.of(), null)));
        assignments(login, List.of(courseId)).forEach(a ->
                topic.add(new at.schoolhub.moodle.MoodleModels.Module(a.cmid(), a.id(), "assign", a.name(),
                        "https://moodle.example/mod/assign/view.php?id=" + a.cmid(), a.introHtml(), true, List.of(), null, null)));
        return List.of(
                new at.schoolhub.moodle.MoodleModels.Section(base, 0, "Allgemeines", true, null, general),
                new at.schoolhub.moodle.MoodleModels.Section(base + 1, 1, "Kapitel 3", true,
                        "<p>Aktuelles Kapitel mit Unterlagen und Übungen.</p>", topic),
                new at.schoolhub.moodle.MoodleModels.Section(base + 2, 2, "Kapitel 4", true, null, List.of()));
    }

    private static at.schoolhub.moodle.MoodleModels.Module module(long cmid, String mod, String name, String desc,
                                                                  List<at.schoolhub.moodle.MoodleModels.ModuleFile> files, String external) {
        return new at.schoolhub.moodle.MoodleModels.Module(cmid, cmid, mod, name, "https://moodle.example/mod/" + mod + "/view.php?id=" + cmid,
                desc, true, files, external, null);
    }

    private at.schoolhub.moodle.MoodleModels.ModuleFile file(String name, int daysAgo) {
        return new at.schoolhub.moodle.MoodleModels.ModuleFile(name, "/", "https://moodle.example/webservice/pluginfile.php/1/" + name,
                2048, "application/pdf", today().minusDays(daysAgo).atTime(9, 0).atZone(VIENNA).toInstant());
    }

    @Override
    public String pageContent(MoodleLogin login, long courseId, long cmid) {
        user(login);
        return "<h3>Lernziele</h3><p>Ihr könnt die Inhalte von Kapitel 3 erklären und an Beispielen anwenden.</p>"
                + "<ul><li>Begriffe sicher verwenden</li><li>Beispiele selbst lösen</li></ul>";
    }

    @Override
    public List<at.schoolhub.moodle.MoodleModels.ForumDiscussion> discussions(MoodleLogin login, long forumId) {
        user(login);
        Instant d = today().minusDays(3).atTime(10, 15).atZone(VIENNA).toInstant();
        return List.of(
                new at.schoolhub.moodle.MoodleModels.ForumDiscussion(forumId * 10 + 1, "Willkommen im neuen Schuljahr", "Thomas Huber",
                        d.minusSeconds(86400L * 60), d.minusSeconds(86400L * 60), 0, "<p>Hier findet ihr alle Unterlagen.</p>", true),
                new at.schoolhub.moodle.MoodleModels.ForumDiscussion(forumId * 10 + 2, "Termin für den nächsten Test", "Thomas Huber",
                        d, d, 2, "<p>Der Test ist nächste Woche Dienstag.</p>", false));
    }

    @Override
    public List<at.schoolhub.moodle.MoodleModels.ForumPost> posts(MoodleLogin login, long discussionId) {
        user(login);
        Instant d = today().minusDays(3).atTime(10, 15).atZone(VIENNA).toInstant();
        return List.of(
                new at.schoolhub.moodle.MoodleModels.ForumPost(discussionId * 10, 0, "Termin für den nächsten Test", "Thomas Huber", d,
                        "<p>Der Test ist nächste Woche Dienstag.</p>"),
                new at.schoolhub.moodle.MoodleModels.ForumPost(discussionId * 10 + 1, discussionId * 10, "Re: Termin", "Mia Gruber",
                        d.plusSeconds(3600), "<p>Kommen Streams auch dran?</p>"));
    }

    @Override
    public at.schoolhub.moodle.MoodleModels.Download download(MoodleLogin login, at.schoolhub.moodle.MoodleModels.ModuleFile file) {
        user(login);
        return new at.schoolhub.moodle.MoodleModels.Download(file.name(), "application/pdf",
                at.schoolhub.untis.mock.MiniPdf.page(file.name().replace(".pdf", ""), List.of("Demo-Datei aus dem Beispiel-Moodle.")));
    }

    @Override
    public List<Assignment> assignments(MoodleLogin login, List<Long> courseIds) {
        LocalDate today = today();
        List<Assignment> all = List.of(
                assign(701, 11, "Übung 07: Java Streams",
                        "<p>Lies <code>schueler.csv</code> ein und werte die Daten mit Streams aus. Abgabe als ZIP.</p>",
                        at(today.plusDays(2), 23, 59), null, 3, false),
                assign(702, 12, "Übungsblatt 6: SQL-Joins",
                        "<p>Löse die Aufgaben 1 bis 8 auf dem Übungsblatt. Abgabe als <strong>PDF oder SQL-Datei</strong>.</p>",
                        at(today.plusDays(5), 12, 0), null, 2, false),
                assign(703, 13, "Projekt: Responsive Landingpage",
                        "<p>Gestalte eine Landingpage für ein fiktives Start-up. Mobile first, mindestens zwei Breakpoints.</p>",
                        at(today.plusDays(9), 23, 59), null, 5, false),
                assign(704, 14, "Erörterung: Social Media im Unterricht",
                        "<p>Schreibe eine textgebundene Erörterung (ca. 600 Wörter).</p>",
                        at(today.minusDays(2), 23, 59), null, 1, false),
                assign(705, 15, "Projektauftrag (unterschrieben)",
                        "<p>Ladet den unterschriebenen Projektauftrag eures Teams hoch.</p>",
                        at(today.plusDays(12), 18, 0), null, 1, true),
                assign(706, 16, "Essay: My future job",
                        "<p>Write an essay of about 300 words. Late submissions are accepted until the cut-off date.</p>",
                        at(today.minusDays(1), 23, 59), at(today.plusDays(2), 23, 59), 1, false));
        return all.stream().filter(a -> courseIds.contains(a.courseId())).toList();
    }

    @Override
    public Submission submission(MoodleLogin login, long assignmentId) {
        String user = user(login);
        if (isTeacher(user)) return new Submission("new", null, List.of(), false, false, false, null, null);
        State s = states(user).getOrDefault(assignmentId, initial(assignmentId));
        boolean submitted = "submitted".equals(s.status());
        boolean graded = assignmentId == 704 && submitted;
        return new Submission(s.status(), s.modified(), s.files(), !submitted, !submitted && !s.files().isEmpty(),
                graded, graded ? "Gut (2)" : null,
                assignmentId == 705 ? "Ich bestätige, dass diese Arbeit von unserem Team selbstständig erstellt wurde." : null);
    }

    @Override
    public void saveDraft(MoodleLogin login, long assignmentId, List<UploadFile> files) {
        String user = user(login);
        State s = states(user).getOrDefault(assignmentId, initial(assignmentId));
        if ("submitted".equals(s.status())) throw MoodleException.fromError("nopermissions", "Die Aufgabe ist schon abgegeben.");
        Instant now = time.now();
        List<SubmittedFile> list = files.stream().map(f -> new SubmittedFile(f.name(), f.content().length, now)).toList();
        states(user).put(assignmentId, new State("draft", list, now));
    }

    @Override
    public void submit(MoodleLogin login, long assignmentId, boolean acceptStatement) {
        String user = user(login);
        State s = states(user).getOrDefault(assignmentId, initial(assignmentId));
        if (s.files().isEmpty()) throw MoodleException.fromError("nopermissions", "Es ist noch keine Datei hochgeladen.");
        if (assignmentId == 705 && !acceptStatement) {
            throw MoodleException.fromError("nopermissions", "Die Erklärung muss bestätigt werden.");
        }
        states(user).put(assignmentId, new State("submitted", s.files(), time.now()));
    }

    // ── intern ────────────────────────────────────────────────

    private State initial(long assignmentId) {
        Instant earlier = time.now().minusSeconds(3 * 86400);
        if (assignmentId == 703) return new State("draft", List.of(new SubmittedFile("landingpage_v1.zip", 482_133, earlier)), earlier);
        if (assignmentId == 704) {
            return new State("submitted", List.of(new SubmittedFile("eroerterung_gruber.pdf", 91_420, earlier)), earlier);
        }
        return new State("new", List.of(), null);
    }

    private Map<Long, State> states(String user) {
        return state.computeIfAbsent(user, k -> new ConcurrentHashMap<>());
    }

    private static String user(MoodleLogin login) {
        if (login.token() == null || !login.token().startsWith("mock-")) throw MoodleException.fromError("invalidtoken", null);
        return login.token().substring(5);
    }

    private static boolean isTeacher(String user) {
        return MockSchool.person(user).map(p -> p.personType() == 2).orElse(false);
    }

    private LocalDate today() {
        return time != null ? time.today() : LocalDate.now(VIENNA);
    }

    private static Instant at(LocalDate d, int h, int m) {
        return d.atTime(LocalTime.of(h, m)).atZone(VIENNA).toInstant();
    }

    private static Assignment assign(long id, long course, String name, String intro, Instant due, Instant cutoff,
                                     int maxFiles, boolean statement) {
        return new Assignment(id, id + 9000, course, name, intro, due, cutoff, null, maxFiles, 10L * 1024 * 1024,
                "", true, statement);
    }

    /** Für Tests: Demo-Stand zurücksetzen. */
    public void reset() {
        state.clear();
    }
}
