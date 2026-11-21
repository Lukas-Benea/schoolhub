package at.schoolhub.user;

import at.schoolhub.common.ApiException;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.jwt.JsonWebToken;

/** Liefert den angemeldeten Benutzer zum JWT der aktuellen Anfrage. */
@RequestScoped
public class CurrentUser {

    @Inject
    JsonWebToken jwt;

    private AppUser cached;

    public AppUser get() {
        if (cached == null) {
            if (jwt == null || jwt.getSubject() == null) {
                throw ApiException.unauthorized("NOT_LOGGED_IN", "Bitte melde dich an.");
            }
            cached = AppUser.findById(Long.valueOf(jwt.getSubject()));
            if (cached == null) {
                throw ApiException.unauthorized("USER_GONE", "Dieses Konto existiert nicht mehr.");
            }
        }
        return cached;
    }

    public Long id() {
        return get().id;
    }
}
