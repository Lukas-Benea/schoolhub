package at.schoolhub.grades;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "grade_final")
public class GradeFinal extends PanacheEntityBase {

    @Embeddable
    public static class Key implements Serializable {
        @Column(name = "gradebook_id")
        public Long gradebookId;
        @Column(name = "student_id")
        public Long studentId;

        public Key() {
        }

        public Key(Long gradebookId, Long studentId) {
            this.gradebookId = gradebookId;
            this.studentId = studentId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(gradebookId, k.gradebookId) && Objects.equals(studentId, k.studentId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(gradebookId, studentId);
        }
    }

    @EmbeddedId
    public Key id;
    public Integer grade;
    public String comment;
}
