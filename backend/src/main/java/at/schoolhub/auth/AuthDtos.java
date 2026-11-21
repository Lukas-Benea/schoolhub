package at.schoolhub.auth;

import at.schoolhub.untis.UntisModels.LoginType;
import at.schoolhub.user.AppUser;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

public final class AuthDtos {

    private AuthDtos() {
    }

    /** Untis-Login: {@code secret} ist das Passwort (PASSWORD) oder das Untis-Secret (SECRET). */
    public record UntisLoginRequest(
            String server,
            String school,
            @NotBlank(message = "Benutzername fehlt") String username,
            @NotBlank(message = "Passwort bzw. Secret fehlt") String secret,
            @NotNull(message = "Login-Art fehlt") LoginType type) {
    }

    public record LocalLoginRequest(
            @NotBlank(message = "Benutzername fehlt") String username,
            @NotBlank(message = "Passwort fehlt") String password) {
    }

    public record DemoLoginRequest(@NotBlank(message = "Persona fehlt") String persona) {
    }

    public record UserDto(Long id, String username, String displayName, String role, String klasse,
                          String school, String authSource, boolean untisConnected) {
        public static UserDto of(AppUser u, boolean untisConnected) {
            return new UserDto(u.id, u.username, u.displayName, u.role.name(), u.klasse, u.school,
                    u.authSource.name(), untisConnected);
        }
    }

    public record LoginResponse(String token, Instant expiresAt, UserDto user) {
    }

    public record DemoPersona(String key, String label, String description, String role) {
    }

    public record AuthConfig(boolean mockMode, String schoolName, String server, String school,
                             List<String> loginTypes, List<DemoPersona> demoPersonas, String demoSecret) {
    }
}
