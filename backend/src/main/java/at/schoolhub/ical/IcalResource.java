package at.schoolhub.ical;

import at.schoolhub.calendar.CalendarDtos.EventDto;
import at.schoolhub.calendar.CalendarService;
import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.timetable.LessonStatus;
import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableService;
import at.schoolhub.untis.UntisCredentialService;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.CurrentUser;
import at.schoolhub.user.Role;
import at.schoolhub.user.UserSettings;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Map;

/**
 * iCal-Export: ein geheimer Abo-Link, den Kalender-Apps (Apple, Google, Outlook) regelmäßig abrufen.
 * Enthält Stundenplan (eine Woche zurück, vier Wochen voraus), Prüfungen, Termine und Moodle-Fristen.
 * Der Link braucht keine Anmeldung – wer ihn kennt, sieht den Kalender. Er kann jederzeit neu erzeugt werden.
 */
@Path("/api/ical")
public class IcalResource {

    private static final Logger LOG = Logger.getLogger(IcalResource.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Link(String url, String webcal) {
    }

    @Inject
    CurrentUser currentUser;
    @Inject
    CalendarService calendar;
    @Inject
    TimetableService timetable;
    @Inject
    UntisCredentialService credentials;
    @Inject
    TimeProvider time;

    @GET
    @RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
    public Map<String, Link> get(@Context HttpHeaders headers) {
        String token = QuarkusTransaction.requiringNew().call(() -> UserSettings.forUser(currentUser.id()).icalToken);
        return token == null ? Map.of() : Map.of("link", link(headers, token));
    }

    /** Neuen Link erzeugen (der alte funktioniert danach nicht mehr). */
    @POST
    @RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
    public Map<String, Link> create(@Context HttpHeaders headers) {
        byte[] raw = new byte[24];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Long me = currentUser.id();
        QuarkusTransaction.requiringNew().run(() -> {
            UserSettings s = UserSettings.forUser(me);
            s.icalToken = token;
            s.persist();
        });
        return Map.of("link", link(headers, token));
    }

    @DELETE
    @RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
    public Response delete() {
        Long me = currentUser.id();
        QuarkusTransaction.requiringNew().run(() -> {
            UserSettings s = UserSettings.forUser(me);
            s.icalToken = null;
            s.persist();
        });
        return Response.noContent().build();
    }

    @GET
    @Path("/feed/{token}.ics")
    @PermitAll
    public Response feed(@PathParam("token") String token) {
        if (token == null || !token.matches("^[A-Za-z0-9_-]{20,64}$")) throw ApiException.notFound("Kalender nicht gefunden.");
        AppUser user = QuarkusTransaction.requiringNew().call(() -> {
            UserSettings s = UserSettings.<UserSettings>find("icalToken", token).firstResult();
            return s == null ? null : AppUser.<AppUser>findById(s.userId);
        });
        if (user == null) throw ApiException.notFound("Kalender nicht gefunden.");

        LocalDate today = time.today();
        IcalWriter ics = new IcalWriter("SchoolHub – " + user.displayName, time.now());
        try {
            if (user.role != Role.ADMIN && QuarkusTransaction.requiringNew().call(() -> credentials.exists(user.id))) {
                for (Lesson l : timetable.timetable(user.id, today.minusDays(7), today.plusDays(28)).lessons()) {
                    String summary = l.subject().code() + (l.status() == LessonStatus.CANCELLED ? " (Entfall)"
                            : l.status() == LessonStatus.SUBSTITUTION ? " (Vertretung)" : "");
                    String location = String.join(", ", l.rooms().stream().map(r -> r.code()).toList());
                    String desc = l.subject().name() + "\n" + String.join(", ", l.teachers().stream().map(t -> t.name()).toList())
                            + (l.substText() != null ? "\n" + l.substText() : "") + (l.info() != null ? "\n" + l.info() : "")
                            + (l.note() != null ? "\nNotiz: " + l.note() : "");
                    ics.timed("lesson-" + l.key(), summary, location, desc, l.date(), l.start(), l.end(), time.zone(),
                            l.status() == LessonStatus.CANCELLED);
                }
            }
            var events = new java.util.ArrayList<>(calendar.events(user, today.minusDays(30), today.plusDays(30)).events());
            events.addAll(calendar.events(user, today.plusDays(31), today.plusDays(90)).events());
            for (EventDto e : events) {
                String summary = (e.source().equals("MOODLE") ? "Abgabe: " : e.kind().equals("TERMIN") ? "" : e.kindLabel() + ": ") + e.title();
                String desc = (e.description() != null ? e.description() + "\n" : "") + (e.classroomName() != null ? e.classroomName() : "");
                if (e.startTime() != null) {
                    var end = e.endTime() != null ? e.endTime() : e.startTime().plusMinutes(e.source().equals("MOODLE") ? 1 : 50);
                    ics.timed(e.key(), summary, null, desc, e.date(), e.startTime(), end, time.zone(), false);
                } else {
                    ics.allDay(e.key(), summary, desc, e.date());
                }
            }
        } catch (RuntimeException ex) {
            LOG.warnf("iCal für %d unvollständig: %s", user.id, ex.getMessage());
        }
        return Response.ok(ics.build(), "text/calendar; charset=utf-8")
                .header("Content-Disposition", "inline; filename=\"schoolhub.ics\"")
                .header("Cache-Control", "private, max-age=900")
                .build();
    }

    private static Link link(HttpHeaders headers, String token) {
        String host = headers.getHeaderString("X-Forwarded-Host");
        if (host == null) host = headers.getHeaderString("Host");
        String proto = headers.getHeaderString("X-Forwarded-Proto");
        if (proto == null) proto = "http";
        String url = proto + "://" + host + "/api/ical/feed/" + token + ".ics";
        return new Link(url, url.replaceFirst("^https?://", "webcal://"));
    }
}
