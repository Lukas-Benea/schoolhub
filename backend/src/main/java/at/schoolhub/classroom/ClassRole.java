package at.schoolhub.classroom;

/** Rolle innerhalb eines Klassenraums (unabhängig von der App-Rolle). */
public enum ClassRole {
    TEACHER, CLASS_REP, STUDENT;

    public String label() {
        return switch (this) {
            case TEACHER -> "Lehrkraft";
            case CLASS_REP -> "Klassensprecher:in";
            case STUDENT -> "Schüler:in";
        };
    }
}
