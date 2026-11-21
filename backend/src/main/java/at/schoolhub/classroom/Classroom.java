package at.schoolhub.classroom;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Optional;

@Entity
@Table(name = "classroom")
public class Classroom extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false)
    public String school;

    /** Klassenname aus Untis, z. B. 4BHITM. */
    @Column(nullable = false)
    public String name;

    @Column(name = "long_name")
    public String longName;

    @Column(name = "untis_klasse_id")
    public Integer untisKlasseId;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();

    public static Optional<Classroom> find(String school, String name) {
        return find("school = ?1 and name = ?2", school, name).firstResultOptional();
    }
}
