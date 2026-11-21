package at.schoolhub.grades;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "grade_entry")
public class GradeEntry extends PanacheEntityBase {

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "column_id")
        public Long columnId;
        @Column(name = "student_id")
        public Long studentId;

        public Key() {
        }

        public Key(Long columnId, Long studentId) {
            this.columnId = columnId;
            this.studentId = studentId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(columnId, k.columnId) && Objects.equals(studentId, k.studentId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(columnId, studentId);
        }
    }

    @EmbeddedId
    public Key id;
    public BigDecimal grade;
    public BigDecimal points;
    @Column(nullable = false)
    public boolean absent;
    public String comment;
    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt = Instant.now();
}
