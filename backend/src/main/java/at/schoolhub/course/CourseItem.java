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
@Table(name = "course_item")
public class CourseItem extends PanacheEntityBase {

    public enum Kind { FILE, ASSIGNMENT, TEXT, LINK, ANNOUNCEMENT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "course_id", nullable = false)
    public Long courseId;
    @Column(name = "section_id", nullable = false)
    public Long sectionId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public Kind kind;
    @Column(nullable = false)
    public String title;
    public String description;
    public String url;
    @Column(nullable = false)
    public int position;
    /** false = Entwurf, nur für Lehrkräfte sichtbar. */
    @Column(nullable = false)
    public boolean visible;
    @Column(name = "visible_from")
    public Instant visibleFrom;
    @Column(name = "due_at")
    public Instant dueAt;
    @Column(name = "allowed_types")
    public String allowedTypes;
    @Column(name = "max_mb")
    public Integer maxMb;
    @Column(name = "file_name")
    public String fileName;
    @Column(name = "file_type")
    public String fileType;
    @Column(name = "file_size")
    public Long fileSize;
    @Column(name = "file_key")
    public String fileKey;
    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();

    /** Für Schüler:innen sichtbar: freigegeben und (falls gesetzt) Freigabezeitpunkt erreicht. */
    public boolean releasedAt(Instant now) {
        return visible && (visibleFrom == null || !visibleFrom.isAfter(now));
    }
}
