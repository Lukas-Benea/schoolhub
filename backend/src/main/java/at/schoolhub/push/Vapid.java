package at.schoolhub.push;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.time.Instant;

/**
 * VAPID (RFC 8292): weist gegenüber dem Push-Dienst nach, dass die Nachricht von diesem Server kommt.
 * Ein kurzlebiges ES256-JWT mit {@code aud} = Herkunft des Push-Endpunkts.
 */
public final class Vapid {

    private Vapid() {
    }

    public static String authorization(String endpoint, String subject, ECPrivateKey key, String publicKeyB64, Instant now) {
        URI uri = URI.create(endpoint);
        String aud = uri.getScheme() + "://" + uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
        String header = EcKeys.b64("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        String claims = EcKeys.b64(("{\"aud\":\"" + aud + "\",\"exp\":" + now.plusSeconds(12 * 3600).getEpochSecond()
                + ",\"sub\":\"" + subject.replace("\"", "") + "\"}").getBytes(StandardCharsets.UTF_8));
        String signingInput = header + "." + claims;
        try {
            Signature s = Signature.getInstance("SHA256withECDSAinP1363Format"); // liefert R||S (64 Byte), wie JWT es verlangt
            s.initSign(key);
            s.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            String jwt = signingInput + "." + EcKeys.b64(s.sign());
            return "vapid t=" + jwt + ", k=" + publicKeyB64;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("VAPID-Signatur fehlgeschlagen", e);
        }
    }
}
