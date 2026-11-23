package at.schoolhub.course;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

@Entity
@Table(name = "course_member")
public class CourseMember extends PanacheEntityBase {

    public enum Role { TEACHER, STUDENT }

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "course_id")
        public Long courseId;
        @Column(name = "user_id")
        public Long userId;

        public Key() {
        }

        public Key(Long courseId, Long userId) {
            this.courseId = courseId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(courseId, k.courseId) && Objects.equals(userId, k.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(courseId, userId);
        }
    }

    @EmbeddedId
    public Key id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Role role;
    @Column(name = "joined_at", nullable = false)
    public Instant joinedAt = Instant.now();

    public static Optional<CourseMember> of(Long courseId, Long userId) {
        return findByIdOptional(new Key(courseId, userId));
    }

    public static CourseMember create(Long courseId, Long userId, Role role) {
        CourseMember m = new CourseMember();
        m.id = new Key(courseId, userId);
        m.role = role;
        m.persist();
        return m;
    }
}
