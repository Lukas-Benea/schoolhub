package at.schoolhub.timetable;

import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.untis.UntisModels.Ref;
import at.schoolhub.untis.UntisModels.TimeUnit;
import at.schoolhub.untis.UntisModels.UntisPeriod;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TimetableMapperTest {

    private static final List<TimeUnit> GRID = List.of(
            new TimeUnit("1", LocalTime.of(8, 0), LocalTime.of(8, 50)),
            new TimeUnit("2", LocalTime.of(8, 50), LocalTime.of(9, 40)));

    private static UntisPeriod period(String code, String lstype, Ref teacher, Ref room) {
        return new UntisPeriod(42, LocalDate.of(2026, 11, 23), LocalTime.of(8, 50), LocalTime.of(9, 40),
                List.of(Ref.of(301, "4BHITM", "")), List.of(teacher),
                List.of(Ref.of(4, "POS", "Programmieren")), List.of(room),
                code, lstype, null, null, null, null);
    }

    private static final Ref HUB = Ref.of(101, "HUB", "Thomas Huber");
    private static final Ref E58 = Ref.of(201, "E58", "Stammklasse");

    @Test
    void normalLesson() {
        Lesson l = TimetableMapper.toLesson(period(null, "ls", HUB, E58), GRID);
        assertThat(l.status()).isEqualTo(LessonStatus.NORMAL);
        assertThat(l.key()).isEqualTo("2026-11-23_0850_POS");
        assertThat(l.unit()).isEqualTo("2");
        assertThat(l.subject().name()).isEqualTo("Programmieren");
        assertThat(l.teachers().get(0).originalCode()).isNull();
    }

    @Test
    void cancelledWinsOverEverything() {
        Ref sub = new Ref(102, "WAG", "Sabine Wagner", 101, "HUB");
        assertThat(TimetableMapper.status(period("cancelled", "ex", sub, E58))).isEqualTo(LessonStatus.CANCELLED);
    }

    @Test
    void teacherWithOriginalIsSubstitution() {
        Ref sub = new Ref(102, "WAG", "Sabine Wagner", 101, "HUB");
        Lesson l = TimetableMapper.toLesson(period(null, "ls", sub, E58), GRID);
        assertThat(l.status()).isEqualTo(LessonStatus.SUBSTITUTION);
        assertThat(l.statusLabel()).isEqualTo("Vertretung");
        assertThat(l.teachers().get(0).code()).isEqualTo("WAG");
        assertThat(l.teachers().get(0).originalCode()).isEqualTo("HUB");
    }

    @Test
    void roomWithOriginalIsRoomChange() {
        Ref room = new Ref(212, "1.12", "Klassenraum", 201, "E58");
        Lesson l = TimetableMapper.toLesson(period(null, "ls", HUB, room), GRID);
        assertThat(l.status()).isEqualTo(LessonStatus.ROOM_CHANGE);
        assertThat(l.rooms().get(0).originalCode()).isEqualTo("E58");
    }

    @Test
    void irregularWithRoomChangeOnlyIsRoomChange() {
        Ref room = new Ref(212, "1.12", "Klassenraum", 201, "E58");
        assertThat(TimetableMapper.status(period("irregular", "ls", HUB, room))).isEqualTo(LessonStatus.ROOM_CHANGE);
    }

    @Test
    void examTypeIsExam() {
        assertThat(TimetableMapper.status(period(null, "ex", HUB, E58))).isEqualTo(LessonStatus.EXAM);
    }

    @Test
    void lessonOutsideGridHasNoUnit() {
        UntisPeriod p = new UntisPeriod(1, LocalDate.of(2026, 11, 23), LocalTime.of(18, 0), LocalTime.of(19, 0),
                List.of(), List.of(), List.of(), List.of(), null, "ls", "Elternabend", null, null, null);
        Lesson l = TimetableMapper.toLesson(p, GRID);
        assertThat(l.unit()).isNull();
        assertThat(l.subject().name()).isEqualTo("Elternabend");
    }
}
