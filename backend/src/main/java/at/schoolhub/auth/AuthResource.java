package at.schoolhub.auth;

import at.schoolhub.auth.AuthDtos.AuthConfig;
import at.schoolhub.auth.AuthDtos.DemoLoginRequest;
import at.schoolhub.auth.AuthDtos.DemoPersona;
import at.schoolhub.auth.AuthDtos.LocalLoginRequest;
import at.schoolhub.auth.AuthDtos.LoginResponse;
import at.schoolhub.auth.AuthDtos.UntisLoginRequest;
import at.schoolhub.auth.AuthDtos.UserDto;
import at.schoolhub.common.AppConfig;
import at.schoolhub.untis.UntisGatewaySelector;
import at.schoolhub.untis.mock.MockSchool;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;

import java.util.List;

@Path("/api/auth")
public class AuthResource {

    @Inject
    AuthService auth;
    @Inject
    CurrentUser currentUser;
    @Inject
    UntisGatewaySelector untis;
    @Inject
    AppConfig config;

    @GET
    @Path("/config")
    @PermitAll
    public AuthConfig config() {
        boolean mock = untis.isMock();
        List<DemoPersona> personas = mock ? List.of(
                new DemoPersona("schueler", "Mia Gruber", "Schülerin der 4BHITM", "SCHUELER"),
                new DemoPersona("lehrer", "Thomas Huber", "Lehrer für POS und ITP", "LEHRER"),
                new DemoPersona("admin", "Administrator", "Systemverwaltung", "ADMIN")) : List.of();
        return new AuthConfig(mock,
                mock ? MockSchool.SCHOOL_NAME : config.untis().school().orElse(""),
                mock ? "mock" : config.untis().server().orElse(""),
                mock ? MockSchool.SCHOOL_KEY : config.untis().school().orElse(""),
                List.of("PASSWORD", "SECRET"),
                personas,
                mock ? MockSchool.DEMO_OTP_SECRET : null);
    }

    @POST
    @Path("/login/untis")
    @PermitAll
    public LoginResponse loginUntis(@Valid UntisLoginRequest req) {
        return auth.loginWithUntis(req);
    }

    @POST
    @Path("/login/local")
    @PermitAll
    public LoginResponse loginLocal(@Valid LocalLoginRequest req) {
        return auth.loginLocal(req.username(), req.password());
    }

    @POST
    @Path("/login/demo")
    @PermitAll
    public LoginResponse loginDemo(@Valid DemoLoginRequest req) {
        return auth.loginDemo(req.persona());
    }

    @GET
    @Path("/me")
    @RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
    public UserDto me() {
        return auth.me(currentUser.get());
    }

    /** JWTs sind zustandslos – der Client verwirft das Token. Untis-Sitzungen werden nach jedem Abruf geschlossen. */
    @POST
    @Path("/logout")
    @RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
    public Response logout() {
        return Response.noContent().build();
    }
}
