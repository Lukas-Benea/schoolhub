package at.schoolhub.classroom;

import at.schoolhub.classroom.ClassroomDtos.BodyDto;
import at.schoolhub.classroom.ClassroomDtos.PinDto;
import at.schoolhub.common.ApiException;
import at.schoolhub.files.FileService;
import at.schoolhub.files.StoredFile;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Path("/api")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class AnnouncementResource {

    static final int MAX_COMMENT = 1000;

    @Inject
    ClassroomAccess access;
    @Inject
    FileService files;
    @Inject
    CurrentUser currentUser;

    @PUT
    @Path("/announcements/{id}")
    @Transactional
    public Response edit(@PathParam("id") Long id, BodyDto dto) {
        AppUser me = currentUser.get();
        Announcement a = load(id, me);
        if (!a.author.id.equals(me.id)) throw ClassroomAccess.forbidden("Nur die Verfasserin oder der Verfasser kann bearbeiten.");
        String text = dto == null || dto.body() == null ? "" : dto.body().strip();
        if (text.isEmpty() || text.length() > ClassroomResource.MAX_BODY) {
            throw ApiException.badRequest("BODY", "Text fehlt oder ist zu lang (max. " + ClassroomResource.MAX_BODY + " Zeichen).");
        }
        a.body = text;
        a.editedAt = Instant.now();
        return Response.noContent().build();
    }

    @DELETE
    @Path("/announcements/{id}")
    @Transactional
    public Response delete(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        Announcement a = load(id, me);
        ClassroomAccess.Perms p = access.require(a.classroomId, me);
        if (!p.isAuthorOrModerator(a.author.id, me.id)) throw ClassroomAccess.forbidden("Du kannst nur eigene Ankündigungen löschen.");
        List<StoredFile> attached = StoredFile.list("announcementId", id);
        attached.forEach(files::delete);
        a.delete();
        return Response.noContent().build();
    }

    @PUT
    @Path("/announcements/{id}/pin")
    @Transactional
    public Response pin(@PathParam("id") Long id, PinDto dto) {
        AppUser me = currentUser.get();
        Announcement a = load(id, me);
        if (!access.require(a.classroomId, me).canModerate()) throw ClassroomAccess.forbidden("Nur Lehrkräfte können anpinnen.");
        a.pinned = dto != null && dto.pinned();
        return Response.noContent().build();
    }

    @POST
    @Path("/announcements/{id}/comments")
    @Transactional
    public Response comment(@PathParam("id") Long id, BodyDto dto) {
        AppUser me = currentUser.get();
        Announcement a = load(id, me);
        String text = dto == null || dto.body() == null ? "" : dto.body().strip();
        if (text.isEmpty()) throw ApiException.badRequest("BODY", "Der Kommentar ist leer.");
        if (text.length() > MAX_COMMENT) throw ApiException.badRequest("BODY", "Höchstens " + MAX_COMMENT + " Zeichen.");
        AnnouncementComment c = new AnnouncementComment();
        c.announcementId = a.id;
        c.author = me;
        c.body = text;
        c.persist();
        return Response.status(Response.Status.CREATED).entity(Map.of("id", c.id)).build();
    }

    @DELETE
    @Path("/comments/{id}")
    @Transactional
    public Response deleteComment(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        AnnouncementComment c = AnnouncementComment.findById(id);
        if (c == null) throw ApiException.notFound("Kommentar nicht gefunden.");
        Announcement a = load(c.announcementId, me);
        if (!access.require(a.classroomId, me).isAuthorOrModerator(c.author.id, me.id)) {
            throw ClassroomAccess.forbidden("Du kannst nur eigene Kommentare löschen.");
        }
        c.delete();
        return Response.noContent().build();
    }

    /** Lädt die Ankündigung und prüft dabei die Mitgliedschaft. */
    private Announcement load(Long id, AppUser me) {
        Announcement a = Announcement.findById(id);
        if (a == null) throw ApiException.notFound("Ankündigung nicht gefunden.");
        access.require(a.classroomId, me);
        return a;
    }
}
