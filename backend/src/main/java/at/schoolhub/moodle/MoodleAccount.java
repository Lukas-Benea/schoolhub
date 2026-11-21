package at.schoolhub.moodle;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "moodle_account")
public class MoodleAccount extends PanacheEntityBase {

    @Id
    @Column(name = "user_id")
    public Long userId;

    @Column(name = "base_url", nullable = false)
    public String baseUrl;

    @Column(name = "token_enc", nullable = false)
    public String tokenEnc;

    @Column(name = "moodle_user_id", nullable = false)
    public long moodleUserId;

    @Column(name = "full_name")
    public String fullName;

    @Column(name = "site_name")
    public String siteName;

    @Column(name = "connected_at", nullable = false)
    public Instant connectedAt = Instant.now();
}
