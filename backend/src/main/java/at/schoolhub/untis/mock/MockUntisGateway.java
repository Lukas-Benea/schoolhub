package at.schoolhub.untis.mock;

import at.schoolhub.untis.UntisModels.RoomInterval;
import at.schoolhub.untis.UntisModels.RoomPlan;
import at.schoolhub.untis.UntisModels.RoomSchedule;
import at.schoolhub.untis.Totp;
import at.schoolhub.untis.UntisException;
import at.schoolhub.untis.UntisException.Kind;
import at.schoolhub.untis.UntisGateway;
import at.schoolhub.untis.UntisModels.Element;
import at.schoolhub.untis.UntisModels.LoginType;
import at.schoolhub.untis.UntisModels.MasterData;
import at.schoolhub.untis.UntisModels.Ref;
import at.schoolhub.untis.UntisModels.Subject;
import at.schoolhub.untis.UntisModels.TimeUnit;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.untis.UntisModels.UntisPeriod;
import at.schoolhub.untis.UntisModels.UntisSession;
import at.schoolhub.untis.UntisModels.UntisAbsence;
import at.schoolhub.untis.UntisModels;
import at.schoolhub.untis.mock.MockSchool.Person;
import at.schoolhub.untis.mock.MockSchool.Slot;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Liefert einen realistischen, aber erfundenen Stundenplan. Die Abweichungen (Vertretung, Entfall,
 * Raumänderung, Prüfung) sind deterministisch aus Datum und Klasse berechnet – jede Woche sieht
 * etwas anders aus, dieselbe Woche aber immer gleich.
 */
@ApplicationScoped
public class MockUntisGateway implements UntisGateway {

    @jakarta.inject.Inject
    at.schoolhub.common.TimeProvider time;

    /** Referenzmontag für die Wochennummerierung. */
    private static final LocalDate EPOCH_MONDAY = LocalDate.of(2024, 9, 2);

    enum Change { SUBSTITUTION, CANCELLED, ROOM_CHANGE, EXAM, NONE }

    private static final String[] CANCEL_REASONS = {
            "Lehrkraft auf Fortbildung", "Exkursion der Lehrkraft", "Lehrkraft erkrankt", "Konferenz"};
    private static final String[] SUBST_TEXTS = {
            "Vertretung – Arbeitsauftrag auf Moodle", "Supplierung", "Vertretung – Stoff wiederholen"};
    private static final String[] EXAM_TOPICS = {
            "Kapitel 3–5", "Wiederholung Semester", "Praktische Übung", "Theorieteil"};

    @Override
    public UntisSession authenticate(UntisLogin login) {
        Person p = MockSchool.person(login.username())
                .orElseThrow(() -> new UntisException(Kind.BAD_CREDENTIALS, -8504, "Benutzername, Passwort oder Secret ist falsch."));
        boolean ok = login.type() == LoginType.SECRET
                ? Totp.isValidSecret(login.secret()) && Totp.normalize(login.secret()).equals(p.otpSecret())
                : MockSchool.DEMO_PASSWORD.equals(login.secret());
        if (!ok) {
            throw new UntisException(Kind.BAD_CREDENTIALS, -8504, "Benutzername, Passwort oder Secret ist falsch.");
        }
        Integer klasseId = p.klasse() == null ? null : MockSchool.klasse(p.klasse()).map(Element::id).orElse(null);
        return new UntisSession("mock-" + p.username(), p.personId(), p.personType(), klasseId, p.displayName(), p.klasse());
    }

    @Override
    public List<UntisPeriod> timetable(UntisLogin login, LocalDate from, LocalDate to) {
        UntisSession session = authenticate(login);
        Person p = MockSchool.person(login.username()).orElseThrow();
        List<UntisPeriod> result = new ArrayList<>();
        if (session.personType() == 5) {
            result.addAll(classTimetable(p.klasse(), from, to));
        } else {
            String code = MockSchool.TEACHERS.stream().filter(t -> t.id() == p.personId())
                    .map(Element::name).findFirst().orElseThrow();
            for (Element k : MockSchool.KLASSEN) {
                for (UntisPeriod period : classTimetable(k.name(), from, to)) {
                    boolean teaches = period.teachers().stream()
                            .anyMatch(t -> t.name().equals(code) || code.equals(t.orgName()));
                    if (teaches) result.add(period);
                }
            }
        }
        result.sort(Comparator.comparing(UntisPeriod::date).thenComparing(UntisPeriod::start));
        return result;
    }

    @Override
    public MasterData masterData(UntisLogin login) {
        authenticate(login);
        return new MasterData(MockSchool.SUBJECTS, MockSchool.TEACHERS, MockSchool.ROOMS, MockSchool.KLASSEN, MockSchool.TIMEGRID);
    }

    /**
     * Abwesenheiten der Demo-Schülerinnen, relativ zu heute: eine laufende Entschuldigungsfrist nach
     * zwei Krankheitstagen, ein Arzttermin (zwei Stunden) und ältere, bereits entschuldigte Fälle.
     */
    @Override
    public List<UntisAbsence> absences(UntisLogin login, LocalDate from, LocalDate to) {
        UntisSession s = authenticate(login);
        if (s.personType() != UntisModels.PERSON_STUDENT) return List.of();
        LocalDate today = time != null ? time.today() : LocalDate.now(java.time.ZoneId.of("Europe/Vienna"));
        List<UntisAbsence> all = new ArrayList<>();
        if ("schueler".equals(login.username())) {
            all.add(absence(schoolDaysAgo(today, 3), schoolDaysAgo(today, 2), "08:00", "16:55", "Krankheit", "Grippe", false, "offen"));
            all.add(absence(schoolDaysAgo(today, 5), schoolDaysAgo(today, 5), "08:00", "09:40", "Arzttermin", null, false, "offen"));
            all.add(absence(schoolDaysAgo(today, 18), schoolDaysAgo(today, 17), "08:00", "15:55", "Krankheit", null, true, "entschuldigt"));
            all.add(absence(schoolDaysAgo(today, 31), schoolDaysAgo(today, 31), "08:00", "08:50", "Verspätung", "Bus ausgefallen", true, "entschuldigt"));
            all.add(absence(schoolDaysAgo(today, 44), schoolDaysAgo(today, 42), "08:00", "15:55", "Krankheit", null, true, "entschuldigt"));
        } else if ("schueler2".equals(login.username())) {
            all.add(absence(schoolDaysAgo(today, 9), schoolDaysAgo(today, 9), "08:00", "15:55", "Krankheit", null, true, "entschuldigt"));
        }
        return all.stream().filter(a -> !a.endDate().isBefore(from) && !a.startDate().isAfter(to)).toList();
    }

    static LocalDate schoolDaysAgo(LocalDate today, int n) {
        LocalDate d = today;
        int left = n;
        while (left > 0) {
            d = d.minusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) left--;
        }
        return d;
    }

    private static UntisAbsence absence(LocalDate from, LocalDate to, String start, String end, String reason, String text,
                                        boolean excused, String status) {
        long id = from.toEpochDay() * 10 + to.getDayOfMonth() % 10;
        return new UntisAbsence(id, from, to, java.time.LocalTime.parse(start), java.time.LocalTime.parse(end),
                reason, text, excused, status);
    }

    /** Plan einer Klasse, Lehrkraft oder eines Raums – zusammengesetzt aus den Plänen aller Demo-Klassen. */
    @Override
    public List<UntisPeriod> elementTimetable(UntisLogin login, int elementType, String name, LocalDate from, LocalDate to) {
        authenticate(login);
        String n = name == null ? "" : name.strip();
        List<UntisPeriod> result = new ArrayList<>();
        switch (elementType) {
            case ELEMENT_KLASSE -> {
                Element k = MockSchool.KLASSEN.stream().filter(e -> e.name().equalsIgnoreCase(n)).findFirst()
                        .orElseThrow(() -> unknown(n));
                result.addAll(classTimetable(k.name(), from, to));
            }
            case ELEMENT_TEACHER -> {
                Element t = MockSchool.TEACHERS.stream().filter(e -> e.name().equalsIgnoreCase(n)).findFirst()
                        .orElseThrow(() -> unknown(n));
                for (Element k : MockSchool.KLASSEN) {
                    for (UntisPeriod p : classTimetable(k.name(), from, to)) {
                        if (p.teachers().stream().anyMatch(r -> r.name().equals(t.name()) || t.name().equals(r.orgName()))) result.add(p);
                    }
                }
            }
            case ELEMENT_ROOM -> {
                Element r = MockSchool.ROOMS.stream().filter(e -> e.name().equalsIgnoreCase(n)).findFirst()
                        .orElseThrow(() -> unknown(n));
                for (Element k : MockSchool.KLASSEN) {
                    for (UntisPeriod p : classTimetable(k.name(), from, to)) {
                        if (p.rooms().stream().anyMatch(x -> x.name().equals(r.name()))) result.add(p);
                    }
                }
            }
            default -> throw new IllegalArgumentException("Unbekannter Elementtyp " + elementType);
        }
        result.sort(Comparator.comparing(UntisPeriod::date).thenComparing(UntisPeriod::start));
        return result;
    }

    private static UntisException unknown(String name) {
        return new UntisException(Kind.PROTOCOL, null, "„" + name + "“ gibt es in Untis nicht.");
    }

    /** Belegung aus den Stundenplänen aller Demo-Klassen (Raumänderungen und Entfall berücksichtigt). */
    @Override
    public RoomSchedule roomUsage(UntisLogin login, LocalDate date) {
        authenticate(login);
        var usage = new java.util.HashMap<String, List<RoomInterval>>();
        MockSchool.ROOMS.forEach(r -> usage.put(r.name(), new ArrayList<>()));
        for (Element k : MockSchool.KLASSEN) {
            for (UntisPeriod p : classTimetable(k.name(), date, date)) {
                if ("cancelled".equals(p.code())) continue;
                p.rooms().forEach(r -> usage.computeIfAbsent(r.name(), x -> new ArrayList<>())
                        .add(new RoomInterval(p.start(), p.end())));
            }
        }
        var plans = MockSchool.ROOMS.stream().map(r -> new RoomPlan(r.name(), r.longName(), true, usage.get(r.name()))).toList();
        return new RoomSchedule(date.getDayOfWeek().getValue() <= 5 ? MockSchool.TIMEGRID : List.of(), plans);
    }

    @Override
    public String sourceName() {
        return "mock";
    }

    // ── Generierung ───────────────────────────────────────────

    public List<UntisPeriod> classTimetable(String klasse, LocalDate from, LocalDate to) {
        List<Slot> plan = MockSchool.WEEK_PLANS.getOrDefault(klasse, List.of());
        Element kl = MockSchool.klasse(klasse).orElseThrow();
        List<UntisPeriod> periods = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            DayOfWeek dow = date.getDayOfWeek();
            if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) continue;
            List<Slot> daySlots = plan.stream().filter(s -> s.day() == dow)
                    .sorted(Comparator.comparingInt(Slot::unit)).toList();
            if (daySlots.isEmpty()) continue;

            long week = ChronoUnit.WEEKS.between(EPOCH_MONDAY, date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
            int dayIdx = dow.getValue() - 1;
            Change change = changeFor(klasse, week, dayIdx);
            Slot target = daySlots.get((int) Math.floorMod(week * 7 + dayIdx * 3 + kl.id(), daySlots.size()));
            int variant = (int) Math.floorMod(week + dayIdx + kl.id(), 4);

            for (Slot slot : daySlots) {
                boolean affected = switch (change) {
                    // Vertretung und Entfall betreffen die ganze Doppelstunde
                    case SUBSTITUTION, CANCELLED -> slot.subject().equals(target.subject()) && slot.teacher().equals(target.teacher());
                    case ROOM_CHANGE, EXAM -> slot == target;
                    case NONE -> false;
                };
                periods.add(period(date, slot, kl, affected ? change : Change.NONE, variant));
            }
        }
        return periods;
    }

    /** 4BHITM bekommt (fast) täglich eine Änderung – gut für Vorführungen. Andere Klassen seltener. */
    static Change changeFor(String klasse, long week, int dayIdx) {
        Change[] rotation = {Change.SUBSTITUTION, Change.ROOM_CHANGE, Change.CANCELLED, Change.EXAM, Change.SUBSTITUTION};
        if ("4BHITM".equals(klasse)) {
            return rotation[(int) Math.floorMod(week + dayIdx, rotation.length)];
        }
        int hash = Objects.hash(klasse, week, dayIdx);
        return Math.floorMod(hash, 5) == 0 ? rotation[Math.floorMod(hash / 5, rotation.length)] : Change.NONE;
    }

    private UntisPeriod period(LocalDate date, Slot slot, Element kl, Change change, int variant) {
        TimeUnit unit = MockSchool.TIMEGRID.get(slot.unit() - 1);
        Subject su = MockSchool.subject(slot.subject()).orElseThrow();
        Element te = MockSchool.teacher(slot.teacher()).orElseThrow();
        String roomCode = slot.room() != null ? slot.room() : MockSchool.HOME_ROOM.get(kl.name());
        Element ro = MockSchool.room(roomCode).orElseThrow();

        Ref teacherRef = Ref.of(te.id(), te.name(), te.longName());
        Ref roomRef = Ref.of(ro.id(), ro.name(), ro.longName());
        String code = null;
        String lessonType = "ls";
        String lessonText = null;
        String substText = null;
        String info = null;
        String activity = "Unterricht";

        switch (change) {
            case SUBSTITUTION -> {
                Element sub = substituteFor(te, variant);
                teacherRef = new Ref(sub.id(), sub.name(), sub.longName(), te.id(), te.name());
                code = "irregular";
                substText = SUBST_TEXTS[variant % SUBST_TEXTS.length];
            }
            case CANCELLED -> {
                code = "cancelled";
                info = CANCEL_REASONS[variant % CANCEL_REASONS.length];
            }
            case ROOM_CHANGE -> {
                Element other = MockSchool.room(variant % 2 == 0 ? "1.12" : "BIB").orElseThrow();
                roomRef = new Ref(other.id(), other.name(), other.longName(), ro.id(), ro.name());
                substText = "Raumänderung";
            }
            case EXAM -> {
                lessonType = "ex";
                activity = "Prüfung";
                boolean schularbeit = List.of("AM", "D", "E").contains(su.name());
                lessonText = (schularbeit ? "Schularbeit" : "Test") + ": " + EXAM_TOPICS[variant % EXAM_TOPICS.length];
            }
            case NONE -> {
            }
        }

        long id = date.toEpochDay() * 100_000L + kl.id() * 100L + slot.unit();
        return new UntisPeriod(id, date, unit.start(), unit.end(),
                List.of(Ref.of(kl.id(), kl.name(), kl.longName())),
                List.of(teacherRef),
                List.of(Ref.of(su.id(), su.name(), su.longName())),
                List.of(roomRef),
                code, lessonType, lessonText, substText, info, activity);
    }

    private static Element substituteFor(Element original, int variant) {
        List<Element> others = MockSchool.TEACHERS.stream().filter(t -> t.id() != original.id()).toList();
        return others.get((original.id() + variant * 5) % others.size());
    }
}
