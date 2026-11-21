package at.schoolhub.today;

import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

@Path("/api/today")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class TodayResource {

    @Inject
    TodayService service;
    @Inject
    CurrentUser currentUser;

    @GET
    public TodayService.TodayResponse today() {
        return service.today(currentUser.id());
    }
}
