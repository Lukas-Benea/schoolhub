package at.schoolhub.timetable;

import at.schoolhub.common.ApiException;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.Map;

/** Persönliche Anpassungen am Stundenplan: Fachfarben und Notizen zu einzelnen Stunden. */
@Path("/api")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class PersonalizationResource {

    public record ColorDto(@NotBlank String color) {
    }

    public record NoteDto(@Size(max = 2000, message = "Notiz ist zu lang (max. 2000 Zeichen)") String text) {
    }

    @Inject
    CurrentUser currentUser;

    // ── Fachfarben ────────────────────────────────────────────

    @GET
    @Path("/subject-styles")
    @Transactional
    public Map<String, String> styles() {
        return SubjectStyle.colorsOf(currentUser.id());
    }

    @PUT
    @Path("/subject-styles/{code}")
    @Transactional
    public Map<String, String> setColor(@PathParam("code") String code, @Valid ColorDto dto) {
        if (!SubjectColors.isValid(dto.color())) {
            throw ApiException.badRequest("COLOR", "Farbe muss im Format #RRGGBB sein.");
        }
        Long userId = currentUser.id();
        SubjectStyle style = SubjectStyle.<SubjectStyle>find("userId = ?1 and subjectCode = ?2", userId, code)
                .firstResultOptional().orElseGet(() -> {
                    SubjectStyle s = new SubjectStyle();
                    s.userId = userId;
                    s.subjectCode = code;
                    return s;
                });
        style.color = dto.color().toUpperCase();
        style.persist();
        return SubjectStyle.colorsOf(userId);
    }

    @DELETE
    @Path("/subject-styles/{code}")
    @Transactional
    public Map<String, String> resetColor(@PathParam("code") String code) {
        SubjectStyle.delete("userId = ?1 and subjectCode = ?2", currentUser.id(), code);
        return SubjectStyle.colorsOf(currentUser.id());
    }

    // ── Notizen ───────────────────────────────────────────────

    @PUT
    @Path("/lesson-notes/{key}")
    @Transactional
    public NoteDto setNote(@PathParam("key") String key, @Valid NoteDto dto) {
        if (!key.matches("^\\d{4}-\\d{2}-\\d{2}_\\d{4}_[\\w.-]{1,40}$")) {
            throw ApiException.badRequest("KEY", "Ungültiger Stunden-Schlüssel.");
        }
        Long userId = currentUser.id();
        if (dto.text() == null || dto.text().isBlank()) {
            LessonNote.delete("userId = ?1 and lessonKey = ?2", userId, key);
            return new NoteDto(null);
        }
        LessonNote note = LessonNote.<LessonNote>find("userId = ?1 and lessonKey = ?2", userId, key)
                .firstResultOptional().orElseGet(() -> {
                    LessonNote n = new LessonNote();
                    n.userId = userId;
                    n.lessonKey = key;
                    return n;
                });
        note.text = dto.text().strip();
        note.updatedAt = Instant.now();
        note.persist();
        return new NoteDto(note.text);
    }

    @DELETE
    @Path("/lesson-notes/{key}")
    @Transactional
    public Response deleteNote(@PathParam("key") String key) {
        LessonNote.delete("userId = ?1 and lessonKey = ?2", currentUser.id(), key);
        return Response.noContent().build();
    }
}
