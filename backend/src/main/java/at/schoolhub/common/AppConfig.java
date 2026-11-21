package at.schoolhub.common;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.util.Optional;

/** Typsichere Sicht auf alle {@code app.*}-Einstellungen aus application.properties / .env. */
@ConfigMapping(prefix = "app")
public interface AppConfig {

    String timezone();

    Optional<String> encryptionKey();

    Admin admin();

    Jwt jwt();

    Untis untis();

    Files files();

    Moodle moodle();

    Push push();

    interface Push {
        /** Öffentlicher VAPID-Schlüssel (Base64URL, 65 Byte). */
        Optional<String> vapidPublicKey();

        /** Privater VAPID-Schlüssel (Base64URL, 32 Byte). */
        Optional<String> vapidPrivateKey();

        /** Kontakt für Push-Dienste (mailto: oder https:). */
        @WithDefault("mailto:admin@schoolhub.local")
        String subject();

        /** Erlaubte Push-Dienste (Schutz davor, dass der Server beliebige Adressen aufruft). */
        java.util.List<String> allowedHosts();
    }

    interface Moodle {
        /** {@code mock} oder {@code real}. */
        @WithDefault("mock")
        String mode();

        /** Standard-Adresse der Moodle-Instanz der Schule, z. B. https://moodle.schule.at */
        Optional<String> url();

        default boolean isMock() {
            return !"real".equalsIgnoreCase(mode());
        }
    }

    interface Files {
        /** Verzeichnis für hochgeladene Dateien (in Docker ein Volume). */
        String dir();
        @WithDefault("25")
        int maxMb();
    }

    interface Admin {
        String username();
        Optional<String> password();
    }

    interface Jwt {
        String issuer();
        /** Base64URL-kodierter HMAC-Schlüssel (mind. 32 Byte). */
        Optional<String> secret();
        @WithDefault("8")
        int lifetimeHours();
    }

    interface Untis {
        /** {@code mock} oder {@code real}. */
        String mode();
        Optional<String> server();
        Optional<String> school();
        @WithDefault("15")
        int cacheMinutes();
        @WithDefault("24")
        int masterDataHours();
        String clientName();

        default boolean isMock() {
            return !"real".equalsIgnoreCase(mode());
        }
    }
}
