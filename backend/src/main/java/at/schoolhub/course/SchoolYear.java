package at.schoolhub.course;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Schuljahr-Logik: Ein Schuljahr beginnt im September und wird über sein Startjahr geführt (2026 = 2026/27). */
public final class SchoolYear {

    private static final Pattern LEADING_DIGITS = Pattern.compile("^(\\d{1,2})");

    private SchoolYear() {
    }

    public static int of(LocalDate date) {
        return date.getMonthValue() >= 9 ? date.getYear() : date.getYear() - 1;
    }

    public static String label(int startYear) {
        return startYear + "/" + String.format("%02d", (startYear + 1) % 100);
    }

    /** Jahrgang aus dem Klassennamen: "4BHITM" → 4, sonst null. */
    public static Integer gradeOf(String klasse) {
        if (klasse == null) return null;
        Matcher m = LEADING_DIGITS.matcher(klasse.strip());
        if (!m.find()) return null;
        int n = Integer.parseInt(m.group(1));
        return n >= 1 && n <= 13 ? n : null;
    }
}
