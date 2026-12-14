package at.schoolhub.course;

import java.time.Instant;
import java.util.List;

public final class CourseDtos {

    private CourseDtos() {
    }

    /** Ein Reiter im Schuljahr-Filter: für Schüler:innen "3. Jahr", für Lehrkräfte "2025/26". */
    public record YearTab(int year, String label, String schoolYear, boolean current) {
    }

    /** {@code source}: SCHOOLHUB (eigener Kurs) oder MOODLE (live aus Moodle, nur lesen und abgeben). */
    public record CourseSummary(Long id, String name, String description, String subjectCode, String color, int schoolYear,
                                String schoolYearLabel, String teacher, String classroom, int openAssignments,
                                String role, String source) {
    }

    /** {@code moodle}: CONNECTED, NOT_CONNECTED, ERROR (dann steht der Grund in {@code moodleError}). */
    public record CourseList(int currentYear, int year, List<YearTab> tabs, List<CourseSummary> courses, boolean canCreate,
                             String moodle, String moodleError) {
    }

    public record FileInfo(Long id, String name, String contentType, long size) {
    }

    public record MySubmission(Instant submittedAt, String status, List<FileInfo> files) {
    }

    /**
     * Ein Inhalt. {@code state} nur für Aufgaben aus Sicht der Schülerin bzw. des Schülers:
     * OPEN, SUBMITTED, LATE (zu spät abgegeben), OVERDUE (Frist vorbei, nichts abgegeben).
     */
    public record ItemDto(Long id, Long sectionId, String kind, String title, String description, String url, int position,
                          boolean visible, Instant visibleFrom, boolean released, Instant dueAt, List<String> allowedTypes,
                          Integer maxMb, FileInfo file, String state, MySubmission mySubmission, Integer submissionCount,
                          Instant createdAt, boolean completed) {
    }

    public record CompletionInput(boolean completed) {}

    public record SectionDto(Long id, String title, int position, boolean visible, List<ItemDto> items) {
    }

    public record CourseDetail(Long id, String name, String description, String subjectCode, String color, int schoolYear,
                               String schoolYearLabel, String teacher, String classroom, Long classroomId, boolean canEdit,
                               int students, long maxUploadMb, List<SectionDto> sections) {
    }

    public record CourseInput(String name, String description, String subjectCode, String color, Long classroomId,
                              Integer schoolYear) {
    }

    public record SectionInput(String title, Boolean visible) {
    }

    public record ItemInput(String kind, String title, String description, String url, Boolean visible, Instant visibleFrom,
                            Instant dueAt, String allowedTypes, Integer maxMb) {
    }

    public record OrderInput(Long sectionId, List<Long> ids) {
    }

    /** Eine Zeile in der Abgabenliste der Lehrkraft: alle Teilnehmenden, auch ohne Abgabe. */
    public record SubmissionRow(Long studentId, String studentName, Instant submittedAt, String status,
                                List<FileInfo> files) {
    }

    public record SubmissionOverview(Long itemId, String title, Instant dueAt, int submitted, int total,
                                     List<SubmissionRow> rows) {
    }

    /** Für "Heute": nächste Aufgaben und neue Dateien aus Kursen. */
    public record UpcomingAssignment(Long courseId, String courseName, String subjectCode, String color, Long itemId,
                                     String title, Instant dueAt, String state) {
    }

    public record RecentFile(Long courseId, String courseName, String subjectCode, String color, Long itemId,
                             String title, String fileName, String contentType, long size, Instant createdAt) {
    }

    public record Options(List<Option> classrooms, List<String> subjectCodes, int currentYear) {
    }

    public record Option(Long id, String name) {
    }
}
