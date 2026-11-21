package at.schoolhub.push;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Ein Browser/Gerät, das Push-Nachrichten empfangen möchte. */
@Entity
@Table(name = "push_subscription")
public class PushSubscription extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "user_id", nullable = false)
    public Long userId;

    @Column(nullable = false, unique = true)
    public String endpoint;

    /** Öffentlicher Schlüssel des Browsers (Base64URL). */
    @Column(nullable = false)
    public String p256dh;

    /** Auth-Geheimnis des Browsers (Base64URL, 16 Byte). */
    @Column(nullable = false)
    public String auth;

    @Column(name = "user_agent")
    public String userAgent;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();

    @Column(name = "last_success_at")
    public Instant lastSuccessAt;

    @Column(name = "failure_count", nullable = false)
    public int failureCount;
}
