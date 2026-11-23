package at.schoolhub.timetable;

import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.timetable.TimetableDtos.RefreshResponse;
import at.schoolhub.timetable.TimetableDtos.TimetableMeta;
import at.schoolhub.timetable.TimetableDtos.TimetableResponse;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

@Path("/api/timetable")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class TimetableResource {

    @Inject
    TimetableService service;
    @Inject
    CurrentUser currentUser;
    @Inject
    TimeProvider time;

    /** Stunden im Zeitraum (Standard: aktuelle Woche Mo–So). Datumsformat {@code yyyy-MM-dd}. */
    @GET
    public TimetableResponse timetable(@QueryParam("from") String from, @QueryParam("to") String to) {
        LocalDate start = from != null ? parse(from) : TimetableService.mondayOf(time.today());
        LocalDate end = to != null ? parse(to) : start.plusDays(6);
        return service.timetable(currentUser.id(), start, end);
    }

    /** Plan einer Klasse, Lehrkraft oder eines Raums: {@code ?type=klasse|lehrer|raum&name=4BHITM&from=…&to=…}. */
    @GET
    @Path("/element")
    public TimetableResponse element(@QueryParam("type") String type, @QueryParam("name") String name,
                                     @QueryParam("from") String from, @QueryParam("to") String to) {
        LocalDate start = from != null ? parse(from) : TimetableService.mondayOf(time.today());
        LocalDate end = to != null ? parse(to) : start.plusDays(6);
        return service.element(currentUser.id(), type, name, start, end);
    }

    @GET
    @Path("/meta")
    public TimetableMeta meta() {
        return service.meta(currentUser.id());
    }

    @POST
    @Path("/refresh")
    public RefreshResponse refresh(@QueryParam("date") String date) {
        return service.refresh(currentUser.id(), date != null ? parse(date) : time.today());
    }

    private static LocalDate parse(String s) {
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("DATE", "Ungültiges Datum: " + s + " (erwartet yyyy-MM-dd)");
        }
    }
}
