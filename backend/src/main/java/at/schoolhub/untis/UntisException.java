package at.schoolhub.untis;

/** Fehler bei der Kommunikation mit WebUntis (oder dem Mock). */
public class UntisException extends RuntimeException {

    public enum Kind { BAD_CREDENTIALS, SESSION_EXPIRED, NO_RIGHT, NOT_CONFIGURED, UNAVAILABLE, PROTOCOL }

    private final Kind kind;
    private final Integer code;

    public UntisException(Kind kind, Integer code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public UntisException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.code = null;
    }

    public Kind kind() {
        return kind;
    }

    public Integer code() {
        return code;
    }

    /** Übersetzt die bekannten JSON-RPC-Fehlercodes von WebUntis. */
    public static UntisException fromRpcError(int code, String message) {
        return switch (code) {
            case -8504 -> new UntisException(Kind.BAD_CREDENTIALS, code, "Benutzername, Passwort oder Secret ist falsch.");
            case -8520 -> new UntisException(Kind.SESSION_EXPIRED, code, "Die Untis-Sitzung ist abgelaufen.");
            case -8509 -> new UntisException(Kind.NO_RIGHT, code, "Für diese Abfrage fehlen in Untis die Rechte.");
            default -> new UntisException(Kind.PROTOCOL, code, "WebUntis meldet: " + message);
        };
    }
}
