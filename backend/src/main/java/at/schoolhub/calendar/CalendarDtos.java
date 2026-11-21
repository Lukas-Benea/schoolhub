package at.schoolhub.calendar;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class CalendarDtos {

    private CalendarDtos() {
    }

    /**
     * Ein Termin. {@code source} ist {@code SCHOOLHUB} (in der App eingetragen), {@code UNTIS}
     * (Prüfung aus dem Stundenplan) oder {@code MOODLE} (Abgabefrist); die letzten beiden sind nur lesbar.
     * {@code key} ist eindeutig. {@code done} = Moodle-Aufgabe ist schon abgegeben.
     */
    public record EventDto(String key, Long id, String source, String scope, String kind, String kindLabel,
                           String title, String subjectCode, String subjectName, String description, LocalDate date,
                           LocalTime startTime, LocalTime endTime, Long classroomId, String classroomName,
                           String createdBy, boolean canEdit, List<Integer> reminders, boolean customReminders,
                           boolean done) {
    }

    public record CalendarResponse(LocalDate from, LocalDate to, List<EventDto> events, boolean untisIncluded) {
    }

    public record UpcomingDto(EventDto event, long daysUntil, boolean remindToday) {
    }

    public record EventInput(String scope, Long classroomId, String kind, String title, String subjectCode,
                             String description, LocalDate date, LocalTime startTime, LocalTime endTime) {
    }

    public record ReminderInput(List<Integer> days) {
    }

    public record Option(String value, String label) {
    }

    public record ClassOption(Long id, String name) {
    }

    public record Options(List<ClassOption> classrooms, List<Option> subjects, List<Option> kinds,
                          List<Integer> defaultReminders) {
    }
}
