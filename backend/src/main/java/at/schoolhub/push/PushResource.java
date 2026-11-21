package at.schoolhub.push;

import at.schoolhub.common.ApiException;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;

@Path("/api/push")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class PushResource {

    public record Config(boolean enabled, String publicKey, long devices) {
    }

    public record Keys(String p256dh, String auth) {
    }

    /** Format von {@code PushSubscription.toJSON()} im Browser. */
    public record SubscriptionDto(String endpoint, Keys keys, String userAgent) {
    }

    public record EndpointDto(String endpoint) {
    }

    @Inject
    VapidKeys keys;
    @Inject
    PushSender sender;
    @Inject
    PushService push;
    @Inject
    CurrentUser currentUser;

    @GET
    @Path("/config")
    @Transactional
    public Config config() {
        return new Config(keys.enabled(), keys.enabled() ? keys.publicKey() : null,
                PushSubscription.count("userId", currentUser.id()));
    }

    @POST
    @Path("/subscriptions")
    @Transactional
    public Response subscribe(SubscriptionDto dto) {
        if (!keys.enabled()) throw new ApiException(Response.Status.SERVICE_UNAVAILABLE, "PUSH_DISABLED", "Push ist auf diesem Server nicht eingerichtet.");
        if (dto == null || dto.endpoint() == null || dto.keys() == null || dto.keys().p256dh() == null || dto.keys().auth() == null) {
            throw ApiException.badRequest("SUBSCRIPTION", "Unvollständige Push-Anmeldung.");
        }
        if (!sender.allowed(dto.endpoint())) throw ApiException.badRequest("ENDPOINT", "Dieser Push-Dienst wird nicht unterstützt.");
        try {
            EcKeys.decodePublic(EcKeys.b64(dto.keys().p256dh()));
            if (EcKeys.b64(dto.keys().auth()).length != 16) throw new IllegalArgumentException("auth");
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("SUBSCRIPTION", "Ungültige Schlüssel in der Push-Anmeldung.");
        }
        Long me = currentUser.id();
        PushSubscription s = PushSubscription.<PushSubscription>find("endpoint", dto.endpoint()).firstResultOptional()
                .orElseGet(PushSubscription::new);
        s.userId = me; // ein Gerät gehört immer der zuletzt angemeldeten Person
        s.endpoint = dto.endpoint();
        s.p256dh = dto.keys().p256dh();
        s.auth = dto.keys().auth();
        s.userAgent = dto.userAgent() == null ? null : dto.userAgent().substring(0, Math.min(200, dto.userAgent().length()));
        s.failureCount = 0;
        s.persist();
        return Response.noContent().build();
    }

    @POST
    @Path("/unsubscribe")
    @Transactional
    public Response unsubscribe(EndpointDto dto) {
        if (dto != null && dto.endpoint() != null) {
            PushSubscription.delete("endpoint = ?1 and userId = ?2", dto.endpoint(), currentUser.id());
        }
        return Response.noContent().build();
    }

    /** Testnachricht an alle eigenen Geräte. */
    @POST
    @Path("/test")
    public PushService.SendResult test() {
        return push.send(currentUser.id(), new PushService.Notification("SchoolHub", "Push funktioniert. So sehen deine Erinnerungen aus.",
                "/einstellungen", "test", true, 300));
    }
}
