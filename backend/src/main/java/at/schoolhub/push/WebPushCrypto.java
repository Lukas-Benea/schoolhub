package at.schoolhub.push;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;

/**
 * Verschlüsselung von Push-Nachrichten nach RFC 8291 ("Message Encryption for Web Push",
 * Content-Encoding {@code aes128gcm}, RFC 8188). Nur der Browser mit dem passenden privaten
 * Schlüssel kann die Nachricht lesen – auch der Push-Dienst (Google, Mozilla, Apple) nicht.
 */
public final class WebPushCrypto {

    static final int RECORD_SIZE = 4096;
    private static final SecureRandom RANDOM = new SecureRandom();

    private WebPushCrypto() {
    }

    /** Verschlüsselt für ein Abo ({@code p256dh} = öffentlicher Schlüssel des Browsers, {@code auth} = 16-Byte-Geheimnis). */
    public static byte[] encrypt(byte[] plaintext, byte[] uaPublic, byte[] authSecret) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return encrypt(plaintext, uaPublic, authSecret, EcKeys.generate(), salt);
    }

    /** Variante mit festem Absender-Schlüssel und Salt – für die Testvektoren aus RFC 8291. */
    static byte[] encrypt(byte[] plaintext, byte[] uaPublic, byte[] authSecret, KeyPair asKeys, byte[] salt) {
        if (plaintext.length > RECORD_SIZE - 17 - 86) throw new IllegalArgumentException("Nachricht zu lang für Web Push");
        try {
            byte[] asPublic = EcKeys.encodePublic((ECPublicKey) asKeys.getPublic());
            KeyAgreement ka = KeyAgreement.getInstance("ECDH");
            ka.init(asKeys.getPrivate());
            ka.doPhase(EcKeys.decodePublic(uaPublic), true);
            byte[] ecdhSecret = ka.generateSecret();

            // IKM = HKDF(auth_secret, ecdh_secret, "WebPush: info" || 0x00 || ua_public || as_public, 32)
            byte[] keyInfo = concat("WebPush: info".getBytes(StandardCharsets.US_ASCII), new byte[]{0}, uaPublic, asPublic);
            byte[] ikm = hkdf(authSecret, ecdhSecret, keyInfo, 32);
            byte[] cek = hkdf(salt, ikm, concat("Content-Encoding: aes128gcm".getBytes(StandardCharsets.US_ASCII), new byte[]{0}), 16);
            byte[] nonce = hkdf(salt, ikm, concat("Content-Encoding: nonce".getBytes(StandardCharsets.US_ASCII), new byte[]{0}), 12);

            byte[] padded = concat(plaintext, new byte[]{2}); // 0x02 = letzter Datensatz, kein weiteres Padding
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
            byte[] ciphertext = c.doFinal(padded);

            ByteBuffer header = ByteBuffer.allocate(16 + 4 + 1 + asPublic.length);
            header.put(salt).putInt(RECORD_SIZE).put((byte) asPublic.length).put(asPublic);
            return concat(header.array(), ciphertext);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Push-Verschlüsselung fehlgeschlagen", e);
        }
    }

    /** Gegenstück (wie im Browser) – für Tests und zur Selbstkontrolle. */
    public static byte[] decrypt(byte[] body, ECPrivateKey uaPrivate, byte[] uaPublic, byte[] authSecret) {
        try {
            ByteBuffer buf = ByteBuffer.wrap(body);
            byte[] salt = new byte[16];
            buf.get(salt);
            buf.getInt(); // Record-Größe
            byte[] asPublic = new byte[buf.get() & 0xff];
            buf.get(asPublic);
            byte[] ciphertext = new byte[buf.remaining()];
            buf.get(ciphertext);

            KeyAgreement ka = KeyAgreement.getInstance("ECDH");
            ka.init(uaPrivate);
            ka.doPhase(EcKeys.decodePublic(asPublic), true);
            byte[] ecdhSecret = ka.generateSecret();
            byte[] keyInfo = concat("WebPush: info".getBytes(StandardCharsets.US_ASCII), new byte[]{0}, uaPublic, asPublic);
            byte[] ikm = hkdf(authSecret, ecdhSecret, keyInfo, 32);
            byte[] cek = hkdf(salt, ikm, concat("Content-Encoding: aes128gcm".getBytes(StandardCharsets.US_ASCII), new byte[]{0}), 16);
            byte[] nonce = hkdf(salt, ikm, concat("Content-Encoding: nonce".getBytes(StandardCharsets.US_ASCII), new byte[]{0}), 12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
            byte[] padded = c.doFinal(ciphertext);
            int end = padded.length - 1;
            while (end >= 0 && padded[end] == 0) end--;
            if (end < 0 || padded[end] != 2) throw new IllegalStateException("Ungültiges Padding");
            return Arrays.copyOf(padded, end);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Entschlüsselung fehlgeschlagen", e);
        }
    }

    /** HKDF (RFC 5869) mit SHA-256, Ausgabe ≤ 32 Byte (ein Block). */
    static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] prk = mac.doFinal(ikm);
        mac.init(new SecretKeySpec(prk, "HmacSHA256"));
        mac.update(info);
        mac.update((byte) 1);
        return Arrays.copyOf(mac.doFinal(), length);
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.writeBytes(p);
        return out.toByteArray();
    }
}
