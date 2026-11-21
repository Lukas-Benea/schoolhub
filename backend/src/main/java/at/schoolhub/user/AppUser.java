package at.schoolhub.user;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Optional;

@Entity
@Table(name = "app_user")
public class AppUser extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "auth_source", nullable = false)
    public AuthSource authSource;

    @Column(nullable = false)
    public String school = "";

    @Column(nullable = false)
    public String username;

    @Column(name = "display_name", nullable = false)
    public String displayName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Role role;

    @Column(name = "password_hash")
    public String passwordHash;

    @Column(name = "untis_person_id")
    public Integer untisPersonId;

    @Column(name = "untis_person_type")
    public Integer untisPersonType;

    public String klasse;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();

    @Column(name = "last_login_at")
    public Instant lastLoginAt;

    public static Optional<AppUser> find(AuthSource source, String school, String username) {
        return find("authSource = ?1 and school = ?2 and lower(username) = lower(?3)", source, school, username)
                .firstResultOptional();
    }
}
