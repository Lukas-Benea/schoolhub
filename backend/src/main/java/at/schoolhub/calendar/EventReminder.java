package at.schoolhub.calendar;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;

/** Eigene Erinnerungen einer Person für einen Termin. */
@Entity
@Table(name = "event_reminder")
public class EventReminder extends PanacheEntityBase {

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "event_id")
        public Long eventId;
        @Column(name = "user_id")
        public Long userId;

        public Key() {
        }

        public Key(Long eventId, Long userId) {
            this.eventId = eventId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(eventId, k.eventId) && Objects.equals(userId, k.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(eventId, userId);
        }
    }

    @EmbeddedId
    public Key id;

    @Column(name = "days_before", nullable = false)
    public String daysBefore;
}
