package at.schoolhub.user;

public enum AuthSource {
    /** Lokales Konto mit Passwort in SchoolHub (z. B. Admin). */
    LOCAL,
    /** Konto, das über Untis (echt oder Mock) angemeldet wird. */
    UNTIS
}
