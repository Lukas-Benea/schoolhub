package at.schoolhub.admin;

import at.schoolhub.common.AppConfig;
import at.schoolhub.untis.UntisCache;
import at.schoolhub.untis.UntisCacheEntry;
import at.schoolhub.untis.UntisGatewaySelector;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import java.time.Instant;
import java.util.Map;

@Path("/api/admin")
@RolesAllowed("ADMIN")
public class AdminResource {

    public record Status(String untisMode, String untisServer, String untisSchool, long cacheMinutes,
                         long users, Map<String, Long> usersByRole, long cacheEntries, Instant lastUntisFetch) {
    }

    @Inject
    AppConfig config;
    @Inject
    UntisGatewaySelector untis;
    @Inject
    UntisCache cache;

    @GET
    @Path("/status")
    @Transactional
    public Status status() {
        Instant last = UntisCacheEntry.<UntisCacheEntry>find("order by fetchedAt desc").firstResultOptional()
                .map(e -> e.fetchedAt).orElse(null);
        return new Status(
                untis.isMock() ? "mock" : "real",
                untis.isMock() ? "–" : config.untis().server().orElse("(nicht gesetzt)"),
                untis.isMock() ? "htl-demo" : config.untis().school().orElse("(nicht gesetzt)"),
                cache.timetableTtl().toMinutes(),
                AppUser.count(),
                Map.of(
                        Role.SCHUELER.name(), AppUser.count("role", Role.SCHUELER),
                        Role.LEHRER.name(), AppUser.count("role", Role.LEHRER),
                        Role.ADMIN.name(), AppUser.count("role", Role.ADMIN)),
                UntisCacheEntry.count(),
                last);
    }
}
