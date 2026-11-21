package at.schoolhub.calendar;

public enum EventKind {
    SCHULARBEIT("Schularbeit"), TEST("Test"), ABGABE("Abgabe"), TERMIN("Termin");

    private final String label;

    EventKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
