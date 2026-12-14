package at.schoolhub.course;

import at.schoolhub.common.ApiException;
import at.schoolhub.course.CourseDtos.CourseDetail;
import at.schoolhub.course.CourseDtos.CourseInput;
import at.schoolhub.course.CourseDtos.CourseList;
import at.schoolhub.course.CourseDtos.ItemInput;
import at.schoolhub.course.CourseDtos.OrderInput;
import at.schoolhub.course.CourseDtos.SectionInput;
import at.schoolhub.files.BlobStore;
import at.schoolhub.files.ContentTypes;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** Kurse: Übersicht, Kursseite, Bearbeitung durch Lehrkräfte, Abgaben. Rechte prüft {@link CourseService}. */
@Path("/api")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class CourseResource {

    @Inject
    CurrentUser currentUser;
    @Inject
    CourseService courses;
    @Inject
    BlobStore blobs;

    // ── Übersicht ─────────────────────────────────────────────

    @Inject
    at.schoolhub.moodle.MoodleService moodle;

    @GET
    @Path("/courses")
    @Transactional
    public CourseList list(@QueryParam("year") Integer year, @QueryParam("q") String q) {
        AppUser me = currentUser.get();
        List<CourseDtos.CourseSummary> external = List.of();
        String state = "NOT_CONNECTED";
        String error = null;
        if (me.role != at.schoolhub.user.Role.ADMIN && moodle.connected(me.id)) {
            try {
                external = moodleCourses(me);
                state = "CONNECTED";
            } catch (ApiException e) {
                state = "ERROR";
                error = e.getMessage();
            }
        }
        return courses.list(me, year, q, external, state, error);
    }

    /** Moodle-Kurse als Kacheln, mit offenen Aufgaben aus der Abgaben-Liste. */
    private List<CourseDtos.CourseSummary> moodleCourses(AppUser me) {
        var assignments = moodle.listQuietly(me);
        boolean student = me.role == at.schoolhub.user.Role.SCHUELER;
        return moodle.courses(me).stream().map(c -> {
            int open = (int) assignments.stream().filter(a -> a.courseId() == c.id())
                    .filter(a -> List.of("OPEN", "DRAFT", "OVERDUE").contains(a.state())).count();
            int y = moodle.schoolYearOf(c, me);
            String code = at.schoolhub.moodle.MoodleService.subjectCodeOf(c);
            return new CourseDtos.CourseSummary(c.id(), c.fullName().isBlank() ? c.shortName() : c.fullName(), null,
                    code, null, y, SchoolYear.label(y), String.join(", ", c.teachers()), null, open,
                    student ? "STUDENT" : "TEACHER", "MOODLE");
        }).toList();
    }

    @GET
    @Path("/courses/options")
    @Transactional
    public CourseDtos.Options options() {
        return courses.options(currentUser.get());
    }

    @GET
    @Path("/courses/upcoming")
    @Transactional
    public List<CourseDtos.UpcomingAssignment> upcoming(@QueryParam("limit") Integer limit) {
        return courses.upcoming(currentUser.get(), limit == null ? 5 : Math.min(Math.max(limit, 1), 20));
    }

    @GET
    @Path("/courses/assignments")
    @Transactional
    public List<CourseDtos.UpcomingAssignment> assignments() {
        return courses.assignments(currentUser.get());
    }

    @PUT
    @Path("/courses/{id}/items/{iid}/completion")
    @Transactional
    public CourseDetail completion(@PathParam("id") Long id, @PathParam("iid") Long iid, CourseDtos.CompletionInput in) {
        if (in == null) throw ApiException.badRequest("BODY", "Angabe zum Abschluss fehlt.");
        AppUser me = currentUser.get();
        var access = courses.require(id, me);
        courses.setCompletion(access, iid, me, in.completed());
        return courses.detail(access, me);
    }

    @GET
    @Path("/courses/recent-files")
    @Transactional
    public List<CourseDtos.RecentFile> recentFiles(@QueryParam("days") Integer days, @QueryParam("limit") Integer limit) {
        return courses.recentFiles(currentUser.get(), days == null ? 14 : Math.min(Math.max(days, 1), 60),
                limit == null ? 5 : Math.min(Math.max(limit, 1), 20));
    }

    @POST
    @Path("/courses")
    @Transactional
    public Response create(CourseInput in) {
        AppUser me = currentUser.get();
        Course c = courses.create(me, in == null ? new CourseInput(null, null, null, null, null, null) : in);
        return Response.status(Response.Status.CREATED).entity(courses.detail(courses.require(c.id, me), me)).build();
    }

    // ── Kurs ──────────────────────────────────────────────────

    @GET
    @Path("/courses/{id}")
    @Transactional
    public CourseDetail detail(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        return courses.detail(courses.require(id, me), me);
    }

    @PUT
    @Path("/courses/{id}")
    @Transactional
    public CourseDetail update(@PathParam("id") Long id, CourseInput in) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        courses.update(a, in);
        return courses.detail(a, me);
    }

    @DELETE
    @Path("/courses/{id}")
    @Transactional
    public Response delete(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        courses.delete(courses.requireEdit(id, me), me);
        return Response.noContent().build();
    }

    /** Neue Schüler:innen der verknüpften Klasse in den Kurs übernehmen. */
    @POST
    @Path("/courses/{id}/enroll")
    @Transactional
    public CourseDetail enroll(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        courses.enrollClassroom(a.course());
        return courses.detail(a, me);
    }

    // ── Abschnitte ────────────────────────────────────────────

    @POST
    @Path("/courses/{id}/sections")
    @Transactional
    public CourseDetail addSection(@PathParam("id") Long id, SectionInput in) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        courses.addSection(a, in == null ? null : in.title());
        return courses.detail(a, me);
    }

    @PUT
    @Path("/courses/{id}/sections/order")
    @Transactional
    public CourseDetail orderSections(@PathParam("id") Long id, OrderInput in) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        courses.orderSections(a, in == null ? null : in.ids());
        return courses.detail(a, me);
    }

    @PUT
    @Path("/courses/{id}/sections/{sid}")
    @Transactional
    public CourseDetail updateSection(@PathParam("id") Long id, @PathParam("sid") Long sid, SectionInput in) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        courses.updateSection(courses.section(a, sid), in == null ? new SectionInput(null, null) : in);
        return courses.detail(a, me);
    }

    @DELETE
    @Path("/courses/{id}/sections/{sid}")
    @Transactional
    public CourseDetail deleteSection(@PathParam("id") Long id, @PathParam("sid") Long sid) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        courses.deleteSection(a, courses.section(a, sid));
        return courses.detail(a, me);
    }

    // ── Inhalte ───────────────────────────────────────────────

    @POST
    @Path("/courses/{id}/sections/{sid}/items")
    @Transactional
    public CourseDetail addItem(@PathParam("id") Long id, @PathParam("sid") Long sid, ItemInput in) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        if (in == null) throw ApiException.badRequest("BODY", "Angaben fehlen.");
        courses.addItem(a, courses.section(a, sid), in);
        return courses.detail(a, me);
    }

    @POST
    @Path("/courses/{id}/sections/{sid}/files")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Transactional
    public CourseDetail addFile(@PathParam("id") Long id, @PathParam("sid") Long sid, @RestForm("file") FileUpload file,
                                @RestForm("title") String title, @RestForm("visible") Boolean visible,
                                @RestForm("visibleFrom") java.time.Instant visibleFrom) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        courses.addFile(a, courses.section(a, sid), file, title, visible == null || visible).visibleFrom = visibleFrom;
        return courses.detail(a, me);
    }

    @PUT
    @Path("/courses/{id}/items/order")
    @Transactional
    public CourseDetail orderItems(@PathParam("id") Long id, OrderInput in) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        if (in == null || in.sectionId() == null) throw ApiException.badRequest("ORDER", "Abschnitt fehlt.");
        courses.orderItems(a, in.sectionId(), in.ids());
        return courses.detail(a, me);
    }

    @PUT
    @Path("/courses/{id}/items/{iid}")
    @Transactional
    public CourseDetail updateItem(@PathParam("id") Long id, @PathParam("iid") Long iid, ItemInput in) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        if (in == null) throw ApiException.badRequest("BODY", "Angaben fehlen.");
        courses.updateItem(courses.item(a, iid), in);
        return courses.detail(a, me);
    }

    @DELETE
    @Path("/courses/{id}/items/{iid}")
    @Transactional
    public CourseDetail deleteItem(@PathParam("id") Long id, @PathParam("iid") Long iid) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.requireEdit(id, me);
        courses.deleteItem(courses.item(a, iid));
        return courses.detail(a, me);
    }

    @GET
    @Path("/courses/{id}/items/{iid}/file")
    @Transactional
    public Response itemFile(@PathParam("id") Long id, @PathParam("iid") Long iid, @QueryParam("download") boolean download) {
        CourseItem i = courses.visibleItem(courses.require(id, currentUser.get()), iid);
        if (i.kind != CourseItem.Kind.FILE || i.fileKey == null) throw ApiException.notFound("Dieser Inhalt hat keine Datei.");
        return file(i.fileKey, i.fileName, i.fileType, download);
    }

    // ── Abgaben ───────────────────────────────────────────────

    @POST
    @Path("/courses/{id}/items/{iid}/submission")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Transactional
    public CourseDetail submit(@PathParam("id") Long id, @PathParam("iid") Long iid, @RestForm("files") List<FileUpload> files) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.require(id, me);
        courses.submit(a, courses.visibleItem(a, iid), me, files);
        return courses.detail(a, me);
    }

    @DELETE
    @Path("/courses/{id}/items/{iid}/submission")
    @Transactional
    public CourseDetail withdraw(@PathParam("id") Long id, @PathParam("iid") Long iid) {
        AppUser me = currentUser.get();
        CourseService.Access a = courses.require(id, me);
        courses.withdraw(courses.visibleItem(a, iid), me);
        return courses.detail(a, me);
    }

    @GET
    @Path("/courses/{id}/items/{iid}/submissions")
    @Transactional
    public CourseDtos.SubmissionOverview submissions(@PathParam("id") Long id, @PathParam("iid") Long iid) {
        CourseService.Access a = courses.requireEdit(id, currentUser.get());
        return courses.submissions(a, courses.item(a, iid));
    }

    @GET
    @Path("/course-files/{fid}")
    @Transactional
    public Response submissionFile(@PathParam("fid") Long fid, @QueryParam("download") boolean download) {
        CourseSubmissionFile f = courses.submissionFile(fid, currentUser.get());
        return file(f.storageKey, f.originalName, f.contentType, download);
    }

    private Response file(String key, String name, String contentType, boolean download) {
        java.nio.file.Path path = blobs.path(key);
        if (!Files.exists(path)) throw ApiException.notFound("Die Datei fehlt im Speicher.");
        boolean inline = !download && ContentTypes.inline(contentType);
        String type = contentType.startsWith("text/") ? contentType + "; charset=utf-8" : contentType;
        String ascii = name.replaceAll("[^\\x20-\\x7E]", "_").replace("\"", "");
        String disposition = (inline ? "inline" : "attachment") + "; filename=\"" + ascii + "\"; filename*=UTF-8''"
                + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        Response.ResponseBuilder r = Response.ok(path.toFile(), type)
                .header("Content-Disposition", disposition)
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "private, max-age=300");
        if (inline) r.header("Content-Security-Policy", "sandbox; default-src 'none'; img-src 'self'; media-src 'self'; style-src 'unsafe-inline'");
        return r.build();
    }
}
