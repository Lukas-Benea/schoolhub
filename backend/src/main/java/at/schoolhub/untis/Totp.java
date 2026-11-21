package at.schoolhub.untis;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Locale;

/** TOTP nach RFC 6238 (HMAC-SHA1, 30 s, 6 Stellen) – so erzeugt die Untis-App ihre Einmal-Codes aus dem Secret. */
public final class Totp {

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private Totp() {
    }

    public static String code(String base32Secret, Instant time) {
        return code(base32Decode(base32Secret), time.getEpochSecond() / 30, 6);
    }

    static String code(byte[] key, long counter, int digits) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            int otp = binary % (int) Math.pow(10, digits);
            return String.format("%0" + digits + "d", otp);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean isValidSecret(String secret) {
        if (secret == null) return false;
        String s = normalize(secret);
        return s.length() >= 16 && s.chars().allMatch(c -> BASE32.indexOf(c) >= 0);
    }

    public static String normalize(String secret) {
        return secret.replace(" ", "").replace("=", "").toUpperCase(Locale.ROOT);
    }

    static byte[] base32Decode(String secret) {
        String s = normalize(secret);
        ByteBuffer out = ByteBuffer.allocate(s.length() * 5 / 8);
        int buffer = 0;
        int bits = 0;
        for (char c : s.toCharArray()) {
            int val = BASE32.indexOf(c);
            if (val < 0) throw new IllegalArgumentException("Ungültiges Zeichen im Untis-Secret: " + c);
            buffer = (buffer << 5) | val;
            bits += 5;
            if (bits >= 8) {
                out.put((byte) ((buffer >> (bits - 8)) & 0xff));
                bits -= 8;
            }
        }
        byte[] result = new byte[out.position()];
        out.flip().get(result);
        return result;
    }
}
