package at.schoolhub.push;

import at.schoolhub.absence.AbsenceDtos.AbsenceDto;
import at.schoolhub.absence.AbsenceService;
import at.schoolhub.calendar.CalendarDtos.UpcomingDto;
import at.schoolhub.calendar.CalendarService;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.push.PushService.Notification;
import at.schoolhub.timetable.LessonStatus;
import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableService;
import at.schoolhub.untis.UntisCredentialService;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import at.schoolhub.user.UserSettings;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.jboss.logging.Logger;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Tägliche Erinnerungen per Push. Läuft zu jeder vollen Stunde und bedient alle, deren gewählte
 * Uhrzeit (Standard 17 Uhr) gerade dran ist:
 * <ul>
 *   <li>Prüfungen und Termine laut eigenen Erinnerungstagen (z. B. 7, 3, 1 Tag vorher)</li>
 *   <li>Moodle-Abgaben, die noch nicht abgegeben sind</li>
 *   <li>Entschuldigungen: am ersten Schultag zurück, 3 und 1 Tag vor der Frist, am letzten Tag, einen Tag danach</li>
 *   <li>Änderungen im Stundenplan für den nächsten Schultag</li>
 * </ul>
 * Jede Nachricht wird über {@code push_log} höchstens einmal verschickt.
 */
@ApplicationScoped
public class ReminderJob {

    private static final Logger LOG = Logger.getLogger(ReminderJob.class);
    static final int MAX_PER_RUN = 5;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN);

    @Inject
    PushService push;
    @Inject
    VapidKeys keys;
    @Inject
    CalendarService calendar;
    @Inject
    AbsenceService absences;
    @Inject
    TimetableService timetable;
    @Inject
    UntisCredentialService credentials;
    @Inject
    TimeProvider time;
    @Inject
    EntityManager em;

    @Scheduled(cron = "0 0 * * * ?", identity = "push-reminders", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void hourly() {
        if (!keys.enabled()) return;
        int sent = run(time.localNow());
        if (sent > 0) LOG.infof("%d Erinnerungen verschickt.", sent);
    }

    /** Für alle mit Push-Abo, deren Uhrzeit der Stunde von {@code now} entspricht. Liefert die Anzahl gesendeter Nachrichten. */
    public int run(LocalDateTime now) {
        List<Long> userIds = QuarkusTransaction.requiringNew().call(() -> em.createQuery("""
                        select distinct s.userId from PushSubscription s
                        where coalesce((select us.pushHour from UserSettings us where us.userId = s.userId), 17) = :h
                        """, Long.class).setParameter("h", now.getHour()).getResultList());
        int total = 0;
        for (Long id : userIds) {
            try {
                total += runFor(id, now.toLocalDate());
            } catch (RuntimeException e) {
                LOG.warnf("Erinnerungen für Benutzer %d fehlgeschlagen: %s", id, e.getMessage());
            }
        }
        QuarkusTransaction.requiringNew().run(() -> em.createQuery("delete from PushLog l where l.sentAt < :t")
                .setParameter("t", Instant.now().minus(60, ChronoUnit.DAYS)).executeUpdate());
        return total;
    }

    public int runFor(Long userId, LocalDate today) {
        record Ctx(AppUser user, UserSettings settings) {
        }
        Ctx ctx = QuarkusTransaction.requiringNew().call(() -> new Ctx(AppUser.findById(userId), UserSettings.forUser(userId)));
        if (ctx.user() == null) return 0;
        List<Item> items = collect(ctx.user(), ctx.settings(), today);
        int sent = 0;
        for (Item item : items) {
            if (sent >= MAX_PER_RUN) break;
            if (!markSent(userId, item.key())) continue; // schon verschickt
            push.send(userId, item.notification());
            sent++;
        }
        return sent;
    }

    record Item(String key, Notification notification) {
    }

    List<Item> collect(AppUser user, UserSettings prefs, LocalDate today) {
        List<Item> items = new ArrayList<>();
        // 1. Entschuldigungen – am dringendsten
        if (prefs.pushExcuses && user.role == Role.SCHUELER) {
            for (AbsenceDto a : absences.reminders(user)) {
                long d = a.daysLeft();
                boolean due = a.returnDate().equals(today) || d == 3 || d == 1 || d == 0 || d == -1;
                if (!due) continue;
                String title = d > 1 ? "Noch " + d + " Tage: Entschuldigung abgeben"
                        : d == 1 ? "Morgen letzter Tag: Entschuldigung abgeben"
                        : d == 0 ? "Heute: Entschuldigung abgeben"
                        : "Frist für die Entschuldigung ist abgelaufen";
                String when = a.startDate().equals(a.endDate()) ? a.startDate().format(DAY)
                        : a.startDate().format(DateTimeFormatter.ofPattern("d.M.")) + " bis " + a.endDate().format(DAY);
                items.add(new Item("excuse:" + a.id() + ":" + d,
                        Notification.reminder(title, "Für " + when + (a.reason() != null ? " (" + a.reason() + ")" : "") + ".",
                                "/abwesenheiten", "excuse-" + a.id())));
            }
        }
        // 2. Termine, Prüfungen, Moodle
        if (prefs.pushExams || prefs.pushMoodle) {
            for (UpcomingDto u : calendar.upcoming(user, 14)) {
                if (!u.remindToday() || u.event().done()) continue;
                boolean moodle = "MOODLE".equals(u.event().source());
                if (moodle ? !prefs.pushMoodle : !prefs.pushExams) continue;
                String when = u.daysUntil() == 0 ? "heute" : u.daysUntil() == 1 ? "morgen" : "in " + u.daysUntil() + " Tagen";
                String title = moodle ? "Moodle-Abgabe " + when + ": " + u.event().title()
                        : u.event().kindLabel() + " " + when + ": " + u.event().title();
                String body = u.event().date().format(DAY)
                        + (u.event().startTime() != null ? ", " + u.event().startTime().toString().substring(0, 5) + " Uhr" : "")
                        + (u.event().subjectName() != null ? " · " + u.event().subjectName() : "");
                String url = moodle ? "/abgaben?aufgabe=" + u.event().key().replace("moodle-", "") : "/kalender?datum=" + u.event().date();
                items.add(new Item("event:" + u.event().key() + ":" + u.daysUntil(),
                        Notification.reminder(title, body, url, u.event().key())));
            }
        }
        // 2b. Eigene Hausübungen, die morgen fällig sind
        if (prefs.pushExams) {
            LocalDate tomorrow = today.plusDays(1);
            List<at.schoolhub.homework.Homework> hw = QuarkusTransaction.requiringNew().call(() ->
                    at.schoolhub.homework.Homework.list("userId = ?1 and doneAt is null and dueDate = ?2", user.id, tomorrow));
            for (var h : hw) {
                items.add(new Item("homework:" + h.id + ":" + tomorrow,
                        Notification.reminder("Hausübung für morgen" + (h.subjectCode != null ? " (" + h.subjectCode + ")" : "") + ": " + h.title,
                                h.notes != null ? h.notes : "Noch nicht als erledigt markiert.", "/hausuebungen", "homework-" + h.id)));
            }
        }
        // 3. Stundenplan-Änderungen am nächsten Schultag
        if (prefs.pushTimetable && user.role != Role.ADMIN && QuarkusTransaction.requiringNew().call(() -> credentials.exists(user.id))) {
            LocalDate next = nextSchoolDay(today);
            List<Lesson> changed = timetable.timetable(user.id, next, next).lessons().stream()
                    .filter(l -> l.status() != LessonStatus.NORMAL && l.status() != LessonStatus.EXAM).toList();
            if (!changed.isEmpty()) {
                String day = next.equals(today.plusDays(1)) ? "Morgen" : next.format(DateTimeFormatter.ofPattern("EEEE", Locale.GERMAN));
                String body = changed.stream().map(ReminderJob::describe).distinct().collect(Collectors.joining(", "));
                items.add(new Item("timetable:" + next + ":" + body.hashCode(),
                        Notification.reminder(day + ": " + changed.size() + (changed.size() == 1 ? " Änderung" : " Änderungen") + " im Stundenplan",
                                body, "/stundenplan?datum=" + next, "timetable-" + next)));
            }
        }
        return items;
    }

    static String describe(Lesson l) {
        String s = l.subject().code();
        return switch (l.status()) {
            case CANCELLED -> s + " entfällt";
            case SUBSTITUTION -> s + " mit " + l.teachers().stream().map(t -> t.code()).collect(Collectors.joining("/"));
            case ROOM_CHANGE -> s + " in " + l.rooms().stream().map(r -> r.code()).collect(Collectors.joining("/"));
            default -> s;
        };
    }

    static LocalDate nextSchoolDay(LocalDate today) {
        LocalDate d = today.plusDays(1);
        while (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) d = d.plusDays(1);
        return d;
    }

    /** Trägt die Nachricht ins Protokoll ein; {@code false}, wenn sie schon verschickt wurde. */
    private boolean markSent(Long userId, String key) {
        String k = key.length() > 200 ? key.substring(0, 200) : key;
        return QuarkusTransaction.requiringNew().call(() -> em.createNativeQuery(
                        "insert into push_log (user_id, dedupe_key) values (:u, :k) on conflict do nothing")
                .setParameter("u", userId).setParameter("k", k).executeUpdate()) == 1;
    }
}
