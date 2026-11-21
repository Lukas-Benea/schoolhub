package at.schoolhub.moodle;

import at.schoolhub.moodle.MoodleModels.Assignment;
import at.schoolhub.moodle.MoodleModels.Course;
import at.schoolhub.moodle.MoodleModels.MoodleLogin;
import at.schoolhub.moodle.MoodleModels.SiteInfo;
import at.schoolhub.moodle.MoodleModels.Submission;
import at.schoolhub.moodle.MoodleModels.UploadFile;

import java.util.List;

/**
 * Zugriff auf Moodle über die Web-Services (dieselbe Schnittstelle wie die Moodle-App).
 * Umsetzungen: {@code RealMoodleGateway} und {@code MockMoodleGateway}, gewählt über {@code MOODLE_MODE}.
 */
public interface MoodleGateway {

    /** Holt mit Benutzername und Passwort einen Token (Dienst {@code moodle_mobile_app}). */
    String login(String baseUrl, String username, String password);

    SiteInfo siteInfo(MoodleLogin login);

    List<Course> courses(MoodleLogin login, long userId);

    List<Assignment> assignments(MoodleLogin login, List<Long> courseIds);

    Submission submission(MoodleLogin login, long assignmentId);

    /** Lädt Dateien hoch und speichert sie als Entwurf (ersetzt die bisherigen Entwurfsdateien). */
    void saveDraft(MoodleLogin login, long assignmentId, List<UploadFile> files);

    /** Endgültig zur Bewertung abgeben. */
    void submit(MoodleLogin login, long assignmentId, boolean acceptStatement);
}
