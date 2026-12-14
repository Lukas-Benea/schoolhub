package at.schoolhub.rooms;

import at.schoolhub.common.ApiException;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.untis.UntisModels.*;
import java.time.Instant;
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
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/** Freie Räume finden: welche Räume sind an einem Tag in welcher Einheit frei? */
@Path("/api/rooms")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class RoomResource {

    private static final TypeReference<RoomSchedule> USAGE = new TypeReference<>() {};

    public record RoomDay(String code, String name, boolean known, List<RoomInterval> intervals,
                          List<String> busyUnits, List<String> freeUnits) {}

    public record RoomsResponse(LocalDate date, List<TimeUnit> timegrid, List<RoomDay> rooms,
                                Instant fetchedAt, boolean stale, String zone, String source) {}

    @Inject
    UntisGatewaySelector untis;
    @Inject
    UntisCache cache;
    @Inject
    UntisCredentialService credentials;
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
        UntisCache.Cached<RoomSchedule> snapshot;
        try {
            snapshot = cache.get(me, "room-intervals:" + day, cache.timetableTtl(), USAGE,
                    () -> untis.get().roomUsage(login, day));
        } catch (UntisException e) {
            if (e.kind() == UntisException.Kind.NO_RIGHT) {
                throw new ApiException(Response.Status.FORBIDDEN, "NO_RIGHT",
                        "Dein Untis-Konto darf keine Raumpläne sehen. Frag deine Schule, ob das freigeschaltet werden kann.");
            }
            throw e;
        }
        RoomSchedule schedule = snapshot.value();
        List<RoomDay> rooms = new ArrayList<>();
        for (RoomPlan plan : schedule.rooms()) {
            boolean known = plan.known() && !snapshot.stale();
            List<String> busy = new ArrayList<>();
            List<String> free = new ArrayList<>();
            if (known) {
                for (TimeUnit unit : schedule.timegrid()) {
                    boolean used = plan.intervals().stream().anyMatch(i -> i.overlaps(unit.start(), unit.end()));
                    (used ? busy : free).add(unit.name());
                }
            }
            rooms.add(new RoomDay(plan.code(), plan.name(), known, known ? plan.intervals() : List.of(), busy, free));
        }
        return new RoomsResponse(day, schedule.timegrid(), rooms, snapshot.fetchedAt(), snapshot.stale(),
                time.zone().getId(), untis.get().sourceName());
    }
}
