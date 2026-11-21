package at.schoolhub.chat;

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
@Table(name = "chat")
public class Chat extends PanacheEntityBase {

    public enum Type { GROUP, DIRECT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Type type;

    @Column(name = "classroom_id")
    public Long classroomId;

    @Column(name = "direct_key")
    public String directKey;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();

    @Column(name = "last_message_at")
    public Instant lastMessageAt;

    public static String directKey(Long a, Long b) {
        return Math.min(a, b) + ":" + Math.max(a, b);
    }

    public static Optional<Chat> forClassroom(Long classroomId) {
        return find("classroomId", classroomId).firstResultOptional();
    }

    public static Optional<Chat> direct(Long a, Long b) {
        return find("directKey", directKey(a, b)).firstResultOptional();
    }
}
