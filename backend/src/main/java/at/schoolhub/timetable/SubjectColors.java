package at.schoolhub.timetable;

import java.util.List;

/** Standardfarben, wenn Untis keine liefert und der Benutzer keine gewählt hat. */
public final class SubjectColors {

    public static final List<String> PALETTE = List.of(
            "#4F7CFF", "#30A46C", "#E5484D", "#8E4EC6", "#F76B15", "#12A594",
            "#D6409F", "#0090FF", "#FFB224", "#978365", "#7C66DC", "#29A383");

    private SubjectColors() {
    }

    public static String fallback(String subjectCode) {
        return PALETTE.get(Math.floorMod(subjectCode.hashCode(), PALETTE.size()));
    }

    public static boolean isValid(String color) {
        return color != null && color.matches("^#[0-9a-fA-F]{6}$");
    }
}
