package at.schoolhub.homework;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "homework")
public class Homework extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "user_id", nullable = false)
    public Long userId;
    @Column(nullable = false)
    public String title;
    @Column(name = "subject_code")
    public String subjectCode;
    @Column(name = "due_date")
    public LocalDate dueDate;
    public String notes;
    @Column(name = "done_at")
    public Instant doneAt;
    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();
}
