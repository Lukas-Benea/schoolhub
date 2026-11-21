package at.schoolhub.push;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** Protokoll verschickter Erinnerungen (gegen Doppelte). */
@Entity
@Table(name = "push_log")
public class PushLog extends PanacheEntityBase {

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "user_id")
        public Long userId;
        @Column(name = "dedupe_key")
        public String dedupeKey;

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId) && Objects.equals(dedupeKey, k.dedupeKey);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, dedupeKey);
        }
    }

    @EmbeddedId
    public Key id;

    @Column(name = "sent_at", nullable = false)
    public Instant sentAt;
}
