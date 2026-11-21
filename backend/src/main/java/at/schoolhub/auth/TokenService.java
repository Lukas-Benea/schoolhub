package at.schoolhub.auth;

import at.schoolhub.common.AppConfig;
import at.schoolhub.user.AppUser;
import io.smallrye.jwt.build.Jwt;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import io.smallrye.jwt.algorithm.SignatureAlgorithm;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;

/** Stellt JWTs (HS256) aus. Die Rolle steht im {@code groups}-Claim und wird von {@code @RolesAllowed} geprüft. */
@ApplicationScoped
public class TokenService {

    @Inject
    AppConfig config;


    public record IssuedToken(String token, Instant expiresAt) {
    }

    public IssuedToken issue(AppUser user) {
        SecretKey key = signingKey();
        Duration lifetime = Duration.ofHours(config.jwt().lifetimeHours());
        Instant expiresAt = Instant.now().plus(lifetime);
        String token = Jwt.issuer(config.jwt().issuer())
                .subject(String.valueOf(user.id))
                .upn(user.username)
                .groups(Set.of(user.role.name()))
                .claim("name", user.displayName)
                .expiresAt(expiresAt)
                .jws().algorithm(SignatureAlgorithm.HS256).sign(key);
        return new IssuedToken(token, expiresAt);
    }

    private SecretKey signingKey() {
        byte[] raw;
        try {
            raw = Base64.getUrlDecoder().decode(config.jwt().secret().orElse("").trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("JWT_SECRET muss Base64URL-kodiert sein (siehe .env.example).", e);
        }
        if (raw.length < 32) {
            throw new IllegalStateException("JWT_SECRET muss mindestens 32 Byte lang sein (siehe .env.example).");
        }
        return new SecretKeySpec(raw, "HmacSHA256");
    }
}
