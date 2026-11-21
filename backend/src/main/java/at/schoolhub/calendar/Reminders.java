package at.schoolhub.calendar;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Erinnerungstage als Text ("7,3,1") ↔ Liste. Erlaubt sind 0 (am Tag selbst) bis 60 Tage vorher. */
public final class Reminders {

    public static final int MAX_DAYS = 60;
    public static final int MAX_ENTRIES = 5;

    private Reminders() {
    }

    public static List<Integer> parse(String s) {
        if (s == null || s.isBlank()) return List.of();
        return Arrays.stream(s.split(",")).map(String::strip).filter(x -> x.matches("\\d{1,2}"))
                .map(Integer::valueOf).filter(d -> d >= 0 && d <= MAX_DAYS)
                .distinct().sorted((a, b) -> b - a).limit(MAX_ENTRIES).toList();
    }

    /** Normalisiert: absteigend, ohne Doppelte, nur gültige Werte. */
    public static String format(List<Integer> days) {
        if (days == null) return "";
        return parse(days.stream().map(String::valueOf).collect(Collectors.joining(",")))
                .stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    public static boolean valid(List<Integer> days) {
        return days != null && days.size() <= MAX_ENTRIES && days.stream().allMatch(d -> d != null && d >= 0 && d <= MAX_DAYS);
    }
}
