package at.schoolhub.untis.client;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SchoolYearRangesTest {

    private static final List<LocalDate[]> YEARS = List.of(
            new LocalDate[]{LocalDate.of(2026, 9, 14), LocalDate.of(2027, 9, 12)},
            new LocalDate[]{LocalDate.of(2025, 9, 8), LocalDate.of(2026, 9, 13)});

    @Test
    void splitsAtSchoolYearBoundary() {
        // Fehlstunden ab 1. September: früher -8507, jetzt zwei Abfragen
        var parts = SchoolYearRanges.split(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 23), YEARS);
        assertThat(parts).hasSize(2);
        assertThat(parts.get(0)).containsExactly(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 13));
        assertThat(parts.get(1)).containsExactly(LocalDate.of(2026, 9, 14), LocalDate.of(2026, 12, 23));
    }

    @Test
    void keepsRangeInsideOneYearAndDropsDaysOutsideAnyYear() {
        assertThat(SchoolYearRanges.split(LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 29), YEARS))
                .singleElement().satisfies(r -> assertThat(r).containsExactly(LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 29)));
        assertThat(SchoolYearRanges.split(LocalDate.of(2027, 9, 13), LocalDate.of(2027, 9, 20), YEARS)).isEmpty();
    }

    @Test
    void withoutSchoolYearsTheRangeStays() {
        assertThat(SchoolYearRanges.split(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 23), List.of())).hasSize(1);
    }
}
