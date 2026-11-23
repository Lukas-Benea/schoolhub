package at.schoolhub.untis.mock;

import at.schoolhub.calendar.CalendarEvent;
import at.schoolhub.calendar.EventKind;
import at.schoolhub.chat.Chat;
import at.schoolhub.grades.GradeCategory;
import at.schoolhub.grades.GradeColumn;
import at.schoolhub.grades.GradeEntry;
import at.schoolhub.grades.Gradebook;
import at.schoolhub.chat.ChatMessage;
import at.schoolhub.chat.ChatParticipant;
import at.schoolhub.chat.ChatRead;
import at.schoolhub.classroom.Announcement;
import at.schoolhub.classroom.AnnouncementComment;
import at.schoolhub.classroom.ClassRole;
import at.schoolhub.classroom.Classroom;
import at.schoolhub.classroom.ClassroomMember;
import at.schoolhub.classroom.ClassroomSync;
import at.schoolhub.files.ContentTypes;
import at.schoolhub.files.FileFolder;
import at.schoolhub.files.FileStorage;
import at.schoolhub.files.StoredFile;
import at.schoolhub.untis.UntisGatewaySelector;
import at.schoolhub.untis.UntisModels.Element;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.AuthSource;
import at.schoolhub.user.Role;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Füllt im Demo-Modus die Beispielschule: alle Schüler:innen und Lehrkräfte als Konten,
 * Klassenräume mit Mitgliedern sowie ein paar Ankündigungen und Dateien. Läuft bei jedem Start,
 * legt aber nur an, was noch fehlt.
 */
@ApplicationScoped
public class MockSeeder {

    private static final Logger LOG = Logger.getLogger(MockSeeder.class);

    @Inject
    UntisGatewaySelector untis;
    @Inject
    ClassroomSync sync;
    @Inject
    FileStorage storage;

    @Transactional
    void onStart(@Observes @Priority(500) StartupEvent event) {
        if (!untis.isMock()) return;
        String school = MockSchool.SCHOOL_KEY;

        for (Element k : MockSchool.KLASSEN) {
            Classroom c = sync.ensure(school, k.name(), k.longName());
            if (c.untisKlasseId == null) c.untisKlasseId = k.id();

            for (String name : MockSchool.ROSTERS.getOrDefault(k.name(), List.of())) {
                AppUser u = user(school, MockSchool.usernameFor(name), name, Role.SCHUELER, k.name());
                ClassRole role = name.equals(MockSchool.CLASS_REP.get(k.name())) ? ClassRole.CLASS_REP : ClassRole.STUDENT;
                boolean isNew = ClassroomMember.of(c.id, u.id).isEmpty();
                ClassroomMember m = sync.join(c, u.id, role, false);
                if (isNew) m.role = role; // spätere Änderungen durch Lehrkräfte bleiben erhalten
            }

            Set<String> teacherCodes = new TreeSet<>();
            MockSchool.WEEK_PLANS.getOrDefault(k.name(), List.of()).forEach(s -> teacherCodes.add(s.teacher()));
            for (String code : teacherCodes) {
                Element t = MockSchool.teacher(code).orElseThrow();
                AppUser u = user(school, MockSchool.teacherUsername(code), t.longName(), Role.LEHRER, null);
                sync.join(c, u.id, ClassRole.TEACHER, code.equals(MockSchool.HEAD_TEACHER.get(k.name())));
            }
        }
        seedContent(school);
        seedChats(school);
        seedEvents(school);
        seedGrades(school);
        seedCourses(school);
        LOG.info("Demo-Schule bereit (Klassenräume, Mitglieder, Beispielinhalte).");
    }

    private AppUser user(String school, String username, String displayName, Role role, String klasse) {
        AppUser u = AppUser.find(AuthSource.UNTIS, school, username).orElseGet(() -> {
            AppUser n = new AppUser();
            n.authSource = AuthSource.UNTIS;
            n.school = school;
            n.username = username;
            n.displayName = displayName;
            n.role = role;
            n.klasse = klasse;
            MockSchool.person(username).ifPresent(p -> {
                n.untisPersonId = p.personId();
                n.untisPersonType = p.personType();
            });
            return n;
        });
        u.persist();
        return u;
    }

    // ── Beispielinhalte ───────────────────────────────────────

    private void seedContent(String school) {
        Classroom c4b = Classroom.find(school, "4BHITM").orElseThrow();
        if (Announcement.count("classroomId", c4b.id) > 0) return;

        Map<String, AppUser> u = Map.of(
                "HUB", byName(school, MockSchool.teacherUsername("HUB")),
                "WAG", byName(school, MockSchool.teacherUsername("WAG")),
                "MOS", byName(school, MockSchool.teacherUsername("MOS")),
                "STE", byName(school, MockSchool.teacherUsername("STE")),
                "JONAS", byName(school, MockSchool.usernameFor("Jonas Mayer")),
                "EMMA", byName(school, MockSchool.usernameFor("Emma Wimmer")));

        FileFolder am = folder(c4b, "AM", u.get("WAG"));
        FileFolder itp = folder(c4b, "ITP", u.get("HUB"));
        FileFolder pos = folder(c4b, "POS", u.get("HUB"));

        file(c4b, am, null, u.get("WAG"), "Formelsammlung Differentialrechnung.pdf", MiniPdf.page(
                "Formelsammlung Differentialrechnung", List.of(
                        "Potenzregel: (x^n)' = n * x^(n-1)",
                        "Produktregel: (u * v)' = u' * v + u * v'",
                        "Quotientenregel: (u / v)' = (u' * v - u * v') / v^2",
                        "Kettenregel: f(g(x))' = f'(g(x)) * g'(x)",
                        "",
                        "Erlaubt bei der Schularbeit. Bitte ohne eigene Notizen ausdrucken.")), days(9));
        file(c4b, pos, null, u.get("HUB"), "Übung 07 – Streams.txt", """
                Übung 07: Java Streams

                1. Lies die Datei schueler.csv ein und gib alle Schüler:innen der 4BHITM aus.
                2. Berechne den Notendurchschnitt pro Fach mit Collectors.groupingBy.
                3. Finde die drei besten Schüler:innen in POS.

                Abgabe: als ZIP im Ordner POS, Dateiname nachname_ue07.zip
                """.getBytes(StandardCharsets.UTF_8), days(4));

        Announcement a1 = announcement(c4b, u.get("HUB"), """
                Projektabgabe ITP

                Die Abgabe für das Semesterprojekt ist am Freitag, 18. Dezember. Bitte ladet bis Ende nächster Woche euren \
                Projektauftrag (unterschrieben) im Ordner ITP hoch. Die Vorlage hängt an dieser Ankündigung.

                Fragen gerne hier in den Kommentaren.""", true, days(3));
        file(c4b, null, a1, u.get("HUB"), "Projektauftrag Vorlage.pdf", MiniPdf.page("Projektauftrag ITP", List.of(
                "Projekttitel: ______________________________",
                "Team (max. 3 Personen): ______________________________",
                "Betreuende Lehrkraft: Thomas Huber",
                "",
                "Ziel des Projekts:",
                "______________________________________________",
                "",
                "Meilensteine:",
                "1. Konzept      2. Prototyp      3. Abgabe und Präsentation",
                "",
                "Unterschriften: ____________________")), days(3));
        comment(a1, u.get("JONAS"), "Dürfen wir auch zu dritt arbeiten?", days(3).plus(Duration.ofHours(2)));
        comment(a1, u.get("HUB"), "Ja, maximal drei Personen pro Team.", days(3).plus(Duration.ofHours(3)));

        announcement(c4b, u.get("WAG"), """
                Die Schularbeit in Angewandter Mathematik findet wie geplant statt.

                Stoff: Kapitel 3 bis 5 (Differentialrechnung). Die Formelsammlung liegt im Ordner AM und darf \
                ausgedruckt mitgenommen werden.""", false, days(1));
        Announcement a3 = announcement(c4b, u.get("JONAS"),
                "Erinnerung: Bitte bis Mittwoch 12 € für den Wandertag bei mir abgeben. Danke!", false,
                Instant.now().minus(Duration.ofHours(5)));
        comment(a3, u.get("EMMA"), "Geht auch per Überweisung?", Instant.now().minus(Duration.ofHours(4)));
        announcement(c4b, u.get("MOS"), """
                Lektüre für Jänner: Bitte besorgt euch „Der Process“ von Franz Kafka (Reclam). \
                Wir beginnen nach den Weihnachtsferien mit dem ersten Kapitel.""", false, days(6));

        Classroom c4a = Classroom.find(school, "4AHITM").orElseThrow();
        announcement(c4a, u.get("STE"), "Willkommen im Klassenraum der 4AHITM! Hier findet ihr ab jetzt alle Infos und Unterlagen.",
                true, days(12));
    }

    // ── Beispiel-Termine ──────────────────────────────────────

    private void seedEvents(String school) {
        if (CalendarEvent.count() > 0) return;
        Classroom c4b = Classroom.find(school, "4BHITM").orElseThrow();
        AppUser wagner = byName(school, MockSchool.teacherUsername("WAG"));
        AppUser steiner = byName(school, MockSchool.teacherUsername("STE"));
        AppUser huber = byName(school, MockSchool.teacherUsername("HUB"));
        AppUser jonas = byName(school, MockSchool.usernameFor("Jonas Mayer"));
        AppUser mia = byName(school, MockSchool.usernameFor("Mia Gruber"));
        LocalDate today = LocalDate.now(VIENNA);

        LocalDate saDay = next(today.plusDays(5), DayOfWeek.WEDNESDAY);
        event(c4b, wagner, EventKind.SCHULARBEIT, "Schularbeit AM", "AM",
                "Kapitel 3 bis 5 (Differentialrechnung). Formelsammlung aus dem Ordner AM ist erlaubt.",
                saDay, LocalTime.of(11, 45), LocalTime.of(12, 35));
        event(c4b, steiner, EventKind.TEST, "Test DBI: SQL-Joins", "DBI",
                "Inner, Left und Self Joins. Übungsblatt 6 wiederholen.",
                next(today.plusDays(3), DayOfWeek.FRIDAY), LocalTime.of(10, 45), LocalTime.of(11, 35));
        LocalDate projectDue = LocalDate.of(2026, 12, 18).isAfter(today) ? LocalDate.of(2026, 12, 18) : next(today.plusDays(21), DayOfWeek.FRIDAY);
        event(c4b, huber, EventKind.ABGABE, "Abgabe Semesterprojekt ITP", "ITP",
                "Abgabe als ZIP im Ordner ITP, Präsentation in der Woche danach.", projectDue, null, null);
        event(c4b, huber, EventKind.TEST, "Test 2: Collections und Streams", "POS",
                "Listen, Maps, Streams. Übungen 05 bis 07 wiederholen.",
                next(today.plusDays(12), DayOfWeek.TUESDAY), LocalTime.of(8, 0), LocalTime.of(8, 50));
        event(c4b, jonas, EventKind.TEST, "Vokabeltest Englisch Unit 5", "E", null,
                next(today.plusDays(10), DayOfWeek.MONDAY), LocalTime.of(12, 35), LocalTime.of(13, 25));
        event(c4b, jonas, EventKind.TERMIN, "Wandertag Kahlenberg", null,
                "Treffpunkt 8:00 Heiligenstadt. Bitte festes Schuhwerk.", next(today.plusDays(8), DayOfWeek.THURSDAY), null, null);

        CalendarEvent dentist = event(null, mia, EventKind.TERMIN, "Zahnarzt", null, null,
                today.plusDays(2), LocalTime.of(15, 30), LocalTime.of(16, 15));
        dentist.scope = CalendarEvent.Scope.PRIVATE;
        CalendarEvent study = event(null, mia, EventKind.TERMIN, "Lerngruppe AM mit Jonas", "AM", "Bibliothek, Kapitel 4 üben",
                saDay.minusDays(2), LocalTime.of(14, 0), LocalTime.of(16, 0));
        study.scope = CalendarEvent.Scope.PRIVATE;
    }

    private static final java.time.ZoneId VIENNA = java.time.ZoneId.of("Europe/Vienna");

    private static LocalDate next(LocalDate from, DayOfWeek day) {
        return from.with(java.time.temporal.TemporalAdjusters.nextOrSame(day));
    }

    private CalendarEvent event(Classroom c, AppUser owner, EventKind kind, String title, String subject, String description,
                                LocalDate date, LocalTime start, LocalTime end) {
        CalendarEvent e = new CalendarEvent();
        e.scope = c == null ? CalendarEvent.Scope.PRIVATE : CalendarEvent.Scope.CLASS;
        e.classroomId = c == null ? null : c.id;
        e.owner = owner;
        e.kind = kind;
        e.title = title;
        e.subjectCode = subject;
        e.description = description;
        e.date = date;
        e.startTime = start;
        e.endTime = end;
        e.persist();
        return e;
    }

    // ── Beispiel-Notenbücher ──────────────────────────────────

    private void seedGrades(String school) {
        if (Gradebook.count() > 0) return;
        Classroom c4b = Classroom.find(school, "4BHITM").orElseThrow();
        // IDs statt m.user: frisch angelegte Mitgliedschaften haben die Verknüpfung in dieser Transaktion noch nicht geladen
        List<Long> ids = ClassroomMember.<ClassroomMember>list("id.classroomId", c4b.id).stream()
                .filter(m -> m.role != ClassRole.TEACHER).map(m -> m.id.userId).toList();
        List<AppUser> students = AppUser.list("id in ?1", ids);
        AppUser huber = byName(school, MockSchool.teacherUsername("HUB"));
        AppUser wagner = byName(school, MockSchool.teacherUsername("WAG"));
        LocalDate today = LocalDate.now(VIENNA);

        Gradebook pos = book(c4b, huber, "POS", "POS 4BHITM", true);
        Map<String, GradeCategory> pc = categories(pos);
        GradeColumn test = column(pos, pc.get("Tests und Abgaben"), "Test 1: Objektorientierung", "TEST", "POINTS", 40, today.minusDays(30), true);
        GradeColumn ue = column(pos, pc.get("Tests und Abgaben"), "Übung 05: Collections", "ABGABE", "GRADE", 0, today.minusDays(18), true);
        GradeColumn mit = column(pos, pc.get("Mitarbeit"), "Mitarbeit Oktober", "MITARBEIT", "GRADE", 0, today.minusDays(25), true);
        GradeColumn proj = column(pos, pc.get("Tests und Abgaben"), "Projekt Zwischenstand", "ABGABE", "GRADE", 0, today.minusDays(4), false);

        Gradebook am = book(c4b, wagner, "AM", "Angewandte Mathematik 4BHITM", false);
        Map<String, GradeCategory> ac = categories(am);
        GradeColumn sa = column(am, ac.get("Schularbeiten"), "1. Schularbeit", "SCHULARBEIT", "GRADE", 0, today.minusDays(35), true);
        GradeColumn amMit = column(am, ac.get("Mitarbeit"), "Mitarbeit 1. Quartal", "MITARBEIT", "GRADE", 0, today.minusDays(10), true);

        int[] dist = {1, 2, 2, 3, 3, 3, 4, 2, 1, 4, 5, 3};
        for (AppUser s : students) {
            boolean mia = s.username.equals("schueler");
            int h = Math.abs(s.displayName.hashCode());
            entry(test, s, null, mia ? 31.0 : 14 + (h % 27));
            entry(ue, s, (double) (mia ? 1 : dist[h % dist.length]), null);
            entry(mit, s, (double) (mia ? 2 : dist[(h / 7) % dist.length]), null);
            entry(proj, s, (double) (mia ? 2 : dist[(h / 3) % dist.length]), null);
            entry(sa, s, (double) (mia ? 3 : dist[(h / 11) % dist.length]), null);
            entry(amMit, s, (double) (mia ? 2 : dist[(h / 5) % dist.length]), null);
        }
    }

    // ── Kurse ─────────────────────────────────────────────────

    /**
     * Demo-Kurse der 4BHITM im laufenden Schuljahr und zwei aus früheren Jahren (für die Reiter "2. Jahr", "3. Jahr").
     * Enthält einen Entwurf, einen Abschnitt im Entwurf, eine geplante Freigabe und Abgaben.
     */
    private void seedCourses(String school) {
        if (at.schoolhub.course.Course.count() > 0) return;
        Classroom c4b = Classroom.find(school, "4BHITM").orElseThrow();
        List<Long> studentIds = ClassroomMember.<ClassroomMember>list("id.classroomId", c4b.id).stream()
                .filter(m -> m.role != ClassRole.TEACHER).map(m -> m.id.userId).toList();
        AppUser huber = byName(school, MockSchool.teacherUsername("HUB"));
        AppUser wagner = byName(school, MockSchool.teacherUsername("WAG"));
        AppUser mia = byName(school, MockSchool.usernameFor("Mia Gruber"));
        AppUser jonas = byName(school, MockSchool.usernameFor("Jonas Mayer"));
        LocalDate today = LocalDate.now(VIENNA);
        int year = at.schoolhub.course.SchoolYear.of(today);

        var pos = course(school, year, "Programmieren und Software Engineering", "POS", huber, c4b, studentIds,
                "Java, Collections, Streams und das Semesterprojekt. Abgaben bitte immer als ZIP.");
        var allg = section(pos, "Allgemeines", 0, true);
        item(pos, allg, "TEXT", "Willkommen im Kurs", "Hier findet ihr Unterlagen, Übungen und Abgaben für POS. "
                + "Fragen bitte im Klassenchat oder direkt an mich.", null, true, null, null, null, today.minusDays(60));
        fileItem(pos, allg, "Semesterplan POS", "Semesterplan POS 4BHITM.pdf", MiniPdf.page("Semesterplan POS 4BHITM",
                List.of("Sept: Wiederholung OOP", "Okt: Collections", "Nov: Streams und Lambdas", "Dez: Semesterprojekt")), today.minusDays(60));
        item(pos, allg, "LINK", "Java-Dokumentation (Java 21)", null, "https://docs.oracle.com/en/java/javase/21/docs/api/",
                true, null, null, null, today.minusDays(60));

        var streams = section(pos, "Collections und Streams", 1, true);
        fileItem(pos, streams, "Folien: Streams und Lambdas", "Folien Streams.pdf", MiniPdf.page("Streams und Lambdas",
                List.of("filter, map, reduce", "Collectors.groupingBy", "Methodenreferenzen")), today.minusDays(2));
        var ue7 = item(pos, streams, "ASSIGNMENT", "Übung 07: Collections", "Implementiert die Klasse Library mit Map und Set. "
                + "Abgabe als ZIP mit allen .java-Dateien.", null, true, null, dueAt(today.minusDays(5)), "zip,java", today.minusDays(14));
        item(pos, streams, "ASSIGNMENT", "Übung 08: Streams", "Löst die Aufgaben 1 bis 6 mit Streams, ohne Schleifen.",
                null, true, null, dueAt(today.plusDays(3)), "zip", today.minusDays(2));
        submission(ue7, mia, "uebung07_gruber.zip", today.minusDays(6), false);
        submission(ue7, jonas, "uebung07_mayer.zip", today.minusDays(4), true);

        var proj = section(pos, "Semesterprojekt: Bibliotheksverwaltung", 2, true);
        item(pos, proj, "TEXT", "Projektauftrag", "Der Projektauftrag wird nach der Besprechung freigegeben.",
                null, true, today.plusDays(7).atStartOfDay(VIENNA).toInstant(), null, null, today.minusDays(1));
        item(pos, proj, "ASSIGNMENT", "Projektabgabe", "Entwurf – Details folgen.", null, false, null,
                dueAt(today.plusDays(30)), "zip,pdf", today.minusDays(1));
        var test = section(pos, "Vorbereitung Test 2", 3, false);
        fileItem(pos, test, "Übungsblatt Test 2", "Uebungsblatt Test 2.pdf", MiniPdf.page("Übungsblatt Test 2",
                List.of("Aufgabe 1: groupingBy", "Aufgabe 2: flatMap")), today.minusDays(1));

        var am = course(school, year, "Angewandte Mathematik", "AM", wagner, c4b, studentIds,
                "Differentialrechnung und Statistik.");
        var amAllg = section(am, "Kapitel 3: Differentialrechnung", 0, true);
        fileItem(am, amAllg, "Formelsammlung", "Formelsammlung Differentialrechnung.pdf", MiniPdf.page("Formelsammlung",
                List.of("(x^n)' = n * x^(n-1)", "(e^x)' = e^x")), today.minusDays(9));
        item(am, amAllg, "ASSIGNMENT", "Hausübung Ableitungen", "Buch S. 84, Nr. 3 bis 7. Foto oder PDF.", null, true, null,
                dueAt(today.plusDays(6)), "pdf,jpg,png", today.minusDays(3));

        var pos3 = course(school, year - 1, "Programmieren und Software Engineering", "POS", huber, null, studentIds,
                "Kurs aus der 3BHITM.");
        var oop = section(pos3, "Objektorientierung", 0, true);
        fileItem(pos3, oop, "Skript OOP", "Skript OOP.pdf", MiniPdf.page("Skript OOP", List.of("Klassen", "Vererbung")),
                today.minusDays(300));
        var pos2 = course(school, year - 2, "Programmieren und Software Engineering", "POS", huber, null, studentIds,
                "Kurs aus der 2BHITM.");
        var basics = section(pos2, "Grundlagen", 0, true);
        fileItem(pos2, basics, "Skript Grundlagen", "Skript Grundlagen.pdf", MiniPdf.page("Skript Grundlagen",
                List.of("Variablen", "Schleifen")), today.minusDays(650));
    }

    private static Instant dueAt(LocalDate day) {
        return day.atTime(23, 59).atZone(VIENNA).toInstant();
    }

    private at.schoolhub.course.Course course(String school, int year, String name, String subject, AppUser teacher,
                                              Classroom room, List<Long> students, String description) {
        var c = new at.schoolhub.course.Course();
        c.school = school;
        c.schoolYear = year;
        c.name = name;
        c.subjectCode = subject;
        c.description = description;
        c.ownerId = teacher.id;
        c.classroomId = room == null ? null : room.id;
        c.persist();
        at.schoolhub.course.CourseMember.create(c.id, teacher.id, at.schoolhub.course.CourseMember.Role.TEACHER);
        students.forEach(id -> at.schoolhub.course.CourseMember.create(c.id, id, at.schoolhub.course.CourseMember.Role.STUDENT));
        return c;
    }

    private at.schoolhub.course.CourseSection section(at.schoolhub.course.Course c, String title, int pos, boolean visible) {
        var s = new at.schoolhub.course.CourseSection();
        s.courseId = c.id;
        s.title = title;
        s.position = pos;
        s.visible = visible;
        s.persist();
        return s;
    }

    private at.schoolhub.course.CourseItem item(at.schoolhub.course.Course c, at.schoolhub.course.CourseSection s, String kind,
                                                String title, String description, String url, boolean visible, Instant visibleFrom,
                                                Instant due, String types, LocalDate created) {
        var i = new at.schoolhub.course.CourseItem();
        i.courseId = c.id;
        i.sectionId = s.id;
        i.kind = at.schoolhub.course.CourseItem.Kind.valueOf(kind);
        i.title = title;
        i.description = description;
        i.url = url;
        i.visible = visible;
        i.visibleFrom = visibleFrom;
        i.dueAt = due;
        i.allowedTypes = types;
        i.position = (int) at.schoolhub.course.CourseItem.count("sectionId", s.id);
        i.createdAt = created.atTime(9, 0).atZone(VIENNA).toInstant();
        i.persist();
        return i;
    }

    private void fileItem(at.schoolhub.course.Course c, at.schoolhub.course.CourseSection s, String title, String name,
                          byte[] content, LocalDate created) {
        var i = item(c, s, "FILE", title, null, null, true, null, null, null, created);
        i.fileName = name;
        i.fileType = ContentTypes.forName(name);
        i.fileSize = (long) content.length;
        i.fileKey = storage.store(content);
    }

    private void submission(at.schoolhub.course.CourseItem i, AppUser student, String name, LocalDate day, boolean late) {
        var sub = new at.schoolhub.course.CourseSubmission();
        sub.itemId = i.id;
        sub.studentId = student.id;
        sub.submittedAt = day.atTime(20, 15).atZone(VIENNA).toInstant();
        sub.status = late ? at.schoolhub.course.CourseSubmission.Status.LATE : at.schoolhub.course.CourseSubmission.Status.SUBMITTED;
        sub.persist();
        byte[] zip = ("PK demo " + name).getBytes(StandardCharsets.UTF_8);
        var f = new at.schoolhub.course.CourseSubmissionFile();
        f.submissionId = sub.id;
        f.originalName = name;
        f.contentType = ContentTypes.forName(name);
        f.sizeBytes = zip.length;
        f.storageKey = storage.store(zip);
        f.persist();
    }

    private Gradebook book(Classroom c, AppUser teacher, String subject, String title, boolean showAverage) {
        Gradebook g = new Gradebook();
        g.classroomId = c.id;
        g.ownerId = teacher.id;
        g.subjectCode = subject;
        g.title = title;
        g.showAverage = showAverage;
        g.persist();
        int pos = 0;
        for (var d : List.of(Map.entry("Schularbeiten", 50), Map.entry("Tests und Abgaben", 30), Map.entry("Mitarbeit", 20))) {
            GradeCategory cat = new GradeCategory();
            cat.gradebookId = g.id;
            cat.name = d.getKey();
            cat.weight = d.getValue();
            cat.position = pos++;
            cat.persist();
        }
        return g;
    }

    private Map<String, GradeCategory> categories(Gradebook g) {
        List<GradeCategory> list = GradeCategory.list("gradebookId", g.id);
        return list.stream().collect(java.util.stream.Collectors.toMap(c -> c.name, c -> c));
    }

    private GradeColumn column(Gradebook g, GradeCategory cat, String name, String kind, String scale, int max, LocalDate date, boolean visible) {
        GradeColumn c = new GradeColumn();
        c.gradebookId = g.id;
        c.categoryId = cat.id;
        c.name = name;
        c.kind = kind;
        c.scale = scale;
        c.maxPoints = max > 0 ? java.math.BigDecimal.valueOf(max) : null;
        c.date = date;
        c.visibleToStudents = visible;
        c.position = (int) GradeColumn.count("gradebookId", g.id);
        c.persist();
        return c;
    }

    private void entry(GradeColumn col, AppUser s, Double grade, Double points) {
        GradeEntry e = new GradeEntry();
        e.id = new GradeEntry.Key(col.id, s.id);
        e.grade = grade == null ? null : java.math.BigDecimal.valueOf(grade);
        e.points = points == null ? null : java.math.BigDecimal.valueOf(points);
        e.persist();
    }

    // ── Beispiel-Chats ────────────────────────────────────────

    private void seedChats(String school) {
        if (ChatMessage.count() > 0) return;
        AppUser mia = byName(school, MockSchool.usernameFor("Mia Gruber"));
        AppUser jonas = byName(school, MockSchool.usernameFor("Jonas Mayer"));
        AppUser emma = byName(school, MockSchool.usernameFor("Emma Wimmer"));
        AppUser paul = byName(school, MockSchool.usernameFor("Paul Lechner"));
        AppUser huber = byName(school, MockSchool.teacherUsername("HUB"));
        AppUser wagner = byName(school, MockSchool.teacherUsername("WAG"));
        Classroom c4b = Classroom.find(school, "4BHITM").orElseThrow();

        Chat group = Chat.forClassroom(c4b.id).orElseGet(() -> {
            Chat c = new Chat();
            c.type = Chat.Type.GROUP;
            c.classroomId = c4b.id;
            c.persist();
            return c;
        });
        msg(group, jonas, "Hat jemand die Angabe für die POS-Übung 7? Finde sie nicht.", ago(2, 18, 20));
        msg(group, emma, "Liegt im Klassenraum unter Dateien, Ordner POS 🙂", ago(2, 18, 24));
        msg(group, paul, "Danke! Weiß jemand, ob morgen der AM-Test ist?", ago(2, 19, 2));
        ChatMessage miaLast = msg(group, mia, "Nein, die Schularbeit ist erst nächste Woche. Stoff steht in der Ankündigung von Frau Wagner.", ago(2, 19, 5));
        read(group, mia, miaLast);
        msg(group, jonas, "Klassenfoto ist am Montag in der 3. Stunde, bitte alle pünktlich 📸", Instant.now().minus(Duration.ofMinutes(70)));

        Chat dm = direct(huber, mia);
        msg(dm, huber, "Hallo Mia, kannst du mir bis Freitag noch den Projektauftrag eurer Gruppe schicken?", ago(1, 14, 10));
        ChatMessage reply = msg(dm, mia, "Ja, mache ich. Wir schicken ihn morgen.", ago(1, 15, 42));
        read(dm, huber, reply);
        read(dm, mia, reply);
        msg(dm, huber, "Danke! Bitte als PDF.", Instant.now().minus(Duration.ofHours(3)));

        Chat dm2 = direct(jonas, mia);
        msg(dm2, jonas, "Kommst du morgen zur Lerngruppe in der Bibliothek?", Instant.now().minus(Duration.ofMinutes(25)));

        Chat dm3 = direct(wagner, huber);
        msg(dm3, wagner, "Thomas, tauschen wir am Donnerstag die 3. Stunde? Ich hätte gern die Doppelstunde für die Schularbeit.", ago(1, 9, 30));
    }

    private Chat direct(AppUser a, AppUser b) {
        return Chat.direct(a.id, b.id).orElseGet(() -> {
            Chat c = new Chat();
            c.type = Chat.Type.DIRECT;
            c.directKey = Chat.directKey(a.id, b.id);
            c.persist();
            ChatParticipant.of(c.id, a.id).persist();
            ChatParticipant.of(c.id, b.id).persist();
            return c;
        });
    }

    private ChatMessage msg(Chat c, AppUser from, String body, Instant at) {
        ChatMessage m = new ChatMessage();
        m.chatId = c.id;
        m.sender = from;
        m.body = body;
        m.createdAt = at;
        m.persist();
        c.lastMessageAt = at;
        read(c, from, m);
        return m;
    }

    private void read(Chat c, AppUser who, ChatMessage upTo) {
        ChatRead r = ChatRead.findById(new ChatParticipant.Key(c.id, who.id));
        if (r == null) {
            r = new ChatRead();
            r.id = new ChatParticipant.Key(c.id, who.id);
        }
        r.lastReadId = Math.max(r.lastReadId, upTo.id);
        r.persist();
    }

    /** Vor {@code days} Tagen um hh:mm (Schulzeit Wien). */
    private static Instant ago(int days, int hour, int minute) {
        return java.time.LocalDate.now(java.time.ZoneId.of("Europe/Vienna")).minusDays(days)
                .atTime(hour, minute).atZone(java.time.ZoneId.of("Europe/Vienna")).toInstant();
    }

    private AppUser byName(String school, String username) {
        return AppUser.find(AuthSource.UNTIS, school, username).orElseThrow();
    }

    private static Instant days(int ago) {
        return Instant.now().minus(Duration.ofDays(ago));
    }

    private FileFolder folder(Classroom c, String name, AppUser by) {
        FileFolder f = new FileFolder();
        f.classroomId = c.id;
        f.name = name;
        f.createdBy = by.id;
        f.persist();
        return f;
    }

    private void file(Classroom c, FileFolder folder, Announcement a, AppUser by, String name, byte[] content, Instant when) {
        StoredFile f = new StoredFile();
        f.classroomId = c.id;
        f.folderId = folder != null ? folder.id : null;
        f.announcementId = a != null ? a.id : null;
        f.uploader = by;
        f.originalName = name;
        f.contentType = ContentTypes.forName(name);
        f.sizeBytes = content.length;
        f.storageKey = storage.store(content);
        f.createdAt = when;
        f.persist();
    }

    private Announcement announcement(Classroom c, AppUser by, String body, boolean pinned, Instant at) {
        Announcement a = new Announcement();
        a.classroomId = c.id;
        a.author = by;
        a.body = body.strip();
        a.pinned = pinned;
        a.createdAt = at;
        a.persist();
        return a;
    }

    private void comment(Announcement a, AppUser by, String body, Instant at) {
        AnnouncementComment c = new AnnouncementComment();
        c.announcementId = a.id;
        c.author = by;
        c.body = body;
        c.createdAt = at;
        c.persist();
    }
}
