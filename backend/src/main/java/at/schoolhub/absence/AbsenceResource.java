package at.schoolhub.absence;

import at.schoolhub.absence.AbsenceDtos.AbsenceDto;
import at.schoolhub.absence.AbsenceDtos.AbsenceResponse;
import at.schoolhub.common.ApiException;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.CurrentUser;
import at.schoolhub.user.Role;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.List;

@Path("/api/absences")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class AbsenceResource {

    @Inject
    AbsenceService service;
    @Inject
    CurrentUser currentUser;
    @Inject
    AbsenceStats stats;

    /** Alle Abwesenheiten des laufenden Schuljahres mit Fristen. */
    @GET
    public AbsenceResponse list() {
        return service.list(currentUser.get());
    }

    /** Fehlstunden-Ampel: versäumte Stunden je Fach im laufenden Semester. */
    @GET
    @Path("/stats")
    public AbsenceStats.Stats stats() {
        return stats.stats(currentUser.get());
    }

    /** Offene und überfällige Entschuldigungen (für die Startseite). */
    @GET
    @Path("/reminders")
    public List<AbsenceDto> reminders() {
        return service.reminders(currentUser.get());
    }

    /** "Ich habe die Entschuldigung abgegeben" – blendet die Erinnerung aus, bis Untis sie verbucht. */
    @POST
    @Path("/{id}/handed-in")
    @Transactional
    public Response handedIn(@PathParam("id") Long id) {
        AppUser me = requireStudent();
        HandedIn.Key key = new HandedIn.Key(me.id, id);
        if (HandedIn.findById(key) == null) {
            HandedIn h = new HandedIn();
            h.id = key;
            h.handedInAt = Instant.now();
            h.persist();
        }
        return Response.noContent().build();
    }

    @DELETE
    @Path("/{id}/handed-in")
    @Transactional
    public Response undo(@PathParam("id") Long id) {
        AppUser me = requireStudent();
        HandedIn.deleteById(new HandedIn.Key(me.id, id));
        return Response.noContent().build();
    }

    private AppUser requireStudent() {
        AppUser me = currentUser.get();
        if (me.role != Role.SCHUELER) {
            throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", "Nur für Schülerkonten.");
        }
        return me;
    }
}
