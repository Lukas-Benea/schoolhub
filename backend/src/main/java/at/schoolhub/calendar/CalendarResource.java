package at.schoolhub.calendar;

import at.schoolhub.calendar.CalendarDtos.CalendarResponse;
import at.schoolhub.calendar.CalendarDtos.EventDto;
import at.schoolhub.calendar.CalendarDtos.EventInput;
import at.schoolhub.calendar.CalendarDtos.Options;
import at.schoolhub.calendar.CalendarDtos.ReminderInput;
import at.schoolhub.calendar.CalendarDtos.UpcomingDto;
import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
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
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

@Path("/api/calendar")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class CalendarResource {

    @Inject
    CalendarService calendar;
    @Inject
    CurrentUser currentUser;
    @Inject
    TimeProvider time;

    /** Termine im Zeitraum (Standard: aktueller Monat). Enthält auch Prüfungen aus Untis. */
    @GET
    public CalendarResponse events(@QueryParam("from") String from, @QueryParam("to") String to) {
        LocalDate start = from != null ? parse(from) : time.today().withDayOfMonth(1);
        LocalDate end = to != null ? parse(to) : start.with(TemporalAdjusters.lastDayOfMonth());
        return calendar.events(currentUser.get(), start, end);
    }

    /** Kommende Termine (Standard 21 Tage) mit "in X Tagen" und Erinnerungs-Hinweis. */
    @GET
    @Path("/upcoming")
    public List<UpcomingDto> upcoming(@QueryParam("days") Integer days) {
        return calendar.upcoming(currentUser.get(), days == null ? 21 : Math.min(Math.max(days, 1), 60));
    }

    /** Auswahl für das Formular: Klassen, in denen ich eintragen darf, Fächer, Arten, Standard-Erinnerungen. */
    @GET
    @Path("/options")
    public Options options() {
        return calendar.options(currentUser.get());
    }

    @POST
    @Path("/events")
    @Transactional
    public Response create(EventInput in) {
        AppUser me = currentUser.get();
        CalendarEvent e = calendar.create(me, in);
        return Response.status(Response.Status.CREATED).entity(calendar.dto(e, me)).build();
    }

    @PUT
    @Path("/events/{id}")
    @Transactional
    public EventDto update(@PathParam("id") Long id, EventInput in) {
        AppUser me = currentUser.get();
        return calendar.dto(calendar.update(me, id, in), me);
    }

    @DELETE
    @Path("/events/{id}")
    @Transactional
    public Response delete(@PathParam("id") Long id) {
        calendar.delete(currentUser.get(), id);
        return Response.noContent().build();
    }

    /** Eigene Erinnerungen für einen Termin; {@code {"days": null}} setzt auf Standard zurück. */
    @PUT
    @Path("/events/{id}/reminders")
    @Transactional
    public EventDto reminders(@PathParam("id") Long id, ReminderInput in) {
        AppUser me = currentUser.get();
        calendar.setReminders(me, id, in == null ? null : in.days());
        return calendar.dto(CalendarEvent.findById(id), me);
    }

    private static LocalDate parse(String s) {
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("DATE", "Ungültiges Datum: " + s + " (erwartet yyyy-MM-dd)");
        }
    }
}
