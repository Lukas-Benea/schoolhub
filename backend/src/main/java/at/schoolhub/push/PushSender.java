package at.schoolhub.push;

import at.schoolhub.common.AppConfig;
import at.schoolhub.common.TimeProvider;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/** Schickt eine verschlüsselte Nachricht an den Push-Dienst des Browsers. */
@ApplicationScoped
public class PushSender {

    private static final Logger LOG = Logger.getLogger(PushSender.class);

    public enum Result { OK, GONE, FAILED }

    @Inject
    VapidKeys keys;
    @Inject
    AppConfig config;
    @Inject
    TimeProvider time;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** Nur Push-Dienste aus der Liste (Schutz gegen Anfragen an beliebige Adressen). */
    public boolean allowed(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            boolean local = host.equals("localhost") || host.equals("127.0.0.1");
            if (!"https".equals(uri.getScheme()) && !local) return false;
            for (String pattern : config.push().allowedHosts()) {
                String p = pattern.strip().toLowerCase(Locale.ROOT);
                if (p.startsWith("*.") ? host.endsWith(p.substring(1)) : host.equals(p)) return true;
            }
            return false;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public Result send(PushSubscription sub, byte[] payload, int ttlSeconds, String urgency, String topic) {
        if (!keys.enabled() || !allowed(sub.endpoint)) return Result.FAILED;
        byte[] body = WebPushCrypto.encrypt(payload, EcKeys.b64(sub.p256dh), EcKeys.b64(sub.auth));
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(sub.endpoint))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/octet-stream")
                .header("Content-Encoding", "aes128gcm")
                .header("TTL", String.valueOf(ttlSeconds))
                .header("Urgency", urgency)
                .header("Authorization", Vapid.authorization(sub.endpoint, config.push().subject(), keys.privateKey(),
                        keys.publicKey(), time.now()))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        if (topic != null) {
            String clean = topic.replaceAll("[^A-Za-z0-9_-]", "");
            if (!clean.isEmpty()) req.header("Topic", clean.substring(0, Math.min(32, clean.length())));
        }
        try {
            HttpResponse<String> res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
            int code = res.statusCode();
            if (code == 404 || code == 410) return Result.GONE; // Abo existiert nicht mehr
            if (code >= 200 && code < 300) return Result.OK;
            LOG.warnf("Push-Dienst antwortet %d: %s", code, res.body().length() > 200 ? res.body().substring(0, 200) : res.body());
            return Result.FAILED;
        } catch (IOException e) {
            LOG.warnf("Push-Dienst nicht erreichbar: %s", e.getMessage());
            return Result.FAILED;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.FAILED;
        }
    }
}
