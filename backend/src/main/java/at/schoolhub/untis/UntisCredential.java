package at.schoolhub.untis;

import at.schoolhub.untis.UntisModels.LoginType;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Verschlüsselt gespeicherte Untis-Zugangsdaten eines Benutzers. */
@Entity
@Table(name = "untis_credential")
public class UntisCredential extends PanacheEntityBase {

    @Id
    @Column(name = "user_id")
    public Long userId;

    @Column(nullable = false)
    public String server;

    @Column(nullable = false)
    public String school;

    @Enumerated(EnumType.STRING)
    @Column(name = "login_type", nullable = false)
    public LoginType loginType;

    @Column(nullable = false)
    public String username;

    /** AES-GCM-verschlüsseltes Passwort bzw. Secret. */
    @Column(name = "secret_enc", nullable = false)
    public String secretEnc;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt = Instant.now();
}
