package at.schoolhub.user;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import java.time.Instant;

@Path("/api/settings")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class SettingsResource {

    public record SettingsDto(
            @Pattern(regexp = "system|light|dark", message = "Theme muss system, light oder dark sein") String theme,
            @Pattern(regexp = "WEEK|DAY", message = "Ansicht muss WEEK oder DAY sein") String defaultView,
            boolean showWeekend) {
        static SettingsDto of(UserSettings s) {
            return new SettingsDto(s.theme, s.defaultView, s.showWeekend);
        }
    }

    @Inject
    CurrentUser currentUser;

    @GET
    public SettingsDto get() {
        return SettingsDto.of(UserSettings.forUser(currentUser.id()));
    }

    @PUT
    @Transactional
    public SettingsDto update(@Valid SettingsDto dto) {
        UserSettings s = UserSettings.forUser(currentUser.id());
        if (dto.theme() != null) s.theme = dto.theme();
        if (dto.defaultView() != null) s.defaultView = dto.defaultView();
        s.showWeekend = dto.showWeekend();
        s.updatedAt = Instant.now();
        s.persist();
        return SettingsDto.of(s);
    }
}
