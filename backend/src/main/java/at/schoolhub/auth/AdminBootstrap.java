package at.schoolhub.auth;

import at.schoolhub.common.AppConfig;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.AuthSource;
import at.schoolhub.user.Role;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

/** Legt beim Start das lokale Admin-Konto aus der .env an (bzw. aktualisiert dessen Passwort). */
@ApplicationScoped
public class AdminBootstrap {

    private static final Logger LOG = Logger.getLogger(AdminBootstrap.class);

    @Inject
    AppConfig config;

    @Transactional
    void onStart(@Observes StartupEvent event) {
        String password = config.admin().password().orElse("");
        if (password.isBlank()) {
            LOG.warn("ADMIN_PASSWORD ist leer – es wird kein Admin-Konto angelegt.");
            return;
        }
        String username = config.admin().username();
        AppUser admin = AppUser.find(AuthSource.LOCAL, "", username).orElseGet(() -> {
            AppUser u = new AppUser();
            u.authSource = AuthSource.LOCAL;
            u.username = username;
            u.displayName = "Administrator";
            u.role = Role.ADMIN;
            return u;
        });
        if (!PasswordHasher.matches(password, admin.passwordHash)) {
            admin.passwordHash = PasswordHasher.hash(password);
        }
        admin.persist();
        LOG.infof("Admin-Konto '%s' bereit.", username);
    }
}
