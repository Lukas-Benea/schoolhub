package at.schoolhub.course;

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

@Entity
@Table(name = "course_submission")
public class CourseSubmission extends PanacheEntityBase {

    public enum Status { SUBMITTED, LATE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "item_id", nullable = false)
    public Long itemId;
    @Column(name = "student_id", nullable = false)
    public Long studentId;
    @Column(name = "submitted_at", nullable = false)
    public Instant submittedAt = Instant.now();
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Status status;
}
