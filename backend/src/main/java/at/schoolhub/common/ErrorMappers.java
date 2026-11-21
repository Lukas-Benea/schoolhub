package at.schoolhub.common;

import at.schoolhub.untis.UntisException;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/** Einheitliches Fehlerformat: {@code { "code": "...", "message": "..." }}. */
public class ErrorMappers {

    private static final Logger LOG = Logger.getLogger(ErrorMappers.class);

    public record ErrorBody(String code, String message) {
    }

    @ServerExceptionMapper
    public Response api(ApiException e) {
        return Response.status(e.status()).entity(new ErrorBody(e.code(), e.getMessage())).build();
    }

    @ServerExceptionMapper
    public Response untis(UntisException e) {
        LOG.warnf("Untis-Fehler %s: %s", e.code(), e.getMessage());
        Response.Status status = switch (e.kind()) {
            case BAD_CREDENTIALS -> Response.Status.UNAUTHORIZED;
            case NOT_CONFIGURED -> Response.Status.SERVICE_UNAVAILABLE;
            default -> Response.Status.BAD_GATEWAY;
        };
        return Response.status(status).entity(new ErrorBody("UNTIS_" + e.kind().name(), e.getMessage())).build();
    }

    @ServerExceptionMapper
    public Response validation(ConstraintViolationException e) {
        String msg = e.getConstraintViolations().stream()
                .map(v -> v.getMessage())
                .findFirst().orElse("Ungültige Eingabe");
        return Response.status(Response.Status.BAD_REQUEST).entity(new ErrorBody("VALIDATION", msg)).build();
    }
}
