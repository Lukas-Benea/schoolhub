package at.schoolhub.chat;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/** Lesestand: bis zu welcher Nachricht jemand einen Chat gelesen hat. */
@Entity
@Table(name = "chat_read")
public class ChatRead extends PanacheEntityBase {

    @EmbeddedId
    public ChatParticipant.Key id;

    @Column(name = "last_read_id", nullable = false)
    public long lastReadId;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt = Instant.now();

    public static long lastRead(Long chatId, Long userId) {
        ChatRead r = findById(new ChatParticipant.Key(chatId, userId));
        return r == null ? 0 : r.lastReadId;
    }
}
