package at.schoolhub.push;

import at.schoolhub.common.AppConfig;
import io.quarkus.runtime.LaunchMode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;

/**
 * VAPID-Schlüsselpaar aus der .env. Fehlt es, ist Push im Betrieb ausgeschaltet; in Entwicklung und
 * Tests wird ein Schlüssel nur für diesen Lauf erzeugt.
 */
@ApplicationScoped
public class VapidKeys {

    private static final Logger LOG = Logger.getLogger(VapidKeys.class);

    @Inject
    AppConfig config;

    private volatile boolean loaded;
    private ECPrivateKey privateKey;
    private String publicKey;

    public boolean enabled() {
        load();
        return privateKey != null;
    }

    public ECPrivateKey privateKey() {
        load();
        return privateKey;
    }

    public String publicKey() {
        load();
        return publicKey;
    }

    private synchronized void load() {
        if (loaded) return;
        loaded = true;
        var pub = config.push().vapidPublicKey().filter(s -> !s.isBlank());
        var priv = config.push().vapidPrivateKey().filter(s -> !s.isBlank());
        if (pub.isPresent() && priv.isPresent()) {
            try {
                privateKey = EcKeys.decodePrivate(EcKeys.b64(priv.get()));
                EcKeys.decodePublic(EcKeys.b64(pub.get())); // prüft das Format
                publicKey = pub.get().strip();
                return;
            } catch (RuntimeException e) {
                LOG.errorf("VAPID-Schlüssel in der .env sind ungültig: %s", e.getMessage());
                return;
            }
        }
        if (LaunchMode.current() != LaunchMode.NORMAL) {
            KeyPair kp = EcKeys.generate();
            privateKey = (ECPrivateKey) kp.getPrivate();
            publicKey = EcKeys.b64(EcKeys.encodePublic((ECPublicKey) kp.getPublic()));
            LOG.info("Keine VAPID-Schlüssel gesetzt – verwende einen temporären Schlüssel (nur Entwicklung/Test).");
        } else {
            LOG.warn("Push ist aus: VAPID_PUBLIC_KEY / VAPID_PRIVATE_KEY fehlen in der .env (scripts/setup-vapid.sh).");
        }
    }
}
