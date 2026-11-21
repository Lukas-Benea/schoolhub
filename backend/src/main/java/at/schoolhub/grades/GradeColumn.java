package at.schoolhub.grades;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "grade_column")
public class GradeColumn extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "gradebook_id", nullable = false)
    public Long gradebookId;
    @Column(name = "category_id", nullable = false)
    public Long categoryId;
    @Column(nullable = false)
    public String name;
    @Column(nullable = false)
    public String kind;
    /** GRADE oder POINTS. */
    @Column(nullable = false)
    public String scale;
    @Column(name = "max_points")
    public BigDecimal maxPoints;
    @Column(nullable = false)
    public BigDecimal weight = BigDecimal.ONE;
    @Column(name = "column_date")
    public LocalDate date;
    @Column(name = "calendar_event_id")
    public Long calendarEventId;
    @Column(name = "visible_to_students", nullable = false)
    public boolean visibleToStudents;
    @Column(nullable = false)
    public int position;
    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();
}
