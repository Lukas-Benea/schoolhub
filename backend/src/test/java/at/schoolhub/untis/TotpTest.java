package at.schoolhub.untis;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TotpTest {

    /** Base32 von "12345678901234567890" – das Schlüsselmaterial der RFC-6238-Testvektoren. */
    private static final String RFC_SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    void base32DecodesRfcSecret() {
        assertThat(new String(Totp.base32Decode(RFC_SECRET), StandardCharsets.US_ASCII))
                .isEqualTo("12345678901234567890");
    }

    @Test
    void matchesRfc6238Vectors() {
        // RFC 6238, Anhang B (SHA1, 8 Stellen) → die letzten 6 Stellen sind der 6-stellige Code
        assertThat(Totp.code(RFC_SECRET, Instant.ofEpochSecond(59))).isEqualTo("287082");
        assertThat(Totp.code(RFC_SECRET, Instant.ofEpochSecond(1111111109))).isEqualTo("081804");
        assertThat(Totp.code(RFC_SECRET, Instant.ofEpochSecond(1234567890))).isEqualTo("005924");
        assertThat(Totp.code(RFC_SECRET, Instant.ofEpochSecond(2000000000))).isEqualTo("279037");
    }

    @Test
    void sameCodeWithinThirtySecondWindow() {
        assertThat(Totp.code(RFC_SECRET, Instant.ofEpochSecond(60)))
                .isEqualTo(Totp.code(RFC_SECRET, Instant.ofEpochSecond(89)))
                .isNotEqualTo(Totp.code(RFC_SECRET, Instant.ofEpochSecond(90)));
    }

    @Test
    void acceptsSecretsWithSpacesAndLowercase() {
        assertThat(Totp.isValidSecret("jbsw y3dp ehpk 3pxp")).isTrue();
        assertThat(Totp.code("jbsw y3dp ehpk 3pxp", Instant.ofEpochSecond(59)))
                .isEqualTo(Totp.code("JBSWY3DPEHPK3PXP", Instant.ofEpochSecond(59)));
    }

    @Test
    void rejectsInvalidSecrets() {
        assertThat(Totp.isValidSecret(null)).isFalse();
        assertThat(Totp.isValidSecret("zu-kurz")).isFalse();
        assertThat(Totp.isValidSecret("ABCDEFGHIJKLMNO1")).isFalse(); // 1 ist kein Base32
    }
}
