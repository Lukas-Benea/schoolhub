package at.schoolhub.grades;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "grade_category")
public class GradeCategory extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "gradebook_id", nullable = false)
    public Long gradebookId;
    @Column(nullable = false)
    public String name;
    @Column(nullable = false)
    public int weight;
    @Column(nullable = false)
    public int position;
}
