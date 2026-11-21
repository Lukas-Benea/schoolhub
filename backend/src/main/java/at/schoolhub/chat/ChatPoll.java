package at.schoolhub.chat;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Umfrage zu einer Chat-Nachricht. */
@Entity
@Table(name = "chat_poll")
public class ChatPoll extends PanacheEntityBase {
    @Id
    @Column(name = "message_id")
    public Long messageId;
    @Column(nullable = false)
    public String question;
    @Column(nullable = false)
    public boolean multiple;
    @Column(nullable = false)
    public boolean anonymous;
    @Column(nullable = false)
    public boolean closed;
}
