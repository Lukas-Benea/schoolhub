package at.schoolhub.grades;

import at.schoolhub.grades.GradeCalculator.Category;
import at.schoolhub.grades.GradeCalculator.Key;
import at.schoolhub.grades.GradeCalculator.Value;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GradeCalculatorTest {

    private static final List<Category> CATS = List.of(new Category(1, 50), new Category(2, 30), new Category(3, 20));

    @Test
    void keyConvertsPercent() {
        Key k = Key.parse("89,76,63,50");
        assertThat(k.gradeFor(100)).isEqualTo(1);
        assertThat(k.gradeFor(89)).isEqualTo(1);
        assertThat(k.gradeFor(88.9)).isEqualTo(2);
        assertThat(k.gradeFor(50)).isEqualTo(4);
        assertThat(k.gradeFor(49.9)).isEqualTo(5);
        assertThatThrownBy(() -> Key.parse("50,60,70,80")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Key.parse("abc")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void weightedAverageOverCategories() {
        // SA: 3 · Tests: (2 + 1) / 2 = 1,5 · Mitarbeit: 2  →  (3·50 + 1,5·30 + 2·20) / 100 = 2,35
        var r = GradeCalculator.compute(CATS, List.of(
                new Value(1, 3, 1), new Value(2, 2, 1), new Value(2, 1, 1), new Value(3, 2, 1)));
        assertThat(r.categoryAverages()).containsEntry(1L, 3.0).containsEntry(2L, 1.5).containsEntry(3L, 2.0);
        assertThat(r.average()).isEqualTo(2.35);
        assertThat(r.suggestion()).isEqualTo(2);
    }

    @Test
    void emptyCategoriesDoNotCount() {
        var r = GradeCalculator.compute(CATS, List.of(new Value(3, 1, 1), new Value(2, 3, 1)));
        // nur Tests (30) und Mitarbeit (20): (3·30 + 1·20) / 50 = 2,2
        assertThat(r.average()).isEqualTo(2.2);
        assertThat(GradeCalculator.compute(CATS, List.of()).average()).isNull();
    }

    @Test
    void columnWeightsWithinCategory() {
        var r = GradeCalculator.compute(CATS, List.of(new Value(2, 1, 2), new Value(2, 4, 1)));
        assertThat(r.categoryAverages().get(2L)).isEqualTo(2.0);
    }

    @Test
    void roundingFavoursStudents() {
        assertThat(GradeCalculator.suggestion(2.5)).isEqualTo(2);
        assertThat(GradeCalculator.suggestion(2.51)).isEqualTo(3);
        assertThat(GradeCalculator.suggestion(1.0)).isEqualTo(1);
        assertThat(GradeCalculator.suggestion(4.6)).isEqualTo(5);
    }

    @Test
    void requiredGradeForTarget() {
        // Tests 2, Mitarbeit 2 – was braucht man bei der Schularbeit (50 %) für eine 2?
        List<Value> now = List.of(new Value(2, 2, 1), new Value(3, 2, 1));
        assertThat(GradeCalculator.required(CATS, now, 1, 1, 2)).isEqualTo(3); // (3·50+2·50)/100 = 2,5 → 2
        assertThat(GradeCalculator.required(CATS, now, 1, 1, 1)).isEqualTo(1); // nur mit einer 1: 1,5 → 1
        assertThat(GradeCalculator.required(List.of(new Category(1, 50), new Category(2, 50)),
                List.of(new Value(2, 5, 1)), 1, 1, 1)).isNull(); // mit 5 in Tests unmöglich
    }
}
