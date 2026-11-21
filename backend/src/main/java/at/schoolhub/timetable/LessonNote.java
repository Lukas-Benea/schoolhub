package at.schoolhub.timetable;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Entity
@Table(name = "lesson_note")
public class LessonNote extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "user_id", nullable = false)
    public Long userId;

    @Column(name = "lesson_key", nullable = false)
    public String lessonKey;

    @Column(nullable = false)
    public String text;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt = Instant.now();

    public static Map<String, String> notesFor(Long userId, Collection<String> keys) {
        if (keys.isEmpty()) return Map.of();
        List<LessonNote> list = list("userId = ?1 and lessonKey in ?2", userId, keys);
        return list.stream().collect(Collectors.toMap(n -> n.lessonKey, n -> n.text, (a, b) -> a));
    }
}
