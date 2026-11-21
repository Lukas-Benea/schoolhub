package at.schoolhub.user;

public enum Role {
    SCHUELER, LEHRER, ADMIN;

    /** Untis-Personentyp → App-Rolle (2 = Lehrkraft, sonst Schüler:in). */
    public static Role fromUntisPersonType(int personType) {
        return personType == 2 ? LEHRER : SCHUELER;
    }
}
