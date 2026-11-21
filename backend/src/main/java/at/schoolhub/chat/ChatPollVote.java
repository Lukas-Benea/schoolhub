package at.schoolhub.chat;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "chat_poll_vote")
public class ChatPollVote extends PanacheEntityBase {

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "option_id")
        public Long optionId;
        @Column(name = "user_id")
        public Long userId;

        public Key() {
        }

        public Key(Long optionId, Long userId) {
            this.optionId = optionId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(optionId, k.optionId) && Objects.equals(userId, k.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(optionId, userId);
        }
    }

    @EmbeddedId
    public Key id;
}
