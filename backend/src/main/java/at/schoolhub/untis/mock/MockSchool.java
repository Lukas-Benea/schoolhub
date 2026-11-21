package at.schoolhub.untis.mock;

import at.schoolhub.untis.UntisModels.Element;
import at.schoolhub.untis.UntisModels.Subject;
import at.schoolhub.untis.UntisModels.TimeUnit;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Erfundene Beispielschule im Stil einer österreichischen HTL. Alle Namen sind fiktiv.
 * Wird vom {@link MockUntisGateway} verwendet, damit die App ohne echten Untis-Zugang vorführbar ist.
 */
public final class MockSchool {

    private MockSchool() {
    }

    public static final String SCHOOL_NAME = "HTL Donaustadt (Demo)";
    public static final String SCHOOL_KEY = "htl-demo";

    // ── Zeitraster ────────────────────────────────────────────
    public static final List<TimeUnit> TIMEGRID = List.of(
            unit("1", "08:00", "08:50"),
            unit("2", "08:50", "09:40"),
            unit("3", "09:55", "10:45"),
            unit("4", "10:45", "11:35"),
            unit("5", "11:45", "12:35"),
            unit("6", "12:35", "13:25"),
            unit("7", "13:25", "14:15"),
            unit("8", "14:15", "15:05"),
            unit("9", "15:05", "15:55"),
            unit("10", "16:05", "16:55"));

    // ── Fächer ────────────────────────────────────────────────
    public static final List<Subject> SUBJECTS = List.of(
            new Subject(1, "AM", "Angewandte Mathematik", "#4F7CFF"),
            new Subject(2, "D", "Deutsch", "#E5484D"),
            new Subject(3, "E", "Englisch", "#F76B15"),
            new Subject(4, "POS", "Programmieren und Software Engineering", "#30A46C"),
            new Subject(5, "DBI", "Datenbanken und Informationssysteme", "#12A594"),
            new Subject(6, "WMC", "Web- und Mobile Computing", "#8E4EC6"),
            new Subject(7, "MEDT", "Medientechnik", "#D6409F"),
            new Subject(8, "NVS", "Netzwerke und verteilte Systeme", "#0090FF"),
            new Subject(9, "SYP", "Systemplanung und Projektentwicklung", "#FFB224"),
            new Subject(10, "ITP", "Informationstechnische Projekte", "#46A758"),
            new Subject(11, "BWM", "Betriebswirtschaft und Management", "#978365"),
            new Subject(12, "GGP", "Geografie, Geschichte und Politische Bildung", "#AD7F58"),
            new Subject(13, "RK", "Religion (katholisch)", "#7C66DC"),
            new Subject(14, "BSPK", "Bewegung und Sport", "#29A383"),
            new Subject(15, "NW", "Naturwissenschaften", "#3E63DD"));

    // ── Lehrkräfte ────────────────────────────────────────────
    public static final List<Element> TEACHERS = List.of(
            new Element(101, "HUB", "Thomas Huber"),
            new Element(102, "WAG", "Sabine Wagner"),
            new Element(103, "STE", "Markus Steiner"),
            new Element(104, "MOS", "Julia Moser"),
            new Element(105, "BAU", "Andreas Bauer"),
            new Element(106, "PIC", "Katharina Pichler"),
            new Element(107, "LEI", "Stefan Leitner"),
            new Element(108, "EGG", "Claudia Egger"),
            new Element(109, "FUC", "Michael Fuchs"),
            new Element(110, "SCH", "Elisabeth Schwarz"),
            new Element(111, "BRU", "Florian Brunner"),
            new Element(112, "WIN", "Theresa Winkler"),
            new Element(113, "HOF", "Daniel Hofer"));

    // ── Räume ─────────────────────────────────────────────────
    public static final List<Element> ROOMS = List.of(
            new Element(201, "E58", "Stammklasse 4BHITM"),
            new Element(202, "E59", "Stammklasse 4AHITM"),
            new Element(203, "E60", "Stammklasse 3BHITM"),
            new Element(204, "E61", "Stammklasse 2AHIF"),
            new Element(205, "LAB1", "EDV-Labor 1"),
            new Element(206, "LAB2", "EDV-Labor 2"),
            new Element(207, "LAB3", "Medienlabor"),
            new Element(208, "NWL", "Netzwerklabor"),
            new Element(209, "TH1", "Turnsaal 1"),
            new Element(210, "AULA", "Aula"),
            new Element(211, "BIB", "Bibliothek"),
            new Element(212, "1.12", "Klassenraum 1.12"));

    // ── Klassen ───────────────────────────────────────────────
    public static final List<Element> KLASSEN = List.of(
            new Element(301, "4BHITM", "4. Jahrgang Medientechnik B"),
            new Element(302, "4AHITM", "4. Jahrgang Medientechnik A"),
            new Element(303, "3BHITM", "3. Jahrgang Medientechnik B"),
            new Element(304, "2AHIF", "2. Jahrgang Informatik A"));

    /** Stammraum je Klasse. */
    public static final Map<String, String> HOME_ROOM = Map.of(
            "4BHITM", "E58", "4AHITM", "E59", "3BHITM", "E60", "2AHIF", "E61");

    /** Eine Stunde im Wochenraster: Tag, Einheit (1-basiert), Fach, Lehrkraft, Raum (null = Stammraum). */
    public record Slot(DayOfWeek day, int unit, String subject, String teacher, String room) {
    }

    /** Stundenpläne der Klassen. 4BHITM ist vollständig ausgearbeitet, die anderen sind kürzer. */
    public static final Map<String, List<Slot>> WEEK_PLANS = Map.of(
            "4BHITM", List.of(
                    s(DayOfWeek.MONDAY, 1, "AM", "WAG"), s(DayOfWeek.MONDAY, 2, "AM", "WAG"),
                    s(DayOfWeek.MONDAY, 3, "POS", "HUB", "LAB1"), s(DayOfWeek.MONDAY, 4, "POS", "HUB", "LAB1"),
                    s(DayOfWeek.MONDAY, 5, "D", "MOS"), s(DayOfWeek.MONDAY, 6, "E", "PIC"),
                    s(DayOfWeek.MONDAY, 8, "BSPK", "FUC", "TH1"), s(DayOfWeek.MONDAY, 9, "BSPK", "FUC", "TH1"),

                    s(DayOfWeek.TUESDAY, 1, "DBI", "STE", "LAB2"), s(DayOfWeek.TUESDAY, 2, "DBI", "STE", "LAB2"),
                    s(DayOfWeek.TUESDAY, 3, "WMC", "BAU", "LAB1"), s(DayOfWeek.TUESDAY, 4, "WMC", "BAU", "LAB1"),
                    s(DayOfWeek.TUESDAY, 5, "GGP", "SCH"), s(DayOfWeek.TUESDAY, 6, "RK", "WIN"),
                    s(DayOfWeek.TUESDAY, 7, "BWM", "EGG"),

                    s(DayOfWeek.WEDNESDAY, 1, "MEDT", "LEI", "LAB3"), s(DayOfWeek.WEDNESDAY, 2, "MEDT", "LEI", "LAB3"),
                    s(DayOfWeek.WEDNESDAY, 3, "MEDT", "LEI", "LAB3"), s(DayOfWeek.WEDNESDAY, 4, "E", "PIC"),
                    s(DayOfWeek.WEDNESDAY, 5, "AM", "WAG"), s(DayOfWeek.WEDNESDAY, 6, "D", "MOS"),

                    s(DayOfWeek.THURSDAY, 1, "NVS", "BRU", "NWL"), s(DayOfWeek.THURSDAY, 2, "NVS", "BRU", "NWL"),
                    s(DayOfWeek.THURSDAY, 3, "SYP", "HOF"), s(DayOfWeek.THURSDAY, 4, "SYP", "HOF"),
                    s(DayOfWeek.THURSDAY, 5, "POS", "HUB", "LAB1"), s(DayOfWeek.THURSDAY, 6, "POS", "HUB", "LAB1"),
                    s(DayOfWeek.THURSDAY, 8, "ITP", "HUB", "LAB2"), s(DayOfWeek.THURSDAY, 9, "ITP", "HUB", "LAB2"),

                    s(DayOfWeek.FRIDAY, 1, "E", "PIC"), s(DayOfWeek.FRIDAY, 2, "D", "MOS"),
                    s(DayOfWeek.FRIDAY, 3, "WMC", "BAU", "LAB1"), s(DayOfWeek.FRIDAY, 4, "DBI", "STE", "LAB2"),
                    s(DayOfWeek.FRIDAY, 5, "AM", "WAG")),
            "4AHITM", List.of(
                    s(DayOfWeek.MONDAY, 1, "POS", "STE", "LAB2"), s(DayOfWeek.MONDAY, 2, "POS", "STE", "LAB2"),
                    s(DayOfWeek.MONDAY, 3, "E", "PIC"), s(DayOfWeek.MONDAY, 4, "AM", "WAG"),
                    s(DayOfWeek.TUESDAY, 1, "MEDT", "LEI", "LAB3"), s(DayOfWeek.TUESDAY, 2, "MEDT", "LEI", "LAB3"),
                    s(DayOfWeek.TUESDAY, 3, "D", "MOS"), s(DayOfWeek.TUESDAY, 4, "NVS", "BRU", "NWL"),
                    s(DayOfWeek.WEDNESDAY, 1, "WMC", "HUB", "LAB1"), s(DayOfWeek.WEDNESDAY, 2, "WMC", "HUB", "LAB1"),
                    s(DayOfWeek.WEDNESDAY, 3, "DBI", "STE", "LAB2"), s(DayOfWeek.WEDNESDAY, 4, "GGP", "SCH"),
                    s(DayOfWeek.THURSDAY, 1, "AM", "WAG"), s(DayOfWeek.THURSDAY, 2, "SYP", "HOF"),
                    s(DayOfWeek.THURSDAY, 3, "BSPK", "FUC", "TH1"), s(DayOfWeek.THURSDAY, 4, "BSPK", "FUC", "TH1"),
                    s(DayOfWeek.FRIDAY, 1, "POS", "HUB", "LAB1"), s(DayOfWeek.FRIDAY, 2, "POS", "HUB", "LAB1"),
                    s(DayOfWeek.FRIDAY, 3, "E", "PIC"), s(DayOfWeek.FRIDAY, 4, "BWM", "EGG")),
            "3BHITM", List.of(
                    s(DayOfWeek.MONDAY, 5, "POS", "HUB", "LAB2"), s(DayOfWeek.MONDAY, 6, "POS", "HUB", "LAB2"),
                    s(DayOfWeek.TUESDAY, 1, "AM", "WAG"), s(DayOfWeek.TUESDAY, 2, "NW", "EGG"),
                    s(DayOfWeek.WEDNESDAY, 5, "MEDT", "LEI", "LAB3"), s(DayOfWeek.WEDNESDAY, 6, "MEDT", "LEI", "LAB3"),
                    s(DayOfWeek.THURSDAY, 1, "D", "MOS"), s(DayOfWeek.THURSDAY, 2, "E", "PIC"),
                    s(DayOfWeek.FRIDAY, 1, "WMC", "BAU", "LAB1"), s(DayOfWeek.FRIDAY, 2, "WMC", "BAU", "LAB1")),
            "2AHIF", List.of(
                    s(DayOfWeek.MONDAY, 1, "D", "MOS"), s(DayOfWeek.MONDAY, 2, "E", "PIC"),
                    s(DayOfWeek.TUESDAY, 5, "POS", "HUB", "LAB1"), s(DayOfWeek.TUESDAY, 6, "POS", "HUB", "LAB1"),
                    s(DayOfWeek.WEDNESDAY, 1, "AM", "WAG"), s(DayOfWeek.WEDNESDAY, 2, "NW", "EGG"),
                    s(DayOfWeek.FRIDAY, 5, "DBI", "STE", "LAB2"), s(DayOfWeek.FRIDAY, 6, "DBI", "STE", "LAB2")));

    // ── Personen / Demo-Konten ────────────────────────────────

    /** Demo-Person mit Untis-Login. Passwort ist bei allen {@code demo}. */
    public record Person(String username, int personId, int personType, String displayName, String klasse,
                         String otpSecret) {
    }

    public static final String DEMO_PASSWORD = "demo";
    /** Fester Base32-Secret für die Vorführung des Secret-/OTP-Logins. */
    public static final String DEMO_OTP_SECRET = "JBSWY3DPEHPK3PXP";

    public static final List<Person> PEOPLE = List.of(
            new Person("schueler", 5001, 5, "Mia Gruber", "4BHITM", DEMO_OTP_SECRET),
            new Person("lehrer", 101, 2, "Thomas Huber", null, DEMO_OTP_SECRET),
            new Person("schueler2", 5002, 5, "Jonas Mayer", "4BHITM", DEMO_OTP_SECRET),
            new Person("schueler3", 5101, 5, "Lea Hofbauer", "4AHITM", DEMO_OTP_SECRET));

    /** Weitere Schüler:innen der 4BHITM (für spätere Stufen: Klassenräume, Chats). */
    public static final List<String> STUDENTS_4BHITM = List.of(
            "Mia Gruber", "Jonas Mayer", "Emma Wimmer", "Paul Lechner", "Sophie Aigner", "Elias Reiter",
            "Hannah Fischer", "Noah Koller", "Laura Haas", "David Schmid", "Anna Holzer", "Felix Weber",
            "Lena Berger", "Tobias Strasser", "Marie Kogler", "Simon Eder", "Valentina Pöll", "Luca Ebner");

    /** Weitere Klassenlisten (kürzer, reichen für Vorführungen). */
    public static final Map<String, List<String>> ROSTERS = Map.of(
            "4BHITM", STUDENTS_4BHITM,
            "4AHITM", List.of("Lea Hofbauer", "Maximilian Steindl", "Clara Wieser", "Jakob Pfeiffer", "Nina Rauch",
                    "Leon Kainz", "Mira Strobl", "Benedikt Url"),
            "3BHITM", List.of("Ella Mairhofer", "Moritz Haider", "Sarah Gartner", "Julian Pichl", "Leonie Brandl",
                    "Fabian Hackl"),
            "2AHIF", List.of("Amelie Hörmann", "Samuel Lang", "Johanna Riedl", "Matteo Zauner", "Lisa Krenn",
                    "Adrian Seidl"));

    /** Klassenvorstand je Klasse (Lehrerkürzel). */
    public static final Map<String, String> HEAD_TEACHER = Map.of(
            "4BHITM", "HUB", "4AHITM", "STE", "3BHITM", "LEI", "2AHIF", "MOS");

    /** Klassensprecher:in je Klasse. */
    public static final Map<String, String> CLASS_REP = Map.of(
            "4BHITM", "Jonas Mayer", "4AHITM", "Clara Wieser");

    /** Benutzername einer Person aus der Klassenliste (Demo-Konten behalten ihren Login-Namen). */
    public static String usernameFor(String displayName) {
        return PEOPLE.stream().filter(p -> p.displayName().equals(displayName)).map(Person::username).findFirst()
                .orElseGet(() -> slug(displayName));
    }

    /** Benutzername einer Lehrkraft (Thomas Huber ist das Demo-Konto "lehrer"). */
    public static String teacherUsername(String code) {
        return PEOPLE.stream().filter(p -> p.personType() == 2)
                .filter(p -> teacher(code).map(t -> t.id() == p.personId()).orElse(false))
                .map(Person::username).findFirst().orElse(code.toLowerCase());
    }

    static String slug(String name) {
        return name.toLowerCase()
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
                .replaceAll("[^a-z]+", ".").replaceAll("^\\.|\\.$", "");
    }

    public static Optional<Person> person(String username) {
        return PEOPLE.stream().filter(p -> p.username().equalsIgnoreCase(username)).findFirst();
    }

    public static Optional<Element> teacher(String code) {
        return TEACHERS.stream().filter(t -> t.name().equals(code)).findFirst();
    }

    public static Optional<Element> room(String code) {
        return ROOMS.stream().filter(r -> r.name().equals(code)).findFirst();
    }

    public static Optional<Element> klasse(String name) {
        return KLASSEN.stream().filter(k -> k.name().equals(name)).findFirst();
    }

    public static Optional<Subject> subject(String code) {
        return SUBJECTS.stream().filter(s -> s.name().equals(code)).findFirst();
    }

    private static Slot s(DayOfWeek day, int unit, String subject, String teacher) {
        return new Slot(day, unit, subject, teacher, null);
    }

    private static Slot s(DayOfWeek day, int unit, String subject, String teacher, String room) {
        return new Slot(day, unit, subject, teacher, room);
    }

    private static TimeUnit unit(String name, String start, String end) {
        return new TimeUnit(name, LocalTime.parse(start), LocalTime.parse(end));
    }
}
