package at.schoolhub.absence;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;

/**
 * Wann muss die Entschuldigung abgegeben sein?
 * <ul>
 *   <li><b>Gesundmeldung</b> ist der erste Schultag zurück: bei einer Abwesenheit von wenigen Stunden
 *       (endet vor 13:00, nur ein Tag) derselbe Tag, sonst der nächste Werktag nach dem letzten Fehltag.</li>
 *   <li><b>Frist</b> = Gesundmeldung + eingestellte Tage (Standard 7, Kalendertage).</li>
 * </ul>
 */
public final class ExcuseRules {

    static final LocalTime PARTIAL_DAY_END = LocalTime.of(13, 0);

    public enum State { EXCUSED, HANDED_IN, ONGOING, OPEN, OVERDUE }

    private ExcuseRules() {
    }

    public static LocalDate returnDate(LocalDate start, LocalDate end, LocalTime endTime) {
        if (start.equals(end) && endTime != null && endTime.isBefore(PARTIAL_DAY_END)) return end;
        LocalDate d = end.plusDays(1);
        while (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) d = d.plusDays(1);
        return d;
    }

    public static LocalDate deadline(LocalDate returnDate, int days) {
        return returnDate.plusDays(days);
    }

    public static State state(boolean excused, boolean handedIn, LocalDate returnDate, LocalDate deadline, LocalDate today) {
        if (excused) return State.EXCUSED;
        if (handedIn) return State.HANDED_IN;
        if (today.isBefore(returnDate)) return State.ONGOING;
        return today.isAfter(deadline) ? State.OVERDUE : State.OPEN;
    }

    public static long daysLeft(LocalDate deadline, LocalDate today) {
        return ChronoUnit.DAYS.between(today, deadline);
    }
}
