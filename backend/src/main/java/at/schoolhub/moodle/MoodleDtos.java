package at.schoolhub.moodle;

import java.time.Instant;
import java.util.List;

public final class MoodleDtos {

    private MoodleDtos() {
    }

    public record Status(String mode, boolean connected, String baseUrl, String defaultUrl, String siteName,
                         String fullName, Instant connectedAt) {
    }

    /** Verbinden mit Benutzername + Passwort ODER Token. Im Demo-Modus genügt ein leerer Aufruf. */
    public record ConnectRequest(String baseUrl, String username, String password, String token) {
    }

    /** Zwischengespeicherte Sicht auf eine Aufgabe inklusive eigenem Abgabestand. */
    public record CachedAssignment(MoodleModels.Assignment assignment, String courseShort, String courseName,
                                   String status, boolean graded, String grade, int fileCount, Instant modified) {
    }

    public record AssignmentDto(long id, long cmid, long courseId, String courseShort, String courseName, String name,
                                Instant dueDate, Instant cutoffDate, Instant allowFrom, String state, Long daysLeft,
                                String status, int fileCount, Instant modified, String grade, boolean canSubmit,
                                boolean late, String url) {
    }

    public record AssignmentList(List<AssignmentDto> assignments, Instant fetchedAt, String siteName) {
    }

    public record FileDto(String name, long size, Instant modified) {
    }

    public record AssignmentDetail(AssignmentDto assignment, String introHtml, List<FileDto> files, int maxFiles,
                                   long maxBytes, String fileTypes, boolean canEdit, boolean canSubmit,
                                   boolean requiresStatement, String statement) {
    }

    public record SubmitRequest(boolean acceptStatement, boolean confirmed) {
    }

    // ── Kurse aus Moodle ──────────────────────────────────────

    /** Datei eines Inhalts; geladen wird über SchoolHub ({@code index}), die Moodle-Adresse bleibt im Backend. */
    public record ModuleFileDto(int index, String name, String path, long size, String mimeType, Instant modified) {
    }

    /** Ein Inhalt. Bei Aufgaben ({@code modName = assign}) steht der eigene Stand in {@code assignment}, falls bekannt. */
    public record ModuleDto(long cmid, String modName, String name, String descriptionHtml, String moodleUrl, String externalUrl,
                            List<ModuleFileDto> files, Long assignmentId, AssignmentDto assignment, Integer completionState) {
    }

    public record SectionDto(long id, int number, String name, String summaryHtml, List<ModuleDto> modules) {
    }

    public record MoodleCourseDto(long id, String shortName, String fullName, String summaryHtml, List<String> teachers,
                                  int schoolYear, String schoolYearLabel, String moodleUrl, String siteName,
                                  List<SectionDto> sections, Instant fetchedAt) {
    }

    public record NavItem(long cmid, String name, String modName) {
    }

    public record DiscussionDto(long id, String subject, String author, Instant created, Instant modified, int replies,
                                String messageHtml, boolean pinned) {
    }

    public record PostDto(long id, long parentId, String subject, String author, Instant created, String messageHtml) {
    }

    /** Ein Inhalt als eigene Seite, wie in Moodle: mit Abschnitt, Vor/Zurück und je nach Art Text oder Forum. */
    public record ActivityDto(long courseId, String courseName, int schoolYear, long sectionId, String sectionName,
                              ModuleDto module, NavItem previous, NavItem next, String pageHtml,
                              List<DiscussionDto> discussions) {
    }
}
