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
        if (isTeacher(user(login))) {
            return List.of(new Course(11, "4BHITM-POS", "4BHITM Programmieren und Software Engineering"),
                    new Course(15, "4BHITM-ITP", "4BHITM Informationstechnische Projekte"));
        }
        return List.of(
                new Course(11, "4BHITM-POS", "4BHITM Programmieren und Software Engineering"),
                new Course(12, "4BHITM-DBI", "4BHITM Datenbanken und Informationssysteme"),
                new Course(13, "4BHITM-WMC", "4BHITM Web- und Mobile Computing"),
                new Course(14, "4BHITM-D", "4BHITM Deutsch"),
                new Course(15, "4BHITM-ITP", "4BHITM Informationstechnische Projekte"),
                new Course(16, "4BHITM-E", "4BHITM Englisch"));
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
