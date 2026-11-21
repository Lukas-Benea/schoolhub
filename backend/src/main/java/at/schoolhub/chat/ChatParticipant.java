package at.schoolhub.chat;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;

/** Teilnehmende eines Einzelchats. */
@Entity
@Table(name = "chat_participant")
public class ChatParticipant extends PanacheEntityBase {

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "chat_id")
        public Long chatId;
        @Column(name = "user_id")
        public Long userId;

        public Key() {
        }

        public Key(Long chatId, Long userId) {
            this.chatId = chatId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(chatId, k.chatId) && Objects.equals(userId, k.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(chatId, userId);
        }
    }

    @EmbeddedId
    public Key id;

    public static ChatParticipant of(Long chatId, Long userId) {
        ChatParticipant p = new ChatParticipant();
        p.id = new Key(chatId, userId);
        return p;
    }
}
