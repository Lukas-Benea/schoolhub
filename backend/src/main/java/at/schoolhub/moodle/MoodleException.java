package at.schoolhub.moodle;

/** Fehler bei der Kommunikation mit Moodle. */
public class MoodleException extends RuntimeException {

    public enum Kind { BAD_CREDENTIALS, INVALID_TOKEN, NOT_ALLOWED, NOT_CONFIGURED, UNAVAILABLE, PROTOCOL }

    private final Kind kind;

    public MoodleException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public MoodleException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    /** Übersetzt Moodle-Fehlercodes in verständliche Meldungen. */
    public static MoodleException fromError(String errorcode, String message) {
        String code = errorcode == null ? "" : errorcode;
        return switch (code) {
            case "invalidlogin" -> new MoodleException(Kind.BAD_CREDENTIALS, "Benutzername oder Passwort für Moodle ist falsch.");
            case "invalidtoken", "accessexception" -> new MoodleException(Kind.INVALID_TOKEN,
                    "Der Moodle-Zugang ist ungültig oder abgelaufen. Bitte neu verbinden.");
            case "enablewsdescription", "servicenotavailable", "webservicesnotenabled" -> new MoodleException(Kind.NOT_CONFIGURED,
                    "Auf dieser Moodle-Seite sind die Web-Services (Moodle-App) nicht aktiviert.");
            case "nopermissions", "requireloginerror" -> new MoodleException(Kind.NOT_ALLOWED,
                    "Moodle erlaubt diese Aktion nicht: " + message);
            default -> new MoodleException(Kind.PROTOCOL, "Moodle meldet: " + (message == null ? code : message));
        };
    }
}
