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
}
