package at.schoolhub.extras;

import at.schoolhub.ical.IcalWriter;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class IcalWriterTest {

    @Test
    void escapesFoldsAndConvertsToUtc() {
        IcalWriter w = new IcalWriter("Test", Instant.parse("2026-11-21T10:00:00Z"));
        w.timed("a", "Mathe; Test, Kapitel 3", "E58", "Zeile 1\nZeile 2 " + "äöü".repeat(40),
                LocalDate.of(2026, 11, 24), LocalTime.of(8, 0), LocalTime.of(8, 50), ZoneId.of("Europe/Vienna"), false);
        w.allDay("b", "Wandertag", null, LocalDate.of(2026, 12, 3));
        String s = w.build();
        assertThat(s).contains("SUMMARY:Mathe\\; Test\\, Kapitel 3")
                .contains("DTSTART:20261124T070000Z") // 8:00 Wien = 7:00 UTC
                .contains("DTSTART;VALUE=DATE:20261203")
                .contains("DTEND;VALUE=DATE:20261204")
                .contains("Zeile 1\\nZeile 2");
        assertThat(s.split("\r\n")).allMatch(l -> l.getBytes(StandardCharsets.UTF_8).length <= 75);
        // Entfalten ergibt wieder den Originaltext
        String unfolded = s.replace("\r\n ", "");
        assertThat(unfolded).contains("äöü".repeat(40));
    }
}
