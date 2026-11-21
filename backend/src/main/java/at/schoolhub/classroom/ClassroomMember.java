package at.schoolhub.classroom;

import at.schoolhub.user.AppUser;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Entity
@Table(name = "classroom_member")
public class ClassroomMember extends PanacheEntityBase {

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "classroom_id")
        public Long classroomId;
        @Column(name = "user_id")
        public Long userId;

        public Key() {
        }

        public Key(Long classroomId, Long userId) {
            this.classroomId = classroomId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(classroomId, k.classroomId) && Objects.equals(userId, k.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(classroomId, userId);
        }
    }

    @EmbeddedId
    public Key id;

    /** Nur lesend – gesetzt wird {@link Key#userId}. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    public AppUser user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public ClassRole role;

    /** Klassenvorstand. */
    @Column(name = "is_head", nullable = false)
    public boolean head;

    @Column(name = "joined_at", nullable = false)
    public Instant joinedAt = Instant.now();

    @Column(name = "last_seen_at")
    public Instant lastSeenAt;

    public static Optional<ClassroomMember> of(Long classroomId, Long userId) {
        return findByIdOptional(new Key(classroomId, userId));
    }

    public static List<ClassroomMember> ofUser(Long userId) {
        return list("id.userId", userId);
    }

    public static List<ClassroomMember> ofClassroom(Long classroomId) {
        return find("select m from ClassroomMember m join fetch m.user where m.id.classroomId = ?1", classroomId).list();
    }
}
