package at.schoolhub.untis.client;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * WebUntis lehnt Abfragen ab, die über zwei Schuljahre reichen (-8507). In Oberösterreich beginnt das
 * Untis-Schuljahr erst Mitte September – eine Abfrage ab 1. September trifft also zwei Schuljahre.
 * Diese Klasse teilt einen Zeitraum an den Schuljahresgrenzen; Tage außerhalb jedes Schuljahrs (Ferien) fallen weg.
 */
public final class SchoolYearRanges {

    private SchoolYearRanges() {
    }

    /** {@code years}: Start und Ende je Schuljahr. Ohne Schuljahre bleibt der Zeitraum unverändert. */
    public static List<LocalDate[]> split(LocalDate from, LocalDate to, List<LocalDate[]> years) {
        if (years == null || years.isEmpty()) return List.<LocalDate[]>of(new LocalDate[]{from, to});
        List<LocalDate[]> out = new ArrayList<>();
        years.stream().sorted(Comparator.comparing(y -> y[0])).forEach(y -> {
            LocalDate start = from.isAfter(y[0]) ? from : y[0];
            LocalDate end = to.isBefore(y[1]) ? to : y[1];
            if (!start.isAfter(end)) out.add(new LocalDate[]{start, end});
        });
        return out;
    }
}
