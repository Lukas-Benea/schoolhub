package at.schoolhub.auth;

import at.schoolhub.auth.AuthDtos.LoginResponse;
import at.schoolhub.auth.AuthDtos.UntisLoginRequest;
import at.schoolhub.auth.AuthDtos.UserDto;
import at.schoolhub.classroom.ClassroomSync;
import at.schoolhub.common.ApiException;
import at.schoolhub.common.AppConfig;
import at.schoolhub.untis.UntisCredentialService;
import at.schoolhub.untis.UntisGatewaySelector;
import at.schoolhub.untis.UntisModels.LoginType;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.untis.UntisModels.UntisSession;
import at.schoolhub.untis.mock.MockSchool;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.AuthSource;
import at.schoolhub.user.Role;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;

@ApplicationScoped
public class AuthService {

    @Inject
    AppConfig config;
    @Inject
    UntisGatewaySelector untis;
    @Inject
    UntisCredentialService credentials;
    @Inject
    TokenService tokens;
    @Inject
    ClassroomSync classroomSync;

    /** Meldet sich bei Untis an; legt den Benutzer beim ersten Mal an und speichert die Zugangsdaten verschlüsselt. */
    public LoginResponse loginWithUntis(UntisLoginRequest req) {
        String server = firstNonBlank(req.server(), config.untis().server().orElse(null), untis.isMock() ? "mock" : null);
        String school = firstNonBlank(req.school(), config.untis().school().orElse(null), untis.isMock() ? MockSchool.SCHOOL_KEY : null);
        if (server == null || school == null) {
            throw ApiException.badRequest("UNTIS_CONFIG", "Untis-Server und Schule fehlen (UNTIS_SERVER / UNTIS_SCHOOL in der .env).");
        }
        if (untis.isMock()) {
            school = MockSchool.SCHOOL_KEY; // im Mock-Modus gibt es nur die Demo-Schule
        }
        String secret = req.type() == LoginType.SECRET ? req.secret().replace(" ", "") : req.secret();
        UntisLogin login = new UntisLogin(server, school, req.username().trim(), secret, req.type());

        UntisSession session = untis.get().authenticate(login); // wirft bei falschen Daten
        final String finalSchool = school;

        AppUser user = QuarkusTransaction.requiringNew().call(() -> {
            AppUser u = AppUser.find(AuthSource.UNTIS, finalSchool, login.username()).orElseGet(AppUser::new);
            u.authSource = AuthSource.UNTIS;
            u.school = finalSchool;
            u.username = login.username();
            if (session.displayName() != null && !session.displayName().isBlank()) {
                u.displayName = session.displayName();
            } else if (u.displayName == null) {
                u.displayName = login.username();
            }
            u.role = Role.fromUntisPersonType(session.personType());
            u.untisPersonId = session.personId();
            u.untisPersonType = session.personType();
            if (session.klasseName() != null) u.klasse = session.klasseName();
            u.lastLoginAt = Instant.now();
            u.persist();
            return u;
        });
        credentials.save(user, login);
        classroomSync.afterLogin(user);
        return response(user, true);
    }

    public LoginResponse loginLocal(String username, String password) {
        AppUser user = QuarkusTransaction.requiringNew().call(() -> {
            AppUser u = AppUser.find(AuthSource.LOCAL, "", username.trim()).orElse(null);
            if (u == null || !PasswordHasher.matches(password, u.passwordHash)) {
                return null;
            }
            u.lastLoginAt = Instant.now();
            return u;
        });
        if (user == null) {
            throw ApiException.unauthorized("BAD_CREDENTIALS", "Benutzername oder Passwort ist falsch.");
        }
        return response(user, false);
    }

    /** Ein-Klick-Login für Vorführungen – nur im Mock-Modus. */
    public LoginResponse loginDemo(String persona) {
        if (!untis.isMock()) {
            throw new ApiException(jakarta.ws.rs.core.Response.Status.FORBIDDEN, "DEMO_DISABLED",
                    "Demo-Konten gibt es nur im Mock-Modus.");
        }
        if ("admin".equalsIgnoreCase(persona)) {
            return loginLocal(config.admin().username(), config.admin().password().orElse(""));
        }
        MockSchool.Person p = MockSchool.person(persona)
                .orElseThrow(() -> ApiException.badRequest("UNKNOWN_PERSONA", "Unbekanntes Demo-Konto: " + persona));
        return loginWithUntis(new UntisLoginRequest(null, null, p.username(), MockSchool.DEMO_PASSWORD, LoginType.PASSWORD));
    }

    public UserDto me(AppUser user) {
        return UserDto.of(user, credentials.exists(user.id));
    }

    private LoginResponse response(AppUser user, boolean untisConnected) {
        TokenService.IssuedToken t = tokens.issue(user);
        return new LoginResponse(t.token(), t.expiresAt(), UserDto.of(user, untisConnected));
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return null;
    }
}
