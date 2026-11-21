package at.schoolhub.timetable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class TimetableDtos {

    private TimetableDtos() {
    }

    public record SubjectRef(String code, String name) {
    }

    /** Lehrkraft oder Raum. {@code originalCode} ist gesetzt, wenn ursprünglich etwas anderes geplant war. */
    public record PlacedRef(String code, String name, String originalCode) {
    }

    public record Lesson(
            String key,
            long untisId,
            LocalDate date,
            LocalTime start,
            LocalTime end,
            String unit,
            SubjectRef subject,
            List<PlacedRef> teachers,
            List<PlacedRef> rooms,
            List<String> klassen,
            LessonStatus status,
            String statusLabel,
            String lessonText,
            String substText,
            String info,
            String color,
            String note,
            String eventTitle,
            String eventKind) {

        public Lesson withPersonal(String color, String note) {
            return new Lesson(key, untisId, date, start, end, unit, subject, teachers, rooms, klassen, status,
                    statusLabel, lessonText, substText, info, color, note, eventTitle, eventKind);
        }

        /** Markierung durch einen Klassentermin (Schularbeit, Test, Abgabe). */
        public Lesson withEvent(String title, String kind) {
            return new Lesson(key, untisId, date, start, end, unit, subject, teachers, rooms, klassen, status,
                    statusLabel, lessonText, substText, info, color, note, title, kind);
        }
    }

    public record TimetableResponse(LocalDate from, LocalDate to, List<Lesson> lessons, Instant fetchedAt,
                                    Instant nextRefreshAt, boolean stale, String source) {
    }

    public record RefreshResponse(boolean refreshed, Instant fetchedAt, Instant nextRefreshAt, String message) {
    }

    public record MetaSubject(String code, String name, String color, boolean customColor) {
    }

    public record MetaElement(String code, String name) {
    }

    public record MetaUnit(String name, LocalTime start, LocalTime end) {
    }

    public record TimetableMeta(List<MetaSubject> subjects, List<MetaElement> teachers, List<MetaElement> rooms,
                                List<MetaElement> klassen, List<MetaUnit> timegrid, String source) {
    }
}
