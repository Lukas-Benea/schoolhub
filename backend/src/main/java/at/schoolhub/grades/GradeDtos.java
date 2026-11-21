package at.schoolhub.grades;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class GradeDtos {

    private GradeDtos() {
    }

    public record Summary(Long id, Long classroomId, String className, String subjectCode, String title, int students,
                          int columns) {
    }

    public record CategoryDto(Long id, String name, int weight, int position) {
    }

    public record ColumnDto(Long id, Long categoryId, String name, String kind, String scale, BigDecimal maxPoints,
                            BigDecimal weight, LocalDate date, Long calendarEventId, boolean visibleToStudents, int position,
                            Double average) {
    }

    /** {@code effective} = Note, die in den Schnitt eingeht (bei Punkten über den Notenschlüssel). */
    public record EntryDto(BigDecimal grade, BigDecimal points, boolean absent, String comment, Integer effective) {
    }

    public record StudentRow(Long id, String name, Map<Long, EntryDto> entries, Map<Long, Double> categoryAverages,
                             Double average, Integer suggestion, Integer finalGrade, String finalComment) {
    }

    public record GradebookView(Long id, Long classroomId, String className, String subjectCode, String title,
                                String gradeKey, boolean showAverage, List<CategoryDto> categories, List<ColumnDto> columns,
                                List<StudentRow> students) {
    }

    public record CreateRequest(Long classroomId, String subjectCode, String title) {
    }

    public record SettingsRequest(String title, String gradeKey, Boolean showAverage) {
    }

    public record CategoryRequest(String name, Integer weight) {
    }

    public record ColumnRequest(Long categoryId, String name, String kind, String scale, BigDecimal maxPoints,
                                BigDecimal weight, LocalDate date, Long calendarEventId, Boolean visibleToStudents) {
    }

    public record EntryRequest(Long columnId, Long studentId, BigDecimal grade, BigDecimal points, boolean absent,
                               String comment) {
    }

    public record FinalRequest(Integer grade, String comment) {
    }

    public record Option(Long id, String name) {
    }

    public record Options(List<Option> classrooms, List<Option> subjects, List<String> subjectCodes) {
    }

    public record EventOption(Long id, String title, String kind, LocalDate date, String subjectCode) {
    }

    // ── Schülersicht ──────────────────────────────────────────

    public record MyColumn(Long id, Long categoryId, String name, String kind, String scale, BigDecimal maxPoints,
                           BigDecimal weight, LocalDate date, EntryDto entry) {
    }

    public record MyGradebook(Long id, String subjectCode, String title, String teacher, String gradeKey,
                              List<CategoryDto> categories, List<MyColumn> columns, Double average, Integer suggestion,
                              boolean showAverage) {
    }
}
