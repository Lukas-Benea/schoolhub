package at.schoolhub.timetable;

public enum LessonStatus {
    NORMAL, SUBSTITUTION, ROOM_CHANGE, CANCELLED, EXAM;

    public String label() {
        return switch (this) {
            case NORMAL -> "Regulär";
            case SUBSTITUTION -> "Vertretung";
            case ROOM_CHANGE -> "Raumänderung";
            case CANCELLED -> "Entfall";
            case EXAM -> "Prüfung";
        };
    }
}
