package at.schoolhub.push;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Base64;

import static at.schoolhub.push.EcKeys.b64;
import static org.assertj.core.api.Assertions.assertThat;

class WebPushCryptoTest {

    /** Beispiel aus RFC 8291, Anhang A. */
    @Test
    void matchesRfc8291Example() {
        byte[] plaintext = b64("V2hlbiBJIGdyb3cgdXAsIEkgd2FudCB0byBiZSBhIHdhdGVybWVsb24");
        ECPrivateKey asPrivate = EcKeys.decodePrivate(b64("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"));
        ECPublicKey asPublic = EcKeys.decodePublic(b64("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8"));
        byte[] uaPublic = b64("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4");
        byte[] auth = b64("BTBZMqHH6r4Tts7J_aSIgg");
        byte[] salt = b64("DGv6ra1nlYgDCS1FRnbzlw");

        byte[] body = WebPushCrypto.encrypt(plaintext, uaPublic, auth, new KeyPair(asPublic, asPrivate), salt);

        assertThat(b64(body)).isEqualTo("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN");

        ECPrivateKey uaPrivate = EcKeys.decodePrivate(b64("q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94"));
        assertThat(WebPushCrypto.decrypt(body, uaPrivate, uaPublic, auth)).isEqualTo(plaintext);
    }

    @Test
    void roundTripWithFreshKeys() {
        KeyPair browser = EcKeys.generate();
        byte[] uaPublic = EcKeys.encodePublic((ECPublicKey) browser.getPublic());
        byte[] auth = new byte[16];
        new java.security.SecureRandom().nextBytes(auth);
        byte[] msg = "{\"notification\":{\"title\":\"Hallo Mia 👋\"}}".getBytes(StandardCharsets.UTF_8);

        byte[] body = WebPushCrypto.encrypt(msg, uaPublic, auth);
        assertThat(body.length).isEqualTo(16 + 4 + 1 + 65 + msg.length + 1 + 16);
        assertThat(WebPushCrypto.decrypt(body, (ECPrivateKey) browser.getPrivate(), uaPublic, auth)).isEqualTo(msg);
        // jedes Mal anders verschlüsselt
        assertThat(WebPushCrypto.encrypt(msg, uaPublic, auth)).isNotEqualTo(body);
    }

    @Test
    void keysSurviveEncoding() {
        KeyPair kp = EcKeys.generate();
        byte[] pub = EcKeys.encodePublic((ECPublicKey) kp.getPublic());
        byte[] priv = EcKeys.encodePrivate((ECPrivateKey) kp.getPrivate());
        assertThat(pub).hasSize(65);
        assertThat(priv).hasSize(32);
        assertThat(EcKeys.decodePublic(pub).getW()).isEqualTo(((ECPublicKey) kp.getPublic()).getW());
        assertThat(EcKeys.decodePrivate(priv).getS()).isEqualTo(((ECPrivateKey) kp.getPrivate()).getS());
    }

    @Test
    void vapidJwtIsValidEs256() throws Exception {
        KeyPair kp = EcKeys.generate();
        String pub = b64(EcKeys.encodePublic((ECPublicKey) kp.getPublic()));
        Instant now = Instant.parse("2026-11-21T10:00:00Z");
        String header = Vapid.authorization("https://fcm.googleapis.com/fcm/send/abc123", "mailto:admin@schoolhub.local",
                (ECPrivateKey) kp.getPrivate(), pub, now);

        assertThat(header).startsWith("vapid t=").endsWith(", k=" + pub);
        String jwt = header.substring("vapid t=".length(), header.indexOf(','));
        String[] parts = jwt.split("\\.");
        String claims = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        assertThat(claims).contains("\"aud\":\"https://fcm.googleapis.com\"")
                .contains("\"exp\":" + now.plusSeconds(43200).getEpochSecond())
                .contains("\"sub\":\"mailto:admin@schoolhub.local\"");

        Signature verify = Signature.getInstance("SHA256withECDSAinP1363Format");
        verify.initVerify(kp.getPublic());
        verify.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verify.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
    }
}
