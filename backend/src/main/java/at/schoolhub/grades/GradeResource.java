package at.schoolhub.grades;

import at.schoolhub.classroom.ClassRole;
import at.schoolhub.classroom.Classroom;
import at.schoolhub.classroom.ClassroomMember;
import at.schoolhub.grades.GradeDtos.GradebookView;
import at.schoolhub.timetable.TimetableService;
import at.schoolhub.untis.UntisCredentialService;
import at.schoolhub.user.AppUser;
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
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Path("/api")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class GradeResource {

    @Inject
    GradeService grades;
    @Inject
    CurrentUser currentUser;
    @Inject
    TimetableService timetable;
    @Inject
    UntisCredentialService credentials;

    // ── Lehrkräfte ────────────────────────────────────────────

    @GET
    @Path("/gradebooks")
    @Transactional
    public List<GradeDtos.Summary> list() {
        return grades.list(currentUser.get());
    }

    /** Klassen, in denen ich unterrichte, und Fächer aus meinem Stundenplan. */
    @GET
    @Path("/gradebooks/options")
    public GradeDtos.Options options() {
        AppUser me = currentUser.get();
        List<GradeDtos.Option> rooms = io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().call(() ->
                ClassroomMember.ofUser(me.id).stream().filter(m -> m.role == ClassRole.TEACHER)
                        .map(m -> Classroom.<Classroom>findById(m.id.classroomId))
                        .map(c -> new GradeDtos.Option(c.id, c.name))
                        .sorted(java.util.Comparator.comparing(GradeDtos.Option::name)).toList());
        List<GradeDtos.Option> subjects = List.of();
        if (io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().call(() -> credentials.exists(me.id))) {
            try {
                var meta = timetable.meta(me.id);
                subjects = meta.subjects().stream().map(s -> new GradeDtos.Option(null, s.code() + ", " + s.name())).toList();
                return new GradeDtos.Options(rooms, subjects, meta.subjects().stream().map(s -> s.code()).toList());
            } catch (RuntimeException ignored) {
                // ohne Untis: Fach frei eingeben
            }
        }
        return new GradeDtos.Options(rooms, subjects, List.of());
    }

    @POST
    @Path("/gradebooks")
    @Transactional
    public GradebookView create(GradeDtos.CreateRequest req) {
        return grades.view(grades.create(currentUser.get(), req));
    }

    @GET
    @Path("/gradebooks/{id}")
    @Transactional
    public GradebookView get(@PathParam("id") Long id) {
        return grades.view(grades.own(id, currentUser.get()));
    }

    @PUT
    @Path("/gradebooks/{id}")
    @Transactional
    public GradebookView settings(@PathParam("id") Long id, GradeDtos.SettingsRequest req) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.settings(g, req);
        return grades.view(g);
    }

    @DELETE
    @Path("/gradebooks/{id}")
    @Transactional
    public Response delete(@PathParam("id") Long id) {
        grades.own(id, currentUser.get()).delete();
        return Response.noContent().build();
    }

    @POST
    @Path("/gradebooks/{id}/categories")
    @Transactional
    public GradebookView addCategory(@PathParam("id") Long id, GradeDtos.CategoryRequest req) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.saveCategory(g, null, req);
        return grades.view(g);
    }

    @PUT
    @Path("/gradebooks/{id}/categories/{cid}")
    @Transactional
    public GradebookView updateCategory(@PathParam("id") Long id, @PathParam("cid") Long cid, GradeDtos.CategoryRequest req) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.saveCategory(g, cid, req);
        return grades.view(g);
    }

    @DELETE
    @Path("/gradebooks/{id}/categories/{cid}")
    @Transactional
    public GradebookView deleteCategory(@PathParam("id") Long id, @PathParam("cid") Long cid) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.deleteCategory(g, cid);
        return grades.view(g);
    }

    @POST
    @Path("/gradebooks/{id}/columns")
    @Transactional
    public GradebookView addColumn(@PathParam("id") Long id, GradeDtos.ColumnRequest req) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.saveColumn(g, null, req);
        return grades.view(g);
    }

    @PUT
    @Path("/gradebooks/{id}/columns/{colId}")
    @Transactional
    public GradebookView updateColumn(@PathParam("id") Long id, @PathParam("colId") Long colId, GradeDtos.ColumnRequest req) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.saveColumn(g, colId, req);
        return grades.view(g);
    }

    @DELETE
    @Path("/gradebooks/{id}/columns/{colId}")
    @Transactional
    public GradebookView deleteColumn(@PathParam("id") Long id, @PathParam("colId") Long colId) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.deleteColumn(g, colId);
        return grades.view(g);
    }

    /** Noten eintragen (auch mehrere auf einmal). Leere Einträge werden gelöscht. */
    @PUT
    @Path("/gradebooks/{id}/entries")
    @Transactional
    public GradebookView entries(@PathParam("id") Long id, List<GradeDtos.EntryRequest> list) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.saveEntries(g, list);
        return grades.view(g);
    }

    @PUT
    @Path("/gradebooks/{id}/final/{studentId}")
    @Transactional
    public GradebookView finalGrade(@PathParam("id") Long id, @PathParam("studentId") Long studentId, GradeDtos.FinalRequest req) {
        Gradebook g = grades.own(id, currentUser.get());
        grades.saveFinal(g, studentId, req);
        return grades.view(g);
    }

    @GET
    @Path("/gradebooks/{id}/events")
    @Transactional
    public List<GradeDtos.EventOption> events(@PathParam("id") Long id) {
        return grades.events(grades.own(id, currentUser.get()));
    }

    @GET
    @Path("/gradebooks/{id}/export.csv")
    @Produces("text/csv; charset=utf-8")
    @Transactional
    public Response export(@PathParam("id") Long id) {
        Gradebook g = grades.own(id, currentUser.get());
        String name = (g.title.replaceAll("[^\\p{L}\\p{N} _-]", "").strip() + ".csv");
        return Response.ok(grades.csv(g))
                .header("Content-Disposition", "attachment; filename=\"noten.csv\"; filename*=UTF-8''"
                        + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20"))
                .build();
    }

    // ── Schüler:innen ─────────────────────────────────────────

    /** Eigene Noten aus allen Notenbüchern (nur freigegebene Leistungen). */
    @GET
    @Path("/grades/me")
    @Transactional
    public List<GradeDtos.MyGradebook> mine() {
        return grades.mine(currentUser.get());
    }
}
