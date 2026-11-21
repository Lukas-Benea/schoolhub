package at.schoolhub.user;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "user_settings")
public class UserSettings extends PanacheEntityBase {

    @Id
    @Column(name = "user_id")
    public Long userId;

    public String theme = "system";

    @Column(name = "default_view")
    public String defaultView = "WEEK";

    @Column(name = "show_weekend")
    public boolean showWeekend = false;

    /** Standard-Erinnerungen in Tagen vor einem Termin, z. B. "7,3,1". */
    @Column(name = "reminder_days", nullable = false)
    public String reminderDays = "7,3,1";

    /** Frist für Entschuldigungen in Tagen ab Gesundmeldung. */
    @Column(name = "excuse_deadline_days", nullable = false)
    public int excuseDeadlineDays = 7;

    @Column(name = "updated_at")
    public Instant updatedAt = Instant.now();

    public static UserSettings forUser(Long userId) {
        UserSettings s = findById(userId);
        if (s == null) {
            s = new UserSettings();
            s.userId = userId;
        }
        return s;
    }
}
