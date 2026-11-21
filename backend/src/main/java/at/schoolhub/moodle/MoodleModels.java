package at.schoolhub.moodle;

import java.time.Instant;
import java.util.List;

/** Datentypen der Moodle-Schicht (unabhängig davon, ob echt oder Mock). */
public final class MoodleModels {

    private MoodleModels() {
    }

    /** Zugang zu Moodle: Basis-Adresse und Web-Service-Token. */
    public record MoodleLogin(String baseUrl, String token) {
        @Override
        public String toString() {
            return "MoodleLogin[" + baseUrl + "]"; // nie den Token loggen
        }
    }

    public record SiteInfo(long userId, String fullName, String siteName, String username) {
    }

    public record Course(long id, String shortName, String fullName) {
    }

    /** Aufgabe (mod_assign) mit den für die Abgabe wichtigen Einstellungen. */
    public record Assignment(long id, long cmid, long courseId, String name, String introHtml, Instant dueDate,
                             Instant cutoffDate, Instant allowFrom, int maxFiles, long maxBytes, String fileTypes,
                             boolean fileSubmissions, boolean requireStatement) {
    }

    public record SubmittedFile(String name, long size, Instant modified) {
    }

    /**
     * Stand der eigenen Abgabe. {@code status}: {@code new}, {@code draft}, {@code submitted}.
     * {@code canEdit}/{@code canSubmit} kommen von Moodle.
     */
    public record Submission(String status, Instant modified, List<SubmittedFile> files, boolean canEdit,
                             boolean canSubmit, boolean graded, String gradeText, String statement) {
    }

    /** Eine zum Hochladen vorbereitete Datei. */
    public record UploadFile(String name, String contentType, byte[] content) {
    }
}
