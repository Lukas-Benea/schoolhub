package at.schoolhub.absence;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Eigene Markierung "Entschuldigung abgegeben" – gilt, bis Untis die Abwesenheit als entschuldigt führt. */
@Entity
@Table(name = "absence_handed_in")
public class HandedIn extends PanacheEntityBase {

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "user_id")
        public Long userId;
        @Column(name = "absence_id")
        public Long absenceId;

        public Key() {
        }

        public Key(Long userId, Long absenceId) {
            this.userId = userId;
            this.absenceId = absenceId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId) && Objects.equals(absenceId, k.absenceId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, absenceId);
        }
    }

    @EmbeddedId
    public Key id;

    @Column(name = "handed_in_at", nullable = false)
    public Instant handedInAt = Instant.now();

    public static Map<Long, Instant> of(Long userId) {
        return HandedIn.<HandedIn>list("id.userId", userId).stream()
                .collect(Collectors.toMap(h -> h.id.absenceId, h -> h.handedInAt));
    }
}
