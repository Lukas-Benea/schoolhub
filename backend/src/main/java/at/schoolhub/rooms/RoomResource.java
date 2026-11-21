package at.schoolhub.rooms;

import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.timetable.TimetableDtos.MetaUnit;
import at.schoolhub.timetable.TimetableService;
import at.schoolhub.untis.UntisCache;
import at.schoolhub.untis.UntisCredentialService;
import at.schoolhub.untis.UntisException;
import at.schoolhub.untis.UntisGatewaySelector;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.user.CurrentUser;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Freie Räume finden: welche Räume sind an einem Tag in welcher Einheit frei? */
@Path("/api/rooms")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class RoomResource {

    private static final TypeReference<Map<String, List<LocalTime>>> USAGE = new TypeReference<>() {
    };

    public record RoomDay(String code, String name, List<String> busyUnits, List<String> freeUnits) {
    }

    public record RoomsResponse(LocalDate date, List<MetaUnit> timegrid, List<RoomDay> rooms) {
    }

    @Inject
    UntisGatewaySelector untis;
    @Inject
    UntisCache cache;
    @Inject
    UntisCredentialService credentials;
    @Inject
    TimetableService timetable;
    @Inject
    CurrentUser currentUser;
    @Inject
    TimeProvider time;

    @GET
    @Path("/free")
    public RoomsResponse free(@QueryParam("date") String date) {
        LocalDate day;
        try {
            day = date == null ? time.today() : LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("DATE", "Ungültiges Datum.");
        }
        Long me = currentUser.id();
        UntisLogin login = credentials.load(me);
        var meta = timetable.meta(me);
        Map<String, List<LocalTime>> usage;
        try {
            usage = cache.get(me, "rooms:" + day, cache.timetableTtl(), USAGE, () -> untis.get().roomUsage(login, day)).value();
        } catch (UntisException e) {
            if (e.kind() == UntisException.Kind.NO_RIGHT) {
                throw new ApiException(Response.Status.FORBIDDEN, "NO_RIGHT",
                        "Dein Untis-Konto darf keine Raumpläne sehen. Frag deine Schule, ob das freigeschaltet werden kann.");
            }
            throw e;
        }
        Map<String, String> names = new java.util.HashMap<>();
        meta.rooms().forEach(r -> names.put(r.code(), r.name()));
        List<RoomDay> rooms = new ArrayList<>();
        for (var e : usage.entrySet()) {
            List<String> busy = new ArrayList<>();
            List<String> free = new ArrayList<>();
            for (MetaUnit u : meta.timegrid()) {
                boolean used = e.getValue().stream().anyMatch(t -> !t.isBefore(u.start()) && t.isBefore(u.end()));
                (used ? busy : free).add(u.name());
            }
            rooms.add(new RoomDay(e.getKey(), names.getOrDefault(e.getKey(), e.getKey()), busy, free));
        }
        return new RoomsResponse(day, meta.timegrid(), rooms);
    }
}
