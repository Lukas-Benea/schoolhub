package at.schoolhub.calendar;

import at.schoolhub.calendar.CalendarDtos.CalendarResponse;
import at.schoolhub.calendar.CalendarDtos.ClassOption;
import at.schoolhub.calendar.CalendarDtos.EventDto;
import at.schoolhub.calendar.CalendarDtos.EventInput;
import at.schoolhub.calendar.CalendarDtos.Option;
import at.schoolhub.calendar.CalendarDtos.Options;
import at.schoolhub.calendar.CalendarDtos.UpcomingDto;
import at.schoolhub.classroom.ClassRole;
import at.schoolhub.classroom.Classroom;
import at.schoolhub.classroom.ClassroomAccess;
import at.schoolhub.classroom.ClassroomMember;
import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.moodle.MoodleDtos;
import at.schoolhub.moodle.MoodleService;
import at.schoolhub.timetable.LessonStatus;
import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableDtos.MetaSubject;
import at.schoolhub.timetable.TimetableService;
import at.schoolhub.untis.UntisCredentialService;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import at.schoolhub.user.UserSettings;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Prüfungskalender und private Termine.
 * <ul>
 *   <li>Klassentermine (Schularbeit, Test, Abgabe …) sehen alle Mitglieder des Klassenraums.
 *       Eintragen dürfen Lehrkräfte und Klassensprecher:innen; ändern die Person, die eingetragen hat,
 *       und Lehrkräfte der Klasse.</li>
 *   <li>Private Termine sieht nur die Person selbst.</li>
 *   <li>Prüfungen aus dem Untis-Stundenplan erscheinen zusätzlich (nur lesbar), außer es gibt schon
 *       einen Klassentermin für dasselbe Fach am selben Tag.</li>
 * </ul>
 */
@ApplicationScoped
public class CalendarService {

    private static final Logger LOG = Logger.getLogger(CalendarService.class);
    static final int MAX_RANGE_DAYS = 92;
    static final int MAX_TITLE = 120;
    static final int MAX_DESCRIPTION = 2000;

    @Inject
    ClassroomAccess access;
    @Inject
    TimetableService timetable;
    @Inject
    UntisCredentialService credentials;
    @Inject
    TimeProvider time;
    @Inject
    MoodleService moodle;

    // ── Lesen ─────────────────────────────────────────────────

    /** Muss außerhalb einer Transaktion aufgerufen werden (holt ggf. Untis-Daten). */
    public CalendarResponse events(AppUser me, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) throw ApiException.badRequest("RANGE", "'to' liegt vor 'from'.");
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw ApiException.badRequest("RANGE", "Höchstens " + MAX_RANGE_DAYS + " Tage auf einmal.");
        }
        List<EventDto> own = QuarkusTransaction.requiringNew().call(() -> stored(me, from, to));
        List<EventDto> untis = new ArrayList<>();
        boolean untisIncluded = false;
        if (me.role != Role.ADMIN && QuarkusTransaction.requiringNew().call(() -> credentials.exists(me.id))) {
            try {
                untis = untisExams(me, from, to);
                untisIncluded = true;
            } catch (RuntimeException e) {
                LOG.debugf("Untis-Prüfungen nicht verfügbar: %s", e.getMessage());
            }
        }
        // Doppelte vermeiden: gibt es schon einen Klassentermin für Fach + Tag, fällt der Untis-Eintrag weg
        Set<String> covered = own.stream().filter(e -> e.subjectCode() != null && "CLASS".equals(e.scope()))
                .map(e -> e.date() + "|" + e.subjectCode()).collect(Collectors.toSet());
        List<EventDto> all = new ArrayList<>(own);
        untis.stream().filter(e -> !covered.contains(e.date() + "|" + e.subjectCode())).forEach(all::add);
        all.addAll(moodleDeadlines(me, from, to));
        all.sort(ORDER);
        return new CalendarResponse(from, to, all, untisIncluded);
    }

    /** Kommende Termine mit "in X Tagen" und ob heute daran erinnert werden soll. */
    public List<UpcomingDto> upcoming(AppUser me, int days) {
        LocalDate today = time.today();
        return events(me, today, today.plusDays(days)).events().stream()
                .map(e -> {
                    long until = ChronoUnit.DAYS.between(today, e.date());
                    boolean remind = !e.done() && (until == 0 || e.reminders().contains((int) until));
                    return new UpcomingDto(e, until, remind);
                })
                .toList();
    }

    public Options options(AppUser me) {
        List<ClassOption> rooms = QuarkusTransaction.requiringNew().call(() -> {
            if (me.role == Role.ADMIN) {
                return Classroom.<Classroom>listAll().stream().map(c -> new ClassOption(c.id, c.name))
                        .sorted(Comparator.comparing(ClassOption::name)).toList();
            }
            return ClassroomMember.ofUser(me.id).stream()
                    .filter(m -> m.role == ClassRole.TEACHER || m.role == ClassRole.CLASS_REP)
                    .map(m -> Classroom.<Classroom>findById(m.id.classroomId))
                    .map(c -> new ClassOption(c.id, c.name))
                    .sorted(Comparator.comparing(ClassOption::name)).toList();
        });
        List<Option> subjects = List.of();
        if (QuarkusTransaction.requiringNew().call(() -> credentials.exists(me.id))) {
            try {
                subjects = timetable.meta(me.id).subjects().stream()
                        .map(s -> new Option(s.code(), s.name())).toList();
            } catch (RuntimeException e) {
                LOG.debugf("Fächer nicht verfügbar: %s", e.getMessage());
            }
        }
        List<Option> kinds = List.of(EventKind.values()).stream().map(k -> new Option(k.name(), k.label())).toList();
        List<Integer> defaults = QuarkusTransaction.requiringNew().call(() ->
                Reminders.parse(UserSettings.forUser(me.id).reminderDays));
        return new Options(rooms, subjects, kinds, defaults);
    }

    // ── Schreiben (in der Transaktion des Aufrufers) ──────────

    public CalendarEvent create(AppUser me, EventInput in) {
        CalendarEvent e = new CalendarEvent();
        e.owner = me;
        apply(e, in, me, true);
        e.persist();
        return e;
    }

    public CalendarEvent update(AppUser me, Long id, EventInput in) {
        CalendarEvent e = editable(me, id);
        apply(e, in, me, false);
        e.updatedAt = java.time.Instant.now();
        return e;
    }

    public void delete(AppUser me, Long id) {
        editable(me, id).delete();
    }

    /** Eigene Erinnerungen setzen; {@code null} = wieder die Standard-Erinnerungen verwenden. */
    public void setReminders(AppUser me, Long id, List<Integer> days) {
        CalendarEvent e = visible(me, id);
        EventReminder.Key key = new EventReminder.Key(e.id, me.id);
        if (days == null) {
            EventReminder.deleteById(key);
            return;
        }
        if (!Reminders.valid(days)) {
            throw ApiException.badRequest("REMINDERS", "Höchstens " + Reminders.MAX_ENTRIES + " Erinnerungen zwischen 0 und "
                    + Reminders.MAX_DAYS + " Tagen.");
        }
        EventReminder r = EventReminder.findById(key);
        if (r == null) {
            r = new EventReminder();
            r.id = key;
        }
        r.daysBefore = Reminders.format(days);
        r.persist();
    }

    public EventDto dto(CalendarEvent e, AppUser me) {
        Map<Long, String> rooms = e.classroomId == null ? Map.of() : Map.of(e.classroomId, Classroom.<Classroom>findById(e.classroomId).name);
        return toDto(e, me, rooms, reminderMap(me, List.of(e.id)), Reminders.parse(UserSettings.forUser(me.id).reminderDays),
                teacherRooms(me));
    }

    /** Klassentermine eines Tages-Zeitraums für die Markierung im Stundenplan. Muss in einer Transaktion laufen. */
    public List<CalendarEvent> classEventsFor(Long userId, LocalDate from, LocalDate to) {
        List<Long> rooms = ClassroomMember.ofUser(userId).stream().map(m -> m.id.classroomId).toList();
        if (rooms.isEmpty()) return List.of();
        return CalendarEvent.list("scope = ?1 and classroomId in ?2 and date between ?3 and ?4 and subjectCode is not null",
                CalendarEvent.Scope.CLASS, rooms, from, to);
    }

    // ── intern ────────────────────────────────────────────────

    private static final Comparator<EventDto> ORDER = Comparator.comparing(EventDto::date)
            .thenComparing(e -> e.startTime() == null ? LocalTime.MIN : e.startTime())
            .thenComparing(EventDto::title);

    private List<EventDto> stored(AppUser me, LocalDate from, LocalDate to) {
        List<Long> rooms = me.role == Role.ADMIN ? List.of()
                : ClassroomMember.ofUser(me.id).stream().map(m -> m.id.classroomId).toList();
        List<CalendarEvent> list = new ArrayList<>(CalendarEvent.<CalendarEvent>list(
                "scope = ?1 and owner.id = ?2 and date between ?3 and ?4", CalendarEvent.Scope.PRIVATE, me.id, from, to));
        if (!rooms.isEmpty()) {
            list.addAll(CalendarEvent.list("scope = ?1 and classroomId in ?2 and date between ?3 and ?4",
                    CalendarEvent.Scope.CLASS, rooms, from, to));
        }
        Map<Long, String> roomNames = Classroom.<Classroom>listAll().stream().collect(Collectors.toMap(c -> c.id, c -> c.name));
        Map<Long, List<Integer>> custom = reminderMap(me, list.stream().map(e -> e.id).toList());
        List<Integer> defaults = Reminders.parse(UserSettings.forUser(me.id).reminderDays);
        Set<Long> teaching = teacherRooms(me);
        return list.stream().map(e -> toDto(e, me, roomNames, custom, defaults, teaching)).toList();
    }

    private List<EventDto> untisExams(AppUser me, LocalDate from, LocalDate to) {
        List<Integer> defaults = QuarkusTransaction.requiringNew().call(() -> Reminders.parse(UserSettings.forUser(me.id).reminderDays));
        Map<String, String> subjectNames = timetable.meta(me.id).subjects().stream()
                .collect(Collectors.toMap(MetaSubject::code, MetaSubject::name, (a, b) -> a));
        List<EventDto> out = new ArrayList<>();
        for (LocalDate start = from; !start.isAfter(to); start = start.plusDays(42)) {
            LocalDate end = start.plusDays(41).isAfter(to) ? to : start.plusDays(41);
            for (Lesson l : timetable.timetable(me.id, start, end).lessons()) {
                if (l.status() != LessonStatus.EXAM) continue;
                String text = l.lessonText() != null ? l.lessonText() : "Prüfung";
                EventKind kind = text.toLowerCase(Locale.ROOT).startsWith("schularbeit") ? EventKind.SCHULARBEIT : EventKind.TEST;
                String title = text.contains(":") ? text.substring(0, text.indexOf(':')) + " " + l.subject().code() : text + " " + l.subject().code();
                out.add(new EventDto("untis-" + l.key(), null, "UNTIS", "CLASS", kind.name(), kind.label(), title,
                        l.subject().code(), subjectNames.getOrDefault(l.subject().code(), l.subject().name()),
                        text.contains(":") ? text.substring(text.indexOf(':') + 1).strip() : null,
                        l.date(), l.start(), l.end(), null, String.join(", ", l.klassen()), "Untis", false,
                        defaults, false, false));
            }
        }
        return out;
    }

    /** Abgabefristen aus Moodle (nur wenn verbunden; Fehler blenden sie still aus). */
    private List<EventDto> moodleDeadlines(AppUser me, LocalDate from, LocalDate to) {
        List<EventDto> out = new ArrayList<>();
        List<MoodleDtos.AssignmentDto> list = moodle.listQuietly(me);
        if (list.isEmpty()) return out;
        List<Integer> defaults = QuarkusTransaction.requiringNew().call(() -> Reminders.parse(UserSettings.forUser(me.id).reminderDays));
        for (MoodleDtos.AssignmentDto a : list) {
            if (a.dueDate() == null) continue;
            var due = a.dueDate().atZone(time.zone());
            LocalDate date = due.toLocalDate();
            if (date.isBefore(from) || date.isAfter(to)) continue;
            boolean done = a.state().equals("SUBMITTED") || a.state().equals("GRADED");
            out.add(new EventDto("moodle-" + a.id(), null, "MOODLE", "CLASS", EventKind.ABGABE.name(), "Moodle-Abgabe",
                    a.name(), a.courseShort(), a.courseName(), done ? "Bereits abgegeben." : null, date,
                    due.toLocalTime(), null, null, a.courseShort(), "Moodle", false, defaults, false, done));
        }
        return out;
    }

    private EventDto toDto(CalendarEvent e, AppUser me, Map<Long, String> roomNames, Map<Long, List<Integer>> custom,
                           List<Integer> defaults, Set<Long> teaching) {
        boolean canEdit = e.scope == CalendarEvent.Scope.PRIVATE
                ? e.owner.id.equals(me.id)
                : e.owner.id.equals(me.id) || me.role == Role.ADMIN || teaching.contains(e.classroomId);
        List<Integer> reminders = custom.getOrDefault(e.id, defaults);
        return new EventDto("e-" + e.id, e.id, "SCHOOLHUB", e.scope.name(), e.kind.name(), e.kind.label(), e.title,
                e.subjectCode, null, e.description, e.date, e.startTime, e.endTime, e.classroomId,
                e.classroomId == null ? null : roomNames.get(e.classroomId),
                e.owner.displayName, canEdit, reminders, custom.containsKey(e.id), false);
    }

    private Map<Long, List<Integer>> reminderMap(AppUser me, List<Long> eventIds) {
        if (eventIds.isEmpty()) return Map.of();
        List<EventReminder> list = EventReminder.list("id.userId = ?1 and id.eventId in ?2", me.id, eventIds);
        return list.stream().collect(Collectors.toMap(r -> r.id.eventId, r -> Reminders.parse(r.daysBefore)));
    }

    private Set<Long> teacherRooms(AppUser me) {
        return ClassroomMember.ofUser(me.id).stream().filter(m -> m.role == ClassRole.TEACHER)
                .map(m -> m.id.classroomId).collect(Collectors.toSet());
    }

    private CalendarEvent visible(AppUser me, Long id) {
        CalendarEvent e = CalendarEvent.findById(id);
        boolean ok = e != null && (e.scope == CalendarEvent.Scope.PRIVATE
                ? e.owner.id.equals(me.id)
                : me.role == Role.ADMIN || ClassroomMember.of(e.classroomId, me.id).isPresent());
        if (!ok) throw ApiException.notFound("Termin nicht gefunden.");
        return e;
    }

    private CalendarEvent editable(AppUser me, Long id) {
        CalendarEvent e = visible(me, id);
        boolean ok = e.scope == CalendarEvent.Scope.PRIVATE ? e.owner.id.equals(me.id)
                : e.owner.id.equals(me.id) || me.role == Role.ADMIN || teacherRooms(me).contains(e.classroomId);
        if (!ok) throw ClassroomAccess.forbidden("Diesen Termin können nur die Person, die ihn eingetragen hat, und Lehrkräfte der Klasse ändern.");
        return e;
    }

    private void apply(CalendarEvent e, EventInput in, AppUser me, boolean creating) {
        if (in == null) throw ApiException.badRequest("INPUT", "Angaben fehlen.");
        CalendarEvent.Scope scope;
        EventKind kind;
        try {
            scope = CalendarEvent.Scope.valueOf(in.scope() == null ? "" : in.scope());
            kind = EventKind.valueOf(in.kind() == null ? "" : in.kind());
        } catch (IllegalArgumentException ex) {
            throw ApiException.badRequest("INPUT", "Unbekannte Art oder Sichtbarkeit.");
        }
        String title = in.title() == null ? "" : in.title().strip();
        if (title.isEmpty()) throw ApiException.badRequest("TITLE", "Bitte einen Titel eingeben.");
        if (title.length() > MAX_TITLE) throw ApiException.badRequest("TITLE", "Der Titel ist zu lang (max. " + MAX_TITLE + " Zeichen).");
        if (in.date() == null) throw ApiException.badRequest("DATE", "Bitte ein Datum wählen.");
        if (in.endTime() != null && in.startTime() == null) throw ApiException.badRequest("TIME", "Bitte auch eine Startzeit angeben.");
        if (in.startTime() != null && in.endTime() != null && !in.endTime().isAfter(in.startTime())) {
            throw ApiException.badRequest("TIME", "Das Ende muss nach dem Beginn liegen.");
        }
        String description = in.description() == null ? null : in.description().strip();
        if (description != null && description.length() > MAX_DESCRIPTION) {
            throw ApiException.badRequest("DESCRIPTION", "Die Beschreibung ist zu lang (max. " + MAX_DESCRIPTION + " Zeichen).");
        }

        if (scope == CalendarEvent.Scope.CLASS) {
            if (in.classroomId() == null) throw ApiException.badRequest("CLASS", "Bitte eine Klasse wählen.");
            ClassroomAccess.Perms p = access.require(in.classroomId(), me);
            if (!p.canPost()) throw ClassroomAccess.forbidden("Klassentermine tragen Lehrkräfte und Klassensprecher:innen ein.");
        }
        if (!creating && e.scope != scope) {
            throw ApiException.badRequest("SCOPE", "Die Sichtbarkeit eines Termins lässt sich nicht nachträglich ändern.");
        }
        e.scope = scope;
        e.classroomId = scope == CalendarEvent.Scope.CLASS ? in.classroomId() : null;
        e.kind = kind;
        e.title = title;
        e.subjectCode = in.subjectCode() == null || in.subjectCode().isBlank() ? null : in.subjectCode().strip();
        e.description = description == null || description.isEmpty() ? null : description;
        e.date = in.date();
        e.startTime = in.startTime();
        e.endTime = in.endTime();
    }
}
