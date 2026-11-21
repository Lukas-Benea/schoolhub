package at.schoolhub.calendar;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RemindersTest {

    @Test
    void parsesAndNormalizes() {
        assertThat(Reminders.parse("1, 7,3,7")).containsExactly(7, 3, 1);
        assertThat(Reminders.parse("")).isEmpty();
        assertThat(Reminders.parse("x,61,-1,0")).containsExactly(0);
        assertThat(Reminders.format(List.of(1, 14, 3))).isEqualTo("14,3,1");
    }

    @Test
    void validatesBounds() {
        assertThat(Reminders.valid(List.of(0, 60))).isTrue();
        assertThat(Reminders.valid(List.of(61))).isFalse();
        assertThat(Reminders.valid(List.of(1, 2, 3, 4, 5, 6))).isFalse();
        assertThat(Reminders.valid(null)).isFalse();
    }
}
