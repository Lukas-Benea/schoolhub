package at.schoolhub.untis;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Datentypen, die die Untis-Schicht nach außen liefert – unabhängig davon, ob real oder Mock. */
public final class UntisModels {

    private UntisModels() {
    }

    public enum LoginType { PASSWORD, SECRET }

    /** Zugangsdaten für einen Untis-Login. {@code secret} ist je nach Typ das Passwort oder das Untis-Secret. */
    public record UntisLogin(String server, String school, String username, String secret, LoginType type) {
        @Override
        public String toString() {
            return "UntisLogin[" + username + "@" + school + ", " + type + "]"; // nie das Secret loggen
        }
    }

    /** Untis-Personentyp: 2 = Lehrkraft, 5 = Schüler:in. */
    public static final int PERSON_TEACHER = 2;
    public static final int PERSON_STUDENT = 5;

    public record UntisSession(String sessionId, int personId, int personType, Integer klasseId,
                               String displayName, String klasseName) {
    }

    /** Verweis auf ein Element einer Stunde. {@code orgId/orgName} ist gesetzt, wenn ursprünglich jemand/etwas anderes geplant war. */
    public record Ref(int id, String name, String longName, Integer orgId, String orgName) {
        public static Ref of(int id, String name, String longName) {
            return new Ref(id, name, longName, null, null);
        }
    }

    /** Eine Stunde, wie getTimetable sie liefert. */
    public record UntisPeriod(long id, LocalDate date, LocalTime start, LocalTime end,
                              List<Ref> klassen, List<Ref> teachers, List<Ref> subjects, List<Ref> rooms,
                              String code, String lessonType, String lessonText, String substText,
                              String info, String activityType) {
    }

    public record Subject(int id, String name, String longName, String backColor) {
    }

    public record Element(int id, String name, String longName) {
    }

    public record TimeUnit(String name, LocalTime start, LocalTime end) {
    }

    /** Eine Abwesenheit aus dem Klassenbuch. {@code excused} = von der Schule als entschuldigt verbucht. */
    public record UntisAbsence(long id, LocalDate startDate, LocalDate endDate, LocalTime startTime, LocalTime endTime,
                               String reason, String text, boolean excused, String excuseStatus) {
    }

    public record RoomInterval(LocalTime start, LocalTime end) {
        public boolean overlaps(LocalTime from, LocalTime to) {
            return start.isBefore(to) && end.isAfter(from);
        }
    }

    public record RoomPlan(String code, String name, boolean known, List<RoomInterval> intervals) {
    }

    public record RoomSchedule(List<TimeUnit> timegrid, List<RoomPlan> rooms) {
    }

    public record MasterData(List<Subject> subjects, List<Element> teachers, List<Element> rooms,
                             List<Element> klassen, List<TimeUnit> timegrid) {
    }
}
