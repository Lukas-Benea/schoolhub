package at.schoolhub.untis;

import at.schoolhub.common.ApiException;
import at.schoolhub.common.CryptoService;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.user.AppUser;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.core.Response;

import java.time.Instant;

@ApplicationScoped
public class UntisCredentialService {

    @Inject
    CryptoService crypto;

    @Transactional
    public void save(AppUser user, UntisLogin login) {
        UntisCredential c = UntisCredential.findById(user.id);
        if (c == null) {
            c = new UntisCredential();
            c.userId = user.id;
        }
        c.server = login.server();
        c.school = login.school();
        c.username = login.username();
        c.loginType = login.type();
        c.secretEnc = crypto.encrypt(login.secret());
        c.updatedAt = Instant.now();
        c.persist();
    }

    @Transactional
    public UntisLogin load(Long userId) {
        UntisCredential c = UntisCredential.findById(userId);
        if (c == null) {
            throw new ApiException(Response.Status.CONFLICT, "NO_UNTIS",
                    "Dieses Konto ist nicht mit Untis verbunden.");
        }
        return new UntisLogin(c.server, c.school, c.username, crypto.decrypt(c.secretEnc), c.loginType);
    }

    @Transactional
    public boolean exists(Long userId) {
        return UntisCredential.findById(userId) != null;
    }
}
