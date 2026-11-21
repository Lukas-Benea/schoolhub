package at.schoolhub.homework;

import at.schoolhub.common.ApiException;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Hausübungs-Tracker: eigene Liste mit Fach, Fälligkeit und Erledigt-Haken. */
@Path("/api/homework")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class HomeworkResource {

    public record HomeworkDto(Long id, String title, String subjectCode, LocalDate dueDate, String notes, boolean done,
                              Instant doneAt, Instant createdAt) {
        static HomeworkDto of(Homework h) {
            return new HomeworkDto(h.id, h.title, h.subjectCode, h.dueDate, h.notes, h.doneAt != null, h.doneAt, h.createdAt);
        }
    }

    public record HomeworkInput(String title, String subjectCode, LocalDate dueDate, String notes, Boolean done) {
    }

    @Inject
    CurrentUser currentUser;

    /** Offene zuerst (nach Fälligkeit), erledigte der letzten 14 Tage dahinter. {@code all=true} zeigt alle erledigten. */
    @GET
    @Transactional
    public List<HomeworkDto> list(@QueryParam("all") boolean all) {
        Long me = currentUser.id();
        List<Homework> open = Homework.list("userId = ?1 and doneAt is null order by coalesce(dueDate, cast('9999-12-31' as date)), createdAt", me);
        List<Homework> done = all
                ? Homework.list("userId = ?1 and doneAt is not null order by doneAt desc", me)
                : Homework.list("userId = ?1 and doneAt > ?2 order by doneAt desc", me, Instant.now().minusSeconds(14 * 86400));
        return java.util.stream.Stream.concat(open.stream(), done.stream()).map(HomeworkDto::of).toList();
    }

    @POST
    @Transactional
    public Response create(HomeworkInput in) {
        Homework h = new Homework();
        h.userId = currentUser.id();
        apply(h, in);
        if (Homework.count("userId = ?1 and doneAt is null", h.userId) >= 300) {
            throw ApiException.badRequest("TOO_MANY", "Höchstens 300 offene Hausübungen.");
        }
        h.persist();
        return Response.status(Response.Status.CREATED).entity(HomeworkDto.of(h)).build();
    }

    @PUT
    @Path("/{id}")
    @Transactional
    public HomeworkDto update(@PathParam("id") Long id, HomeworkInput in) {
        Homework h = own(id);
        apply(h, in);
        return HomeworkDto.of(h);
    }

    @DELETE
    @Path("/{id}")
    @Transactional
    public Response delete(@PathParam("id") Long id) {
        own(id).delete();
        return Response.noContent().build();
    }

    private Homework own(Long id) {
        Homework h = Homework.findById(id);
        if (h == null || !h.userId.equals(currentUser.id())) throw ApiException.notFound("Hausübung nicht gefunden.");
        return h;
    }

    /** Mit Titel: alle Felder ersetzen. Ohne Titel: nur den Erledigt-Haken setzen. */
    private static void apply(Homework h, HomeworkInput in) {
        if (in == null) throw ApiException.badRequest("INPUT", "Angaben fehlen.");
        if (in.title() != null || h.id == null) {
            String t = in.title() == null ? "" : in.title().strip();
            if (t.isEmpty()) throw ApiException.badRequest("TITLE", "Bitte beschreiben, was zu tun ist.");
            h.title = t.length() > 200 ? t.substring(0, 200) : t;
            h.subjectCode = in.subjectCode() == null || in.subjectCode().isBlank() ? null : in.subjectCode().strip();
            h.dueDate = in.dueDate();
            String n = in.notes() == null ? null : in.notes().strip();
            h.notes = n == null || n.isEmpty() ? null : n.substring(0, Math.min(1000, n.length()));
        }
        if (in.done() != null) h.doneAt = in.done() ? (h.doneAt != null ? h.doneAt : Instant.now()) : null;
    }
}
