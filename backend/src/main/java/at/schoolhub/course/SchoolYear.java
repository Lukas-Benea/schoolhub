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

    private static final Pattern FULL_YEAR = Pattern.compile("(?<!\\d)20(\\d{2})\\s*/\\s*(\\d{2})(?!\\d)");
    private static final Pattern SHORT_YEAR = Pattern.compile("(?<!\\d)(\\d{2})\\s*/\\s*(\\d{2})(?!\\d)");
    private static final Pattern PACKED_YEAR = Pattern.compile("(?<!\\d)(\\d{2})(\\d{2})(?!\\d)");
    private static final Pattern CLASS_GRADE = Pattern.compile("(?<![\\p{L}\\d])([1-9])[A-Z]{2,}");
    private static final Pattern GRADE_WORD = Pattern.compile("(?<!\\d)([1-9])\\.\\s*(Klasse|Jahrgang|Jg)", Pattern.CASE_INSENSITIVE);

    /**
     * Schuljahr aus einem Kursnamen, wie Schulen ihre Moodle-Kurse benennen:
     * "AM 3BHITM 2025/26", "GW 4BHITM 2627", "MEDPR_1BHITM_23/24" → Startjahr. Steht kein Schuljahr im Namen, aber eine
     * Klasse ("1BHITM", "4. Klasse"), wird über den eigenen Jahrgang gerechnet. Sonst null.
     */
    public static Integer fromCourseName(String name, int current, Integer ownGrade) {
        if (name == null || name.isBlank()) return null;
        for (Pattern p : new Pattern[]{FULL_YEAR, SHORT_YEAR, PACKED_YEAR}) {
            Matcher m = p.matcher(name);
            while (m.find()) {
                int a = Integer.parseInt(m.group(1));
                int b = Integer.parseInt(m.group(2));
                if (b == (a + 1) % 100 && a >= 10 && a <= 60) {
                    int year = 2000 + a;
                    if (year <= current + 1) return year;
                }
            }
        }
        if (ownGrade != null) {
            Integer grade = null;
            Matcher m = CLASS_GRADE.matcher(name);
            if (m.find()) grade = Integer.parseInt(m.group(1));
            Matcher w = GRADE_WORD.matcher(name);
            if (grade == null && w.find()) grade = Integer.parseInt(w.group(1));
            if (grade != null && grade <= ownGrade) return current - (ownGrade - grade);
        }
        return null;
    }
}
