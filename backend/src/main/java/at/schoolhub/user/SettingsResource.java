package at.schoolhub.user;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import at.schoolhub.calendar.Reminders;
import at.schoolhub.common.ApiException;

import java.time.Instant;
import java.util.List;

@Path("/api/settings")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class SettingsResource {

    public record SettingsDto(
            @Pattern(regexp = "system|light|dark", message = "Theme muss system, light oder dark sein") String theme,
            @Pattern(regexp = "WEEK|DAY", message = "Ansicht muss WEEK oder DAY sein") String defaultView,
            boolean showWeekend,
            List<Integer> reminderDays,
            Integer excuseDeadlineDays,
            PushPrefs push) {
        static SettingsDto of(UserSettings s) {
            return new SettingsDto(s.theme, s.defaultView, s.showWeekend, Reminders.parse(s.reminderDays), s.excuseDeadlineDays,
                    new PushPrefs(s.pushExams, s.pushExcuses, s.pushMoodle, s.pushTimetable, s.pushChat, s.pushHour));
        }
    }

    /** Welche Push-Nachrichten jemand bekommen möchte und wann die tägliche Erinnerung kommt (6–21 Uhr). */
    public record PushPrefs(boolean exams, boolean excuses, boolean moodle, boolean timetable, boolean chat, int hour) {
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
        if (dto.reminderDays() != null) {
            if (!Reminders.valid(dto.reminderDays())) {
                throw ApiException.badRequest("REMINDERS", "Erinnerungen: höchstens " + Reminders.MAX_ENTRIES
                        + " Werte zwischen 0 und " + Reminders.MAX_DAYS + " Tagen.");
            }
            s.reminderDays = Reminders.format(dto.reminderDays());
        }
        if (dto.excuseDeadlineDays() != null) {
            if (dto.excuseDeadlineDays() < 1 || dto.excuseDeadlineDays() > 30) {
                throw ApiException.badRequest("DEADLINE", "Die Frist muss zwischen 1 und 30 Tagen liegen.");
            }
            s.excuseDeadlineDays = dto.excuseDeadlineDays();
        }
        if (dto.push() != null) {
            PushPrefs p = dto.push();
            if (p.hour() < 6 || p.hour() > 21) throw ApiException.badRequest("PUSH_HOUR", "Die Uhrzeit muss zwischen 6 und 21 Uhr liegen.");
            s.pushExams = p.exams();
            s.pushExcuses = p.excuses();
            s.pushMoodle = p.moodle();
            s.pushTimetable = p.timetable();
            s.pushChat = p.chat();
            s.pushHour = p.hour();
        }
        s.updatedAt = Instant.now();
        s.persist();
        return SettingsDto.of(s);
    }
}
