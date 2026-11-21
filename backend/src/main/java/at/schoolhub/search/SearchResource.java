package at.schoolhub.search;

import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.timetable.LessonStatus;
import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableDtos.TimetableMeta;
import at.schoolhub.timetable.TimetableService;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Datenquelle für die Befehlspalette (Cmd/Strg + K): Fächer, Lehrkräfte, Räume inkl. nächster Stunde. */
@Path("/api/search")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class SearchResource {

    public record SearchHit(String type, String code, String title, String subtitle, String color,
                            LocalDate nextDate, String nextTime, String nextLessonKey) {
    }

    @Inject
    TimetableService timetable;
    @Inject
    CurrentUser currentUser;
    @Inject
    TimeProvider time;

    @GET
    public List<SearchHit> search(@QueryParam("q") String q) {
        if (q == null || q.isBlank()) return List.of();
        String needle = q.trim().toLowerCase(Locale.ROOT);
        Long userId = currentUser.id();
        TimetableMeta meta;
        List<Lesson> upcoming;
        try {
            meta = timetable.meta(userId);
            LocalDate today = time.today();
            upcoming = timetable.timetable(userId, today, today.plusDays(14)).lessons().stream()
                    .filter(l -> l.status() != LessonStatus.CANCELLED)
                    .filter(l -> l.date().isAfter(today) || l.end().isAfter(time.localNow().toLocalTime()))
                    .toList();
        } catch (ApiException e) {
            if ("NO_UNTIS".equals(e.code())) return List.of();
            throw e;
        }

        List<SearchHit> hits = new ArrayList<>();
        meta.subjects().stream().filter(s -> matches(needle, s.code(), s.name())).forEach(s -> hits.add(hit(
                "SUBJECT", s.code(), s.name(), s.code(), s.color(),
                upcoming, l -> l.subject().code().equals(s.code()))));
        meta.teachers().stream().filter(t -> matches(needle, t.code(), t.name())).forEach(t -> hits.add(hit(
                "TEACHER", t.code(), t.name(), t.code(), null,
                upcoming, l -> l.teachers().stream().anyMatch(x -> x.code().equals(t.code())))));
        meta.rooms().stream().filter(r -> matches(needle, r.code(), r.name())).forEach(r -> hits.add(hit(
                "ROOM", r.code(), r.code(), r.name(), null,
                upcoming, l -> l.rooms().stream().anyMatch(x -> x.code().equals(r.code())))));
        return hits.stream().limit(15).toList();
    }

    private static SearchHit hit(String type, String code, String title, String subtitle, String color,
                                 List<Lesson> upcoming, Predicate<Lesson> filter) {
        Lesson next = upcoming.stream().filter(filter).findFirst().orElse(null);
        return new SearchHit(type, code, title, subtitle, color,
                next != null ? next.date() : null,
                next != null ? next.start() + "–" + next.end() : null,
                next != null ? next.key() : null);
    }

    private static boolean matches(String needle, String code, String name) {
        return (code != null && code.toLowerCase(Locale.ROOT).contains(needle))
                || (name != null && name.toLowerCase(Locale.ROOT).contains(needle));
    }
}
