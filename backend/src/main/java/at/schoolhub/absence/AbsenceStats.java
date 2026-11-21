package at.schoolhub.absence;

import at.schoolhub.absence.AbsenceDtos.AbsenceDto;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.timetable.LessonStatus;
import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableService;
import at.schoolhub.user.AppUser;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fehlstunden-Ampel: versäumte Unterrichtsstunden je Fach im laufenden Semester.
 * Nach § 20 SchUG kann ab mehr als 30 % versäumter Stunden eine Feststellungsprüfung nötig werden –
 * die Ampel warnt deshalb früh: grün unter 15 %, gelb ab 15 %, rot ab 25 %.
 */
@ApplicationScoped
public class AbsenceStats {

    static final double YELLOW = 15, RED = 25, LIMIT = 30;

    public record SubjectStat(String subjectCode, String subjectName, int held, int missed, int missedExcused,
                              double percent, String level) {
    }

    public record Stats(String semester, LocalDate from, LocalDate to, List<SubjectStat> subjects, int held, int missed,
                        double percent, String level, double yellow, double red, double limit) {
    }

    @Inject
    AbsenceService absences;
    @Inject
    TimetableService timetable;
    @Inject
    TimeProvider time;

    /** 1. Semester: September bis Jänner, 2. Semester: Februar bis Schulschluss. */
    public static LocalDate[] semester(LocalDate today) {
        LocalDate yearStart = AbsenceService.schoolYearStart(today);
        LocalDate secondStart = LocalDate.of(yearStart.getYear() + 1, Month.FEBRUARY, 1);
        return today.isBefore(secondStart)
                ? new LocalDate[]{yearStart, secondStart.minusDays(1)}
                : new LocalDate[]{secondStart, LocalDate.of(yearStart.getYear() + 1, Month.JULY, 15)};
    }

    public Stats stats(AppUser me) {
        LocalDate today = time.today();
        LocalDate[] sem = semester(today);
        LocalDate to = today.isBefore(sem[1]) ? today : sem[1];
        String name = sem[0].getMonth() == Month.SEPTEMBER ? "1. Semester" : "2. Semester";
        var response = absences.list(me);
        if (!response.supported()) return new Stats(name, sem[0], to, List.of(), 0, 0, 0, "GREEN", YELLOW, RED, LIMIT);

        List<Lesson> lessons = new ArrayList<>();
        for (LocalDate start = sem[0]; !start.isAfter(to); start = start.plusDays(42)) {
            LocalDate end = start.plusDays(41).isAfter(to) ? to : start.plusDays(41);
            lessons.addAll(timetable.timetable(me.id, start, end).lessons());
        }
        List<AbsenceDto> list = response.absences().stream().filter(a -> !a.endDate().isBefore(sem[0])).toList();
        return compute(name, sem[0], to, lessons, list);
    }

    static Stats compute(String name, LocalDate from, LocalDate to, List<Lesson> lessons, List<AbsenceDto> absences) {
        record Acc(String name, int[] held, int[] missed, int[] excused) {
        }
        Map<String, Acc> per = new LinkedHashMap<>();
        for (Lesson l : lessons) {
            if (l.status() == LessonStatus.CANCELLED || l.date().isAfter(to) || l.date().isBefore(from)) continue;
            Acc acc = per.computeIfAbsent(l.subject().code(), k -> new Acc(l.subject().name(), new int[1], new int[1], new int[1]));
            acc.held()[0]++;
            for (AbsenceDto a : absences) {
                if (covers(a, l)) {
                    acc.missed()[0]++;
                    if (a.excused()) acc.excused()[0]++;
                    break;
                }
            }
        }
        List<SubjectStat> subjects = per.entrySet().stream()
                .map(e -> {
                    double p = pct(e.getValue().missed()[0], e.getValue().held()[0]);
                    return new SubjectStat(e.getKey(), e.getValue().name(), e.getValue().held()[0], e.getValue().missed()[0],
                            e.getValue().excused()[0], p, level(p));
                })
                .sorted(Comparator.comparingDouble(SubjectStat::percent).reversed().thenComparing(SubjectStat::subjectCode))
                .toList();
        int held = subjects.stream().mapToInt(SubjectStat::held).sum();
        int missed = subjects.stream().mapToInt(SubjectStat::missed).sum();
        String worst = subjects.stream().map(SubjectStat::level).reduce("GREEN", (a, b) -> rank(b) > rank(a) ? b : a);
        return new Stats(name, from, to, subjects, held, missed, pct(missed, held), worst, YELLOW, RED, LIMIT);
    }

    /** Überschneidet die Abwesenheit diese Stunde? Am ersten/letzten Tag zählen die Uhrzeiten. */
    static boolean covers(AbsenceDto a, Lesson l) {
        if (l.date().isBefore(a.startDate()) || l.date().isAfter(a.endDate())) return false;
        LocalTime start = l.date().equals(a.startDate()) && a.startTime() != null ? a.startTime() : LocalTime.MIN;
        LocalTime end = l.date().equals(a.endDate()) && a.endTime() != null ? a.endTime() : LocalTime.MAX;
        return l.start().isBefore(end) && l.end().isAfter(start);
    }

    static String level(double p) {
        return p >= RED ? "RED" : p >= YELLOW ? "YELLOW" : "GREEN";
    }

    private static int rank(String level) {
        return switch (level) {
            case "RED" -> 2;
            case "YELLOW" -> 1;
            default -> 0;
        };
    }

    private static double pct(int part, int total) {
        return total == 0 ? 0 : Math.round(part * 1000.0 / total) / 10.0;
    }
}
