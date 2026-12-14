package at.schoolhub.today;

import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.timetable.LessonStatus;
import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableDtos.TimetableResponse;
import at.schoolhub.timetable.TimetableService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Baut die "Heute"-Startseite: aktuelle/nächste Stunde, Tagesplan, Änderungen. */
@ApplicationScoped
public class TodayService {

    public record DaySummary(int lessonCount, int cancelledCount, int changeCount, LocalTime firstStart, LocalTime lastEnd) {
    }

    public record TodayResponse(
            LocalDateTime now,
            LocalDate date,
            boolean isToday,
            boolean schoolOverToday,
            Lesson current,
            Lesson next,
            List<Lesson> lessons,
            List<Lesson> changes,
            DaySummary summary,
            boolean untisConnected,
            Instant fetchedAt,
            boolean stale, String zone) {
    }

    @Inject
    TimetableService timetable;
    @Inject
    TimeProvider time;

    public TodayResponse today(Long userId) {
        LocalDateTime now = time.localNow();
        LocalDate today = now.toLocalDate();
        TimetableResponse tt;
        try {
            tt = timetable.timetable(userId, today, today.plusDays(10));
        } catch (ApiException e) {
            if ("NO_UNTIS".equals(e.code())) {
                return new TodayResponse(now, today, true, false, null, null, List.of(), List.of(),
                        new DaySummary(0, 0, 0, null, null), false, null, false, time.zone().getId());
            }
            throw e;
        }

        Map<LocalDate, List<Lesson>> byDay = tt.lessons().stream()
                .collect(Collectors.groupingBy(Lesson::date, TreeMap::new, Collectors.toList()));

        List<Lesson> todays = byDay.getOrDefault(today, List.of());
        boolean schoolOverToday = !todays.isEmpty() && todays.stream()
                .filter(l -> l.status() != LessonStatus.CANCELLED)
                .allMatch(l -> !l.end().isAfter(now.toLocalTime()));
        boolean noActiveToday = todays.stream().allMatch(l -> l.status() == LessonStatus.CANCELLED);

        LocalDate shown = today;
        if (todays.isEmpty() || schoolOverToday || noActiveToday) {
            shown = byDay.keySet().stream().filter(d -> d.isAfter(today)).findFirst().orElse(today);
        }
        List<Lesson> lessons = byDay.getOrDefault(shown, List.of());
        boolean isToday = shown.equals(today);

        Lesson current = null;
        Lesson next = null;
        for (Lesson l : lessons) {
            if (l.status() == LessonStatus.CANCELLED) continue;
            LocalDateTime start = l.date().atTime(l.start());
            LocalDateTime end = l.date().atTime(l.end());
            if (!now.isBefore(start) && now.isBefore(end)) {
                current = l;
            } else if (start.isAfter(now) && next == null) {
                next = l;
            }
        }

        // Änderungen am angezeigten Tag und am Schultag danach
        final LocalDate shownDay = shown;
        LocalDate following = byDay.keySet().stream().filter(d -> d.isAfter(shownDay)).findFirst().orElse(null);
        List<Lesson> changes = tt.lessons().stream()
                .filter(l -> l.date().equals(shownDay) || l.date().equals(following))
                .filter(l -> l.status() != LessonStatus.NORMAL)
                .toList();

        List<Lesson> active = lessons.stream().filter(l -> l.status() != LessonStatus.CANCELLED).toList();
        DaySummary summary = new DaySummary(
                active.size(),
                (int) lessons.stream().filter(l -> l.status() == LessonStatus.CANCELLED).count(),
                (int) lessons.stream().filter(l -> l.status() != LessonStatus.NORMAL).count(),
                active.isEmpty() ? null : active.get(0).start(),
                active.isEmpty() ? null : active.get(active.size() - 1).end());

        return new TodayResponse(now, shown, isToday, schoolOverToday, current, next, lessons, changes, summary,
                true, tt.fetchedAt(), tt.stale(), time.zone().getId());
    }
}
