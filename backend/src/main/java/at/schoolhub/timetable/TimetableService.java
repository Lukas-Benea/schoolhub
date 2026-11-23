package at.schoolhub.timetable;

import at.schoolhub.calendar.CalendarEvent;
import at.schoolhub.calendar.CalendarService;
import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableDtos.MetaElement;
import at.schoolhub.timetable.TimetableDtos.MetaSubject;
import at.schoolhub.timetable.TimetableDtos.MetaUnit;
import at.schoolhub.timetable.TimetableDtos.RefreshResponse;
import at.schoolhub.timetable.TimetableDtos.TimetableMeta;
import at.schoolhub.timetable.TimetableDtos.TimetableResponse;
import at.schoolhub.untis.UntisCache;
import at.schoolhub.untis.UntisCache.Cached;
import at.schoolhub.untis.UntisCredentialService;
import at.schoolhub.untis.UntisGatewaySelector;
import at.schoolhub.untis.UntisModels.MasterData;
import at.schoolhub.untis.UntisModels.Subject;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.untis.UntisModels.UntisPeriod;
import com.fasterxml.jackson.core.type.TypeReference;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Holt Stundenpläne (über den Cache), wandelt sie um und ergänzt persönliche Farben und Notizen. */
@ApplicationScoped
public class TimetableService {

    static final int MAX_RANGE_DAYS = 42;
    private static final TypeReference<List<UntisPeriod>> PERIODS = new TypeReference<>() {
    };
    private static final TypeReference<MasterData> MASTER = new TypeReference<>() {
    };

    @Inject
    UntisGatewaySelector untis;
    @Inject
    UntisCache cache;
    @Inject
    UntisCredentialService credentials;
    @Inject
    TimeProvider time;
    /** Lazy, weil CalendarService seinerseits den TimetableService nutzt. */
    @Inject
    jakarta.enterprise.inject.Instance<CalendarService> calendar;

    public TimetableResponse timetable(Long userId, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw ApiException.badRequest("RANGE", "'to' liegt vor 'from'.");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw ApiException.badRequest("RANGE", "Höchstens " + MAX_RANGE_DAYS + " Tage auf einmal.");
        }
        UntisLogin login = credentials.load(userId);
        MasterData master = masterData(userId, login).value();

        List<UntisPeriod> periods = new ArrayList<>();
        Instant oldest = null;
        boolean stale = false;
        for (LocalDate monday = mondayOf(from); !monday.isAfter(to); monday = monday.plusWeeks(1)) {
            Cached<List<UntisPeriod>> week = week(userId, login, monday);
            periods.addAll(week.value());
            stale |= week.stale();
            oldest = oldest == null || week.fetchedAt().isBefore(oldest) ? week.fetchedAt() : oldest;
        }

        List<Lesson> lessons = periods.stream()
                .filter(p -> !p.date().isBefore(from) && !p.date().isAfter(to))
                .map(p -> TimetableMapper.toLesson(p, master.timegrid()))
                .sorted(Comparator.comparing(Lesson::date).thenComparing(Lesson::start).thenComparing(l -> l.subject().code()))
                .toList();
        lessons = personalize(userId, lessons, master);
        Instant fetched = oldest != null ? oldest : time.now();
        return new TimetableResponse(from, to, lessons, fetched, fetched.plus(cache.timetableTtl()), stale,
                untis.get().sourceName());
    }

    /**
     * Fremder Stundenplan: Klasse ("klasse"), Lehrkraft ("lehrer") oder Raum ("raum"). Ohne Notizen und Klassentermine –
     * die gehören zum eigenen Plan –, aber mit den eigenen Fachfarben. Je Woche und Element 15 Minuten im Cache.
     */
    public TimetableResponse element(Long userId, String type, String name, LocalDate from, LocalDate to) {
        int elementType = switch (type == null ? "" : type) {
            case "klasse" -> at.schoolhub.untis.UntisGateway.ELEMENT_KLASSE;
            case "lehrer" -> at.schoolhub.untis.UntisGateway.ELEMENT_TEACHER;
            case "raum" -> at.schoolhub.untis.UntisGateway.ELEMENT_ROOM;
            default -> throw ApiException.badRequest("TYPE", "Typ muss klasse, lehrer oder raum sein.");
        };
        String code = name == null ? "" : name.strip();
        if (!code.matches("^[\\p{L}\\p{N} ._/-]{1,40}$")) throw ApiException.badRequest("NAME", "Ungültiges Kürzel.");
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw ApiException.badRequest("RANGE", "Zeitraum ungültig (höchstens " + MAX_RANGE_DAYS + " Tage).");
        }
        UntisLogin login = credentials.load(userId);
        MasterData master = masterData(userId, login).value();
        List<UntisPeriod> periods = new ArrayList<>();
        Instant oldest = null;
        boolean stale = false;
        try {
            for (LocalDate monday = mondayOf(from); !monday.isAfter(to); monday = monday.plusWeeks(1)) {
                LocalDate m = monday;
                String key = "el:" + type + ":" + code.toUpperCase(java.util.Locale.ROOT) + ":" + monday;
                Cached<List<UntisPeriod>> week = cache.get(userId, key, cache.timetableTtl(), PERIODS,
                        () -> untis.get().elementTimetable(login, elementType, code, m, m.plusDays(6)));
                periods.addAll(week.value());
                stale |= week.stale();
                oldest = oldest == null || week.fetchedAt().isBefore(oldest) ? week.fetchedAt() : oldest;
            }
        } catch (at.schoolhub.untis.UntisException e) {
            if (e.kind() == at.schoolhub.untis.UntisException.Kind.NO_RIGHT) {
                throw new ApiException(jakarta.ws.rs.core.Response.Status.FORBIDDEN, "NO_RIGHT",
                        "Dein Untis-Konto darf diesen Stundenplan nicht sehen.");
            }
            if (e.kind() == at.schoolhub.untis.UntisException.Kind.PROTOCOL) throw ApiException.notFound(e.getMessage());
            throw e;
        }
        Map<String, String> custom = QuarkusTransaction.requiringNew().call(() -> SubjectStyle.colorsOf(userId));
        List<Lesson> lessons = periods.stream()
                .filter(p -> !p.date().isBefore(from) && !p.date().isAfter(to))
                .map(p -> TimetableMapper.toLesson(p, master.timegrid()))
                .map(l -> l.withPersonal(colorFor(l.subject().code(), custom, master), null))
                .sorted(Comparator.comparing(Lesson::date).thenComparing(Lesson::start).thenComparing(l -> l.subject().code()))
                .toList();
        Instant fetched = oldest != null ? oldest : time.now();
        return new TimetableResponse(from, to, lessons, fetched, fetched.plus(cache.timetableTtl()), stale,
                untis.get().sourceName());
    }

    /** "Aktualisieren"-Knopf: lädt neu, aber nie öfter als alle 15 Minuten. */
    public RefreshResponse refresh(Long userId, LocalDate anyDayOfWeek) {
        LocalDate monday = mondayOf(anyDayOfWeek);
        Optional<Instant> last = cache.fetchedAt(userId, weekKey(monday));
        Instant now = time.now();
        if (last.isPresent() && last.get().plus(cache.timetableTtl()).isAfter(now)) {
            Instant next = last.get().plus(cache.timetableTtl());
            long minutes = Math.max(1, ChronoUnit.MINUTES.between(now, next) + 1);
            return new RefreshResponse(false, last.get(), next,
                    "Die Daten sind aktuell. Neu laden ist in " + minutes + " Min. wieder möglich.");
        }
        Cached<List<UntisPeriod>> week = week(userId, credentials.load(userId), monday);
        return new RefreshResponse(!week.fromCache(), week.fetchedAt(), week.fetchedAt().plus(cache.timetableTtl()),
                week.stale() ? "Untis ist gerade nicht erreichbar – zeige letzten Stand." : "Stundenplan aktualisiert.");
    }

    public TimetableMeta meta(Long userId) {
        UntisLogin login = credentials.load(userId);
        MasterData master = masterData(userId, login).value();
        Map<String, String> custom = QuarkusTransaction.requiringNew().call(() -> SubjectStyle.colorsOf(userId));

        // Für Schülerkonten fehlen oft Lehrer/Räume → aus den Stunden der aktuellen Woche ergänzen
        List<MetaElement> teachers = master.teachers().stream().map(t -> new MetaElement(t.name(), t.longName())).toList();
        List<MetaElement> rooms = master.rooms().stream().map(r -> new MetaElement(r.name(), r.longName())).toList();
        if (teachers.isEmpty() || rooms.isEmpty()) {
            List<UntisPeriod> current = week(userId, login, mondayOf(time.today())).value();
            if (teachers.isEmpty()) teachers = distinct(current.stream().flatMap(p -> p.teachers().stream())
                    .map(r -> new MetaElement(r.name(), r.longName())).toList());
            if (rooms.isEmpty()) rooms = distinct(current.stream().flatMap(p -> p.rooms().stream())
                    .map(r -> new MetaElement(r.name(), r.longName())).toList());
        }

        List<MetaSubject> subjects = master.subjects().stream()
                .map(s -> new MetaSubject(s.name(), s.longName(), colorFor(s.name(), custom, master),
                        custom.containsKey(s.name())))
                .sorted(Comparator.comparing(MetaSubject::code))
                .toList();
        return new TimetableMeta(subjects, teachers, rooms,
                master.klassen().stream().map(k -> new MetaElement(k.name(), k.longName())).toList(),
                master.timegrid().stream().map(u -> new MetaUnit(u.name(), u.start(), u.end())).toList(),
                untis.get().sourceName());
    }

    // ── intern ────────────────────────────────────────────────

    Cached<List<UntisPeriod>> week(Long userId, UntisLogin login, LocalDate monday) {
        // Abgeschlossene Wochen ändern sich kaum – sie werden einen Tag lang zwischengespeichert
        java.time.Duration ttl = monday.plusDays(6).isBefore(time.today()) ? java.time.Duration.ofHours(24) : cache.timetableTtl();
        return cache.get(userId, weekKey(monday), ttl, PERIODS,
                () -> untis.get().timetable(login, monday, monday.plusDays(6)));
    }

    Cached<MasterData> masterData(Long userId, UntisLogin login) {
        return cache.get(userId, "master", cache.masterDataTtl(), MASTER, () -> untis.get().masterData(login));
    }

    private List<Lesson> personalize(Long userId, List<Lesson> lessons, MasterData master) {
        record Personal(Map<String, String> colors, Map<String, String> notes, List<CalendarEvent> events) {
        }
        LocalDate first = lessons.stream().map(Lesson::date).min(LocalDate::compareTo).orElse(null);
        LocalDate last = lessons.stream().map(Lesson::date).max(LocalDate::compareTo).orElse(null);
        Personal personal = QuarkusTransaction.requiringNew().call(() -> new Personal(
                SubjectStyle.colorsOf(userId),
                LessonNote.notesFor(userId, lessons.stream().map(Lesson::key).collect(Collectors.toSet())),
                first == null ? List.of() : calendar.get().classEventsFor(userId, first, last)));
        return lessons.stream()
                .map(l -> {
                    Lesson p = l.withPersonal(colorFor(l.subject().code(), personal.colors(), master), personal.notes().get(l.key()));
                    return personal.events().stream().filter(e -> matches(e, p)).findFirst()
                            .map(e -> p.withEvent(e.title, e.kind.name())).orElse(p);
                })
                .toList();
    }

    /** Klassentermin passt zur Stunde: gleicher Tag, gleiches Fach, Uhrzeit (falls angegeben) überschneidet sich. */
    static boolean matches(CalendarEvent e, Lesson l) {
        if (!e.date.equals(l.date()) || !l.subject().code().equals(e.subjectCode)) return false;
        if (l.klassen().isEmpty() || e.startTime == null) return true;
        java.time.LocalTime end = e.endTime != null ? e.endTime : e.startTime.plusMinutes(1);
        return e.startTime.isBefore(l.end()) && end.isAfter(l.start());
    }

    static String colorFor(String code, Map<String, String> custom, MasterData master) {
        if (custom.containsKey(code)) return custom.get(code);
        return master.subjects().stream().filter(s -> s.name().equals(code)).map(Subject::backColor)
                .filter(SubjectColors::isValid).findFirst()
                .orElseGet(() -> SubjectColors.fallback(code));
    }

    static String weekKey(LocalDate monday) {
        return "timetable:" + monday;
    }

    static LocalDate mondayOf(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static List<MetaElement> distinct(List<MetaElement> list) {
        return new ArrayList<>(list.stream()
                .collect(Collectors.toMap(MetaElement::code, Function.identity(), (a, b) -> a, LinkedHashMap::new))
                .values());
    }
}
