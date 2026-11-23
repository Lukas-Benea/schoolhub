package at.schoolhub.course;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "course")
public class Course extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false)
    public String school = "";
    @Column(name = "school_year", nullable = false)
    public int schoolYear;
    @Column(nullable = false)
    public String name;
    public String description;
    @Column(name = "subject_code")
    public String subjectCode;
    public String color;
    @Column(name = "owner_id", nullable = false)
    public Long ownerId;
    @Column(name = "classroom_id")
    public Long classroomId;
    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();
}
