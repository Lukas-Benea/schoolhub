package at.schoolhub.common;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CryptoServiceTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void roundTrip() {
        CryptoService crypto = new CryptoService(KEY);
        String enc = crypto.encrypt("geheimes Passwört 🔐");
        assertThat(enc).doesNotContain("geheim");
        assertThat(crypto.decrypt(enc)).isEqualTo("geheimes Passwört 🔐");
    }

    @Test
    void sameInputGivesDifferentCiphertext() {
        CryptoService crypto = new CryptoService(KEY);
        assertThat(crypto.encrypt("x")).isNotEqualTo(crypto.encrypt("x"));
    }

    @Test
    void wrongKeyFails() {
        String enc = new CryptoService(KEY).encrypt("x");
        byte[] other = new byte[32];
        other[0] = 1;
        CryptoService wrong = new CryptoService(Base64.getEncoder().encodeToString(other));
        assertThatThrownBy(() -> wrong.decrypt(enc)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsShortKey() {
        assertThatThrownBy(() -> new CryptoService(Base64.getEncoder().encodeToString(new byte[16])))
                .hasMessageContaining("32 Byte");
    }
}
