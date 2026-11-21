package at.schoolhub.grades;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "gradebook")
public class Gradebook extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "classroom_id", nullable = false)
    public Long classroomId;
    @Column(name = "owner_id", nullable = false)
    public Long ownerId;
    @Column(name = "subject_code", nullable = false)
    public String subjectCode;
    @Column(nullable = false)
    public String title;
    @Column(name = "grade_key", nullable = false)
    public String gradeKey = "89,76,63,50";
    @Column(name = "show_average", nullable = false)
    public boolean showAverage;
    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();
}
