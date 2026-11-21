package at.schoolhub.timetable;

import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableDtos.PlacedRef;
import at.schoolhub.timetable.TimetableDtos.SubjectRef;
import at.schoolhub.untis.UntisModels.Ref;
import at.schoolhub.untis.UntisModels.TimeUnit;
import at.schoolhub.untis.UntisModels.UntisPeriod;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Übersetzt rohe Untis-Stunden in das Format der App (Status, Schlüssel, Zeitraster-Einheit). */
public final class TimetableMapper {

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");

    private TimetableMapper() {
    }

    public static Lesson toLesson(UntisPeriod p, List<TimeUnit> timegrid) {
        SubjectRef subject = p.subjects().isEmpty()
                ? new SubjectRef(fallbackCode(p), p.lessonText() != null ? p.lessonText() : "Sonstiges")
                : new SubjectRef(p.subjects().get(0).name(), p.subjects().get(0).longName());
        LessonStatus status = status(p);
        String unit = timegrid.stream()
                .filter(u -> !p.start().isBefore(u.start()) && p.start().isBefore(u.end()))
                .map(TimeUnit::name).findFirst().orElse(null);
        return new Lesson(
                lessonKey(p, subject.code()),
                p.id(),
                p.date(), p.start(), p.end(), unit,
                subject,
                p.teachers().stream().map(TimetableMapper::placed).toList(),
                p.rooms().stream().map(TimetableMapper::placed).toList(),
                p.klassen().stream().map(Ref::name).toList(),
                status, status.label(),
                blankToNull(p.lessonText()), blankToNull(p.substText()), blankToNull(p.info()),
                null, null, null, null);
    }

    /**
     * Status-Regeln (in dieser Reihenfolge):
     * {@code code=cancelled} → Entfall · Prüfung (lstype "ex" oder Aktivität "Prüfung") →
     * Lehrkraft mit {@code orgid} oder {@code code=irregular} → Vertretung · Raum mit {@code orgid} → Raumänderung.
     */
    public static LessonStatus status(UntisPeriod p) {
        if ("cancelled".equalsIgnoreCase(p.code())) return LessonStatus.CANCELLED;
        boolean exam = "ex".equalsIgnoreCase(p.lessonType())
                || (p.activityType() != null && p.activityType().toLowerCase(Locale.ROOT).contains("prüfung"));
        if (exam) return LessonStatus.EXAM;
        boolean teacherChanged = p.teachers().stream().anyMatch(t -> t.orgId() != null && t.orgId() != t.id());
        if (teacherChanged || "irregular".equalsIgnoreCase(p.code())) {
            boolean roomOnly = !teacherChanged && p.rooms().stream().anyMatch(r -> r.orgId() != null);
            return roomOnly ? LessonStatus.ROOM_CHANGE : LessonStatus.SUBSTITUTION;
        }
        if (p.rooms().stream().anyMatch(r -> r.orgId() != null && r.orgId() != r.id())) return LessonStatus.ROOM_CHANGE;
        return LessonStatus.NORMAL;
    }

    /** Stabiler Schlüssel für Notizen: Datum, Startzeit, Fach – z. B. {@code 2026-11-23_0800_POS}. */
    public static String lessonKey(UntisPeriod p, String subjectCode) {
        return p.date() + "_" + p.start().format(HHMM) + "_" + subjectCode;
    }

    private static PlacedRef placed(Ref r) {
        String name = r.longName() == null || r.longName().isBlank() ? r.name() : r.longName();
        String original = r.orgId() != null && r.orgId() != r.id() ? r.orgName() : null;
        return new PlacedRef(r.name(), name, original);
    }

    private static String fallbackCode(UntisPeriod p) {
        return "X" + p.id();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
