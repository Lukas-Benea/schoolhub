package at.schoolhub.classroom;

import at.schoolhub.common.ApiException;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Response;

/**
 * Wer darf was im Klassenraum?
 * <table>
 *   <tr><th></th><th>Lehrkraft / Admin</th><th>Klassensprecher:in</th><th>Schüler:in</th></tr>
 *   <tr><td>Lesen, kommentieren, Dateien hochladen</td><td>✓</td><td>✓</td><td>✓</td></tr>
 *   <tr><td>Ankündigung schreiben, Ordner anlegen</td><td>✓</td><td>✓</td><td>–</td></tr>
 *   <tr><td>Anpinnen, fremde Inhalte löschen, Klassensprecher:in ernennen</td><td>✓</td><td>–</td><td>–</td></tr>
 * </table>
 */
@ApplicationScoped
public class ClassroomAccess {

    /** Effektive Rechte eines Benutzers in einem Klassenraum. */
    public record Perms(Classroom classroom, ClassRole role, boolean admin) {
        public boolean canPost() {
            return admin || role == ClassRole.TEACHER || role == ClassRole.CLASS_REP;
        }

        public boolean canModerate() {
            return admin || role == ClassRole.TEACHER;
        }

        public boolean canManageFolders() {
            return canPost();
        }

        public boolean isAuthorOrModerator(Long authorId, Long userId) {
            return canModerate() || authorId.equals(userId);
        }
    }

    /** Muss in einer Transaktion laufen. 404 statt 403, damit fremde Klassen nicht erratbar sind. */
    public Perms require(Long classroomId, AppUser user) {
        Classroom c = Classroom.findById(classroomId);
        if (c == null) throw ApiException.notFound("Diesen Klassenraum gibt es nicht.");
        if (user.role == Role.ADMIN) return new Perms(c, null, true);
        ClassroomMember m = ClassroomMember.of(classroomId, user.id)
                .orElseThrow(() -> ApiException.notFound("Diesen Klassenraum gibt es nicht."));
        return new Perms(c, m.role, false);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", message);
    }
}
