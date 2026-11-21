package at.schoolhub.absence;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class AbsenceDtos {

    private AbsenceDtos() {
    }

    public record AbsenceDto(long id, LocalDate startDate, LocalDate endDate, LocalTime startTime, LocalTime endTime,
                             boolean fullDays, int schoolDays, String reason, String text, boolean excused,
                             String excuseStatus, LocalDate returnDate, LocalDate deadline, long daysLeft,
                             String state, Instant handedInAt) {
    }

    public record Summary(int total, int open, int overdue, int excused, int handedIn, int schoolDays) {
    }

    public record AbsenceResponse(boolean supported, String message, LocalDate from, LocalDate to, int deadlineDays,
                                  List<AbsenceDto> absences, Summary summary, java.time.Instant fetchedAt, boolean stale) {
    }
}
