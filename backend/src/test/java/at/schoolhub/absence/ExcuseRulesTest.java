package at.schoolhub.absence;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static at.schoolhub.absence.ExcuseRules.State.*;
import static org.assertj.core.api.Assertions.assertThat;

class ExcuseRulesTest {

    private static final LocalDate WED = LocalDate.of(2026, 11, 18);
    private static final LocalDate FRI = LocalDate.of(2026, 11, 20);

    @Test
    void returnDateIsNextSchoolDay() {
        assertThat(ExcuseRules.returnDate(WED, WED.plusDays(1), LocalTime.of(16, 55))).isEqualTo(FRI);
        // Freitag krank → Montag zurück
        assertThat(ExcuseRules.returnDate(FRI, FRI, LocalTime.of(15, 55))).isEqualTo(LocalDate.of(2026, 11, 23));
    }

    @Test
    void shortAbsenceReturnsSameDay() {
        assertThat(ExcuseRules.returnDate(WED, WED, LocalTime.of(9, 40))).isEqualTo(WED);
        // mehrtägig zählt nie als "kurz"
        assertThat(ExcuseRules.returnDate(WED, FRI, LocalTime.of(9, 40))).isEqualTo(LocalDate.of(2026, 11, 23));
    }

    @Test
    void deadlineAndStates() {
        LocalDate deadline = ExcuseRules.deadline(FRI, 7);
        assertThat(deadline).isEqualTo(LocalDate.of(2026, 11, 27));
        assertThat(ExcuseRules.daysLeft(deadline, LocalDate.of(2026, 11, 22))).isEqualTo(5);

        assertThat(ExcuseRules.state(false, false, FRI, deadline, WED)).isEqualTo(ONGOING);
        assertThat(ExcuseRules.state(false, false, FRI, deadline, FRI)).isEqualTo(OPEN);
        assertThat(ExcuseRules.state(false, false, FRI, deadline, deadline)).isEqualTo(OPEN); // am letzten Tag noch offen
        assertThat(ExcuseRules.state(false, false, FRI, deadline, deadline.plusDays(1))).isEqualTo(OVERDUE);
        assertThat(ExcuseRules.state(false, true, FRI, deadline, deadline.plusDays(1))).isEqualTo(HANDED_IN);
        assertThat(ExcuseRules.state(true, true, FRI, deadline, deadline.plusDays(1))).isEqualTo(EXCUSED);
    }

    @Test
    void schoolYearStartsInSeptember() {
        assertThat(AbsenceService.schoolYearStart(LocalDate.of(2026, 11, 21))).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(AbsenceService.schoolYearStart(LocalDate.of(2027, 3, 1))).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(AbsenceService.schoolYearStart(LocalDate.of(2027, 9, 1))).isEqualTo(LocalDate.of(2027, 9, 1));
    }

    @Test
    void countsSchoolDays() {
        assertThat(AbsenceService.schoolDays(FRI, FRI.plusDays(3))).isEqualTo(2); // Fr + Mo
    }
}
