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

    /** Kurs. Start/Ende und Lehrkräfte sind optional (nicht jede Abfrage liefert sie). */
    public record Course(long id, String shortName, String fullName, Instant startDate, Instant endDate, String summaryHtml,
                         List<String> teachers) {
        public Course(long id, String shortName, String fullName) {
            this(id, shortName, fullName, null, null, null, List.of());
        }
    }

    /** Eine Datei in einem Kursinhalt (Material, Ordner). {@code fileUrl} braucht den Token – nie an den Browser geben. */
    public record ModuleFile(String name, String path, String fileUrl, long size, String mimeType, Instant modified) {
    }

    /** Ein Kursinhalt (Moodle "Aktivität" oder "Material"): resource, assign, url, page, label, folder, forum, quiz … */
    public record Module(long cmid, long instance, String modName, String name, String url, String descriptionHtml,
                         boolean visible, List<ModuleFile> files, String externalUrl, Integer completionState) {
    }

    public record Section(long id, int number, String name, boolean visible, String summaryHtml, List<Module> modules) {
    }

    /** Heruntergeladene Datei. */
    public record Download(String name, String contentType, byte[] content) {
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

    public record ForumDiscussion(long id, String subject, String author, Instant created, Instant modified, int replies,
                                  String messageHtml, boolean pinned) {
    }

    public record ForumPost(long id, long parentId, String subject, String author, Instant created, String messageHtml) {
    }
}
