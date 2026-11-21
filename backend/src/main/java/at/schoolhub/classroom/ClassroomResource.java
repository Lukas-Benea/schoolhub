package at.schoolhub.classroom;

import at.schoolhub.classroom.ClassroomDtos.AnnouncementPage;
import at.schoolhub.classroom.ClassroomDtos.ClassroomDetail;
import at.schoolhub.classroom.ClassroomDtos.ClassroomSummary;
import at.schoolhub.classroom.ClassroomDtos.FeedItem;
import at.schoolhub.classroom.ClassroomDtos.MemberDto;
import at.schoolhub.classroom.ClassroomDtos.RoleChange;
import at.schoolhub.common.ApiException;
import at.schoolhub.files.FileService;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.time.Instant;
import java.util.List;

/** Alle Pfade liegen unter /api, damit sich die Klassen-, Datei- und Ankündigungs-Ressourcen nicht verdecken. */
@Path("/api")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class ClassroomResource {

    static final int MAX_BODY = 5000;
    static final int MAX_ATTACHMENTS = 5;

    @Inject
    ClassroomService service;
    @Inject
    ClassroomAccess access;
    @Inject
    FileService files;
    @Inject
    CurrentUser currentUser;

    @GET
    @Path("/classrooms")
    @Transactional
    public List<ClassroomSummary> list() {
        return service.list(currentUser.get());
    }

    /** Neueste Ankündigungen aus allen eigenen Klassen. */
    @GET
    @Path("/classrooms/feed")
    @Transactional
    public List<FeedItem> feed(@QueryParam("limit") Integer limit) {
        return service.feed(currentUser.get(), limit == null ? 5 : Math.min(Math.max(limit, 1), 20));
    }

    @GET
    @Path("/classrooms/{id}")
    @Transactional
    public ClassroomDetail detail(@PathParam("id") Long id) {
        return service.detail(id, currentUser.get());
    }

    @GET
    @Path("/classrooms/{id}/members")
    @Transactional
    public List<MemberDto> members(@PathParam("id") Long id) {
        return service.members(id, currentUser.get());
    }

    /** Lehrkräfte ernennen Klassensprecher:innen (oder nehmen die Rolle zurück). */
    @PUT
    @Path("/classrooms/{id}/members/{userId}/role")
    @Transactional
    public List<MemberDto> changeRole(@PathParam("id") Long id, @PathParam("userId") Long userId, RoleChange change) {
        AppUser me = currentUser.get();
        ClassroomAccess.Perms p = access.require(id, me);
        if (!p.canModerate()) throw ClassroomAccess.forbidden("Nur Lehrkräfte können Klassensprecher:innen ernennen.");
        ClassRole target;
        try {
            target = ClassRole.valueOf(change == null ? "" : change.role());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("ROLE", "Rolle muss STUDENT oder CLASS_REP sein.");
        }
        if (target == ClassRole.TEACHER) throw ApiException.badRequest("ROLE", "Rolle muss STUDENT oder CLASS_REP sein.");
        ClassroomMember m = ClassroomMember.of(id, userId).orElseThrow(() -> ApiException.notFound("Mitglied nicht gefunden."));
        if (m.role == ClassRole.TEACHER) throw ApiException.badRequest("ROLE", "Lehrkräfte behalten ihre Rolle.");
        m.role = target;
        return service.members(id, me);
    }

    /** Markiert alle Ankündigungen als gelesen. */
    @POST
    @Path("/classrooms/{id}/seen")
    @Transactional
    public Response seen(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        access.require(id, me);
        ClassroomMember.of(id, me.id).ifPresent(m -> m.lastSeenAt = Instant.now());
        return Response.noContent().build();
    }

    @GET
    @Path("/classrooms/{id}/announcements")
    @Transactional
    public AnnouncementPage announcements(@PathParam("id") Long id, @QueryParam("before") Long before) {
        return service.announcements(id, currentUser.get(), before);
    }

    @POST
    @Path("/classrooms/{id}/announcements")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Transactional
    public Response post(@PathParam("id") Long id, @RestForm String body, @RestForm("files") List<FileUpload> uploads) {
        AppUser me = currentUser.get();
        ClassroomAccess.Perms p = access.require(id, me);
        if (!p.canPost()) {
            throw ClassroomAccess.forbidden("Ankündigungen schreiben Lehrkräfte und Klassensprecher:innen.");
        }
        String text = body == null ? "" : body.strip();
        if (text.isEmpty()) throw ApiException.badRequest("BODY", "Die Ankündigung ist leer.");
        if (text.length() > MAX_BODY) throw ApiException.badRequest("BODY", "Höchstens " + MAX_BODY + " Zeichen.");
        List<FileUpload> attached = uploads == null ? List.of() : uploads;
        if (attached.size() > MAX_ATTACHMENTS) {
            throw ApiException.badRequest("FILES", "Höchstens " + MAX_ATTACHMENTS + " Anhänge pro Ankündigung.");
        }
        attached.forEach(files::checkSize);

        Announcement a = new Announcement();
        a.classroomId = id;
        a.author = me;
        a.body = text;
        a.persist();
        for (FileUpload u : attached) {
            files.save(id, null, a.id, me, u);
        }
        return Response.status(Response.Status.CREATED).entity(java.util.Map.of("id", a.id)).build();
    }
}
