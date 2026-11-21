package at.schoolhub.auth;

import io.quarkus.elytron.security.common.BcryptUtil;
import org.wildfly.security.password.Password;
import org.wildfly.security.password.PasswordFactory;
import org.wildfly.security.password.interfaces.BCryptPassword;
import org.wildfly.security.password.util.ModularCrypt;

/** BCrypt-Hashing für lokale Konten. */
public final class PasswordHasher {

    private PasswordHasher() {
    }

    public static String hash(String plain) {
        return BcryptUtil.bcryptHash(plain, 12);
    }

    public static boolean matches(String plain, String hash) {
        if (plain == null || hash == null) return false;
        try {
            Password decoded = ModularCrypt.decode(hash);
            PasswordFactory factory = PasswordFactory.getInstance(BCryptPassword.ALGORITHM_BCRYPT);
            BCryptPassword restored = (BCryptPassword) factory.translate(decoded);
            return factory.verify(restored, plain.toCharArray());
        } catch (Exception e) {
            return false;
        }
    }
}
