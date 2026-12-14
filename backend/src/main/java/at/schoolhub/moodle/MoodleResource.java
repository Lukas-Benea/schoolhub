package at.schoolhub.moodle;

import at.schoolhub.moodle.MoodleDtos.AssignmentDetail;
import at.schoolhub.moodle.MoodleDtos.AssignmentList;
import at.schoolhub.moodle.MoodleDtos.ConnectRequest;
import at.schoolhub.moodle.MoodleDtos.Status;
import at.schoolhub.moodle.MoodleDtos.SubmitRequest;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.util.List;

@Path("/api/moodle")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class MoodleResource {

    @Inject
    MoodleService service;
    @Inject
    CurrentUser currentUser;

    @GET
    @Path("/status")
    public Status status() {
        return service.status(currentUser.get());
    }

    /** Verbinden: {@code {"baseUrl","username","password"}} oder {@code {"baseUrl","token"}}. */
    @POST
    @Path("/connect")
    public Status connect(ConnectRequest req) {
        return service.connect(currentUser.get(), req);
    }

    @DELETE
    @Path("/connect")
    public Response disconnect() {
        service.disconnect(currentUser.get());
        return Response.noContent().build();
    }

    @GET
    @Path("/assignments")
    public AssignmentList assignments() {
        return service.list(currentUser.get());
    }

    @GET
    @Path("/assignments/{id}")
    public AssignmentDetail detail(@PathParam("id") long id) {
        return service.detail(currentUser.get(), id);
    }

    /** Dateien als Entwurf speichern. Ersetzt die bisherigen Entwurfsdateien. */
    @POST
    @Path("/assignments/{id}/draft")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public AssignmentDetail draft(@PathParam("id") long id, @RestForm("files") List<FileUpload> files) {
        return service.upload(currentUser.get(), id, files);
    }

    /** Endgültig abgeben. Nur mit {@code confirmed: true} (aus dem Bestätigungsdialog). */
    @POST
    @Path("/assignments/{id}/submit")
    public AssignmentDetail submit(@PathParam("id") long id, SubmitRequest req) {
        return service.submit(currentUser.get(), id, req != null && req.confirmed(), req != null && req.acceptStatement());
    }

    // ── Kurse ─────────────────────────────────────────────────

    @GET
    @Path("/courses/{id}")
    public MoodleDtos.MoodleCourseDto course(@PathParam("id") long id) {
        return service.course(currentUser.get(), id);
    }

    @GET
    @Path("/courses/{id}/modules/{cmid}")
    public MoodleDtos.ActivityDto activity(@PathParam("id") long id, @PathParam("cmid") long cmid) {
        return service.activity(currentUser.get(), id, cmid);
    }

    @GET
    @Path("/courses/{id}/modules/{cmid}/discussions/{did}")
    public List<MoodleDtos.PostDto> discussion(@PathParam("id") long id, @PathParam("cmid") long cmid, @PathParam("did") long did) {
        return service.discussion(currentUser.get(), id, cmid, did);
    }

    @GET
    @Path("/courses/{id}/modules/{cmid}/files/{index}")
    public Response file(@PathParam("id") long id, @PathParam("cmid") long cmid, @PathParam("index") int index,
                         @jakarta.ws.rs.QueryParam("download") boolean download) {
        MoodleModels.Download d = service.file(currentUser.get(), id, cmid, index);
        String type = d.contentType() == null ? at.schoolhub.files.ContentTypes.forName(d.name()) : d.contentType();
        boolean inline = !download && at.schoolhub.files.ContentTypes.inline(type);
        String ascii = d.name().replaceAll("[^\\x20-\\x7E]", "_").replace("\"", "");
        String disposition = (inline ? "inline" : "attachment") + "; filename=\"" + ascii + "\"; filename*=UTF-8''"
                + java.net.URLEncoder.encode(d.name(), java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
        Response.ResponseBuilder r = Response.ok(d.content(), type)
                .header("Content-Disposition", disposition)
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "private, max-age=300");
        if (inline) r.header("Content-Security-Policy", "sandbox; default-src 'none'; img-src 'self'; style-src 'unsafe-inline'");
        return r.build();
    }
}
