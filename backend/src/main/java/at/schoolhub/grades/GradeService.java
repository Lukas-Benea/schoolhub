package at.schoolhub.grades;

import at.schoolhub.calendar.CalendarEvent;
import at.schoolhub.calendar.EventKind;
import at.schoolhub.classroom.ClassRole;
import at.schoolhub.classroom.Classroom;
import at.schoolhub.classroom.ClassroomMember;
import at.schoolhub.common.ApiException;
import at.schoolhub.grades.GradeDtos.CategoryDto;
import at.schoolhub.grades.GradeDtos.ColumnDto;
import at.schoolhub.grades.GradeDtos.EntryDto;
import at.schoolhub.grades.GradeDtos.GradebookView;
import at.schoolhub.grades.GradeDtos.MyColumn;
import at.schoolhub.grades.GradeDtos.MyGradebook;
import at.schoolhub.grades.GradeDtos.StudentRow;
import at.schoolhub.grades.GradeDtos.Summary;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.Response;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Notenbuch. Alle Methoden laufen in der Transaktion des Aufrufers. */
@ApplicationScoped
public class GradeService {

    static final Set<String> KINDS = Set.of("SCHULARBEIT", "TEST", "ABGABE", "MITARBEIT", "HAUSUEBUNG", "SONSTIGES");
    private static final Collator GERMAN = Collator.getInstance(Locale.GERMAN);

    // ── Zugriff ───────────────────────────────────────────────

    /** Nur die Lehrkraft, der das Notenbuch gehört. Fremde Notenbücher sind "nicht gefunden". */
    public Gradebook own(Long id, AppUser me) {
        Gradebook g = Gradebook.findById(id);
        if (g == null || !g.ownerId.equals(me.id)) throw ApiException.notFound("Dieses Notenbuch gibt es nicht.");
        return g;
    }

    public List<Summary> list(AppUser me) {
        List<Gradebook> books = Gradebook.list("ownerId = ?1 order by title", me.id);
        return books.stream().map(g -> {
            Classroom c = Classroom.findById(g.classroomId);
            return new Summary(g.id, g.classroomId, c == null ? "" : c.name, g.subjectCode, g.title,
                    students(g.classroomId).size(), (int) GradeColumn.count("gradebookId", g.id));
        }).toList();
    }

    public Gradebook create(AppUser me, GradeDtos.CreateRequest req) {
        if (me.role != Role.LEHRER) throw forbidden("Notenbücher führen Lehrkräfte.");
        if (req == null || req.classroomId() == null || req.subjectCode() == null || req.subjectCode().isBlank()) {
            throw ApiException.badRequest("INPUT", "Bitte Klasse und Fach wählen.");
        }
        boolean teaches = ClassroomMember.of(req.classroomId(), me.id).map(m -> m.role == ClassRole.TEACHER).orElse(false);
        if (!teaches) throw forbidden("Du unterrichtest in dieser Klasse nicht.");
        String subject = req.subjectCode().strip();
        if (Gradebook.count("classroomId = ?1 and subjectCode = ?2 and ownerId = ?3", req.classroomId(), subject, me.id) > 0) {
            throw new ApiException(Response.Status.CONFLICT, "EXISTS", "Für diese Klasse und dieses Fach gibt es schon ein Notenbuch.");
        }
        Classroom c = Classroom.findById(req.classroomId());
        Gradebook g = new Gradebook();
        g.classroomId = req.classroomId();
        g.ownerId = me.id;
        g.subjectCode = subject;
        g.title = req.title() == null || req.title().isBlank() ? subject + " " + c.name : req.title().strip();
        g.persist();
        int pos = 0;
        for (var d : List.of(Map.entry("Schularbeiten", 50), Map.entry("Tests und Abgaben", 30), Map.entry("Mitarbeit", 20))) {
            GradeCategory cat = new GradeCategory();
            cat.gradebookId = g.id;
            cat.name = d.getKey();
            cat.weight = d.getValue();
            cat.position = pos++;
            cat.persist();
        }
        return g;
    }

    // ── Ansicht für Lehrkräfte ────────────────────────────────

    public GradebookView view(Gradebook g) {
        GradeCalculator.Key key = GradeCalculator.Key.parse(g.gradeKey);
        List<GradeCategory> cats = categories(g.id);
        List<GradeColumn> cols = columns(g.id);
        Map<Long, GradeColumn> colById = cols.stream().collect(Collectors.toMap(c -> c.id, c -> c));
        List<AppUser> students = students(g.classroomId);
        Map<Long, Map<Long, GradeEntry>> entries = entries(cols);
        Map<Long, GradeFinal> finals = GradeFinal.<GradeFinal>list("id.gradebookId", g.id).stream()
                .collect(Collectors.toMap(f -> f.id.studentId, f -> f));
        List<GradeCalculator.Category> calcCats = cats.stream().map(c -> new GradeCalculator.Category(c.id, c.weight)).toList();

        List<StudentRow> rows = new ArrayList<>();
        Map<Long, List<Integer>> perColumn = new HashMap<>();
        for (AppUser s : students) {
            Map<Long, GradeEntry> mine = entries.getOrDefault(s.id, Map.of());
            Map<Long, EntryDto> dtos = new LinkedHashMap<>();
            List<GradeCalculator.Value> values = new ArrayList<>();
            for (GradeEntry e : mine.values()) {
                GradeColumn col = colById.get(e.id.columnId);
                Integer eff = effective(col, e, key);
                dtos.put(col.id, new EntryDto(e.grade, e.points, e.absent, e.comment, eff));
                Double v = value(col, e, key);
                if (v != null) {
                    values.add(new GradeCalculator.Value(col.categoryId, v, col.weight.doubleValue()));
                    perColumn.computeIfAbsent(col.id, k -> new ArrayList<>()).add((int) Math.round(v * 10));
                }
            }
            GradeCalculator.Result r = GradeCalculator.compute(calcCats, values);
            GradeFinal f = finals.get(s.id);
            rows.add(new StudentRow(s.id, s.displayName, dtos, r.categoryAverages(), r.average(), r.suggestion(),
                    f == null ? null : f.grade, f == null ? null : f.comment));
        }
        Classroom c = Classroom.findById(g.classroomId);
        return new GradebookView(g.id, g.classroomId, c == null ? "" : c.name, g.subjectCode, g.title, g.gradeKey, g.showAverage,
                cats.stream().map(GradeService::dto).toList(),
                cols.stream().map(col -> dto(col, perColumn.get(col.id))).toList(),
                rows);
    }

    // ── Schülersicht ──────────────────────────────────────────

    public List<MyGradebook> mine(AppUser me) {
        List<Long> rooms = ClassroomMember.ofUser(me.id).stream().filter(m -> m.role != ClassRole.TEACHER)
                .map(m -> m.id.classroomId).toList();
        if (rooms.isEmpty()) return List.of();
        List<Gradebook> books = Gradebook.list("classroomId in ?1 order by subjectCode", rooms);
        List<MyGradebook> out = new ArrayList<>();
        for (Gradebook g : books) {
            GradeCalculator.Key key = GradeCalculator.Key.parse(g.gradeKey);
            List<GradeColumn> cols = columns(g.id).stream().filter(c -> c.visibleToStudents).toList();
            if (cols.isEmpty()) continue;
            List<GradeCategory> cats = categories(g.id);
            Map<Long, GradeEntry> mine = entries(cols).getOrDefault(me.id, Map.of());
            List<GradeCalculator.Value> values = new ArrayList<>();
            List<MyColumn> myCols = new ArrayList<>();
            for (GradeColumn col : cols) {
                GradeEntry e = mine.get(col.id);
                Double v = e == null ? null : value(col, e, key);
                if (v != null) values.add(new GradeCalculator.Value(col.categoryId, v, col.weight.doubleValue()));
                myCols.add(new MyColumn(col.id, col.categoryId, col.name, col.kind, col.scale, col.maxPoints, col.weight, col.date,
                        e == null ? null : new EntryDto(e.grade, e.points, e.absent, e.comment, effective(col, e, key))));
            }
            GradeCalculator.Result r = GradeCalculator.compute(
                    cats.stream().map(c -> new GradeCalculator.Category(c.id, c.weight)).toList(), values);
            AppUser teacher = AppUser.findById(g.ownerId);
            out.add(new MyGradebook(g.id, g.subjectCode, g.title, teacher == null ? "" : teacher.displayName, g.gradeKey,
                    cats.stream().map(GradeService::dto).toList(), myCols,
                    g.showAverage ? r.average() : null, g.showAverage ? r.suggestion() : null, g.showAverage));
        }
        return out;
    }

    // ── Bearbeiten ────────────────────────────────────────────

    public void settings(Gradebook g, GradeDtos.SettingsRequest req) {
        if (req.title() != null && !req.title().isBlank()) g.title = clip(req.title().strip(), 120);
        if (req.gradeKey() != null) {
            try {
                g.gradeKey = GradeCalculator.Key.parse(req.gradeKey()).format();
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("KEY", e.getMessage());
            }
        }
        if (req.showAverage() != null) g.showAverage = req.showAverage();
    }

    public GradeCategory saveCategory(Gradebook g, Long id, GradeDtos.CategoryRequest req) {
        if (req == null || req.name() == null || req.name().isBlank()) throw ApiException.badRequest("NAME", "Bitte einen Namen eingeben.");
        if (req.weight() == null || req.weight() < 0 || req.weight() > 100) throw ApiException.badRequest("WEIGHT", "Gewicht zwischen 0 und 100.");
        GradeCategory c = id == null ? new GradeCategory() : category(g, id);
        if (id == null) {
            c.gradebookId = g.id;
            c.position = (int) GradeCategory.count("gradebookId", g.id);
        }
        c.name = clip(req.name().strip(), 80);
        c.weight = req.weight();
        c.persist();
        return c;
    }

    public void deleteCategory(Gradebook g, Long id) {
        GradeCategory c = category(g, id);
        if (GradeColumn.count("categoryId", c.id) > 0) {
            throw new ApiException(Response.Status.CONFLICT, "NOT_EMPTY", "In diesem Bereich gibt es noch Leistungen. Verschiebe oder lösche sie zuerst.");
        }
        if (GradeCategory.count("gradebookId", g.id) <= 1) throw ApiException.badRequest("LAST", "Ein Bereich muss bleiben.");
        c.delete();
    }

    public GradeColumn saveColumn(Gradebook g, Long id, GradeDtos.ColumnRequest req) {
        if (req == null) throw ApiException.badRequest("INPUT", "Angaben fehlen.");
        GradeColumn col = id == null ? new GradeColumn() : column(g, id);
        if (id == null) {
            col.gradebookId = g.id;
            col.position = (int) GradeColumn.count("gradebookId", g.id);
        }
        CalendarEvent ev = null;
        if (req.calendarEventId() != null) {
            ev = CalendarEvent.findById(req.calendarEventId());
            if (ev == null || ev.scope != CalendarEvent.Scope.CLASS || !g.classroomId.equals(ev.classroomId)) {
                throw ApiException.badRequest("EVENT", "Dieser Termin gehört nicht zu dieser Klasse.");
            }
        }
        String name = req.name() != null && !req.name().isBlank() ? req.name().strip() : ev != null ? ev.title : null;
        if (name == null) throw ApiException.badRequest("NAME", "Bitte einen Namen eingeben.");
        String kind = req.kind() != null ? req.kind() : ev != null ? kindOf(ev.kind) : "SONSTIGES";
        if (!KINDS.contains(kind)) throw ApiException.badRequest("KIND", "Unbekannte Art.");
        String scale = req.scale() == null ? "GRADE" : req.scale();
        if (!scale.equals("GRADE") && !scale.equals("POINTS")) throw ApiException.badRequest("SCALE", "Skala ist GRADE oder POINTS.");
        if (scale.equals("POINTS") && (req.maxPoints() == null || req.maxPoints().signum() <= 0)) {
            throw ApiException.badRequest("MAX", "Bitte die erreichbaren Punkte angeben.");
        }
        Long categoryId = req.categoryId() != null ? category(g, req.categoryId()).id : col.categoryId;
        if (categoryId == null) throw ApiException.badRequest("CATEGORY", "Bitte einen Bereich wählen.");
        BigDecimal weight = req.weight() == null ? BigDecimal.ONE : req.weight();
        if (weight.signum() <= 0 || weight.compareTo(BigDecimal.TEN) > 0) throw ApiException.badRequest("WEIGHT", "Gewicht zwischen 0,1 und 10.");
        if (id != null && !scale.equals(col.scale) && GradeEntry.count("id.columnId", col.id) > 0) {
            throw ApiException.badRequest("SCALE", "Die Skala lässt sich nicht ändern, sobald Noten eingetragen sind.");
        }
        col.categoryId = categoryId;
        col.name = clip(name, 120);
        col.kind = kind;
        col.scale = scale;
        col.maxPoints = scale.equals("POINTS") ? req.maxPoints() : null;
        col.weight = weight;
        col.date = req.date() != null ? req.date() : ev != null ? ev.date : col.date;
        col.calendarEventId = ev != null ? ev.id : req.calendarEventId() == null && id != null ? col.calendarEventId : null;
        if (req.visibleToStudents() != null) col.visibleToStudents = req.visibleToStudents();
        col.persist();
        return col;
    }

    public void deleteColumn(Gradebook g, Long id) {
        column(g, id).delete();
    }

    public void saveEntries(Gradebook g, List<GradeDtos.EntryRequest> list) {
        if (list == null || list.isEmpty()) return;
        if (list.size() > 2000) throw ApiException.badRequest("TOO_MANY", "Zu viele Einträge auf einmal.");
        Set<Long> studentIds = students(g.classroomId).stream().map(u -> u.id).collect(Collectors.toSet());
        Map<Long, GradeColumn> cols = columns(g.id).stream().collect(Collectors.toMap(c -> c.id, c -> c));
        for (GradeDtos.EntryRequest r : list) {
            GradeColumn col = cols.get(r.columnId());
            if (col == null) throw ApiException.badRequest("COLUMN", "Unbekannte Leistung.");
            if (!studentIds.contains(r.studentId())) throw ApiException.badRequest("STUDENT", "Unbekannte Schülerin bzw. unbekannter Schüler.");
            BigDecimal grade = r.grade() == null ? null : r.grade().setScale(1, RoundingMode.HALF_UP);
            BigDecimal points = r.points() == null ? null : r.points().setScale(1, RoundingMode.HALF_UP);
            if (col.scale.equals("GRADE")) {
                points = null;
                if (grade != null && (grade.compareTo(BigDecimal.ONE) < 0 || grade.compareTo(BigDecimal.valueOf(5)) > 0)) {
                    throw ApiException.badRequest("GRADE", "Noten von 1 bis 5.");
                }
            } else {
                grade = null;
                if (points != null && (points.signum() < 0 || points.compareTo(col.maxPoints) > 0)) {
                    throw ApiException.badRequest("POINTS", "Punkte von 0 bis " + col.maxPoints.stripTrailingZeros().toPlainString() + ".");
                }
            }
            String comment = r.comment() == null || r.comment().isBlank() ? null : clip(r.comment().strip(), 500);
            GradeEntry.Key key = new GradeEntry.Key(col.id, r.studentId());
            GradeEntry e = GradeEntry.findById(key);
            if (grade == null && points == null && !r.absent() && comment == null) {
                if (e != null) e.delete();
                continue;
            }
            if (e == null) {
                e = new GradeEntry();
                e.id = key;
            }
            e.grade = grade;
            e.points = points;
            e.absent = r.absent();
            e.comment = comment;
            e.updatedAt = java.time.Instant.now();
            e.persist();
        }
    }

    public void saveFinal(Gradebook g, Long studentId, GradeDtos.FinalRequest req) {
        if (students(g.classroomId).stream().noneMatch(u -> u.id.equals(studentId))) throw ApiException.notFound("Unbekannte Schülerin bzw. unbekannter Schüler.");
        Integer grade = req == null ? null : req.grade();
        if (grade != null && (grade < 1 || grade > 5)) throw ApiException.badRequest("GRADE", "Note von 1 bis 5.");
        GradeFinal.Key key = new GradeFinal.Key(g.id, studentId);
        GradeFinal f = GradeFinal.findById(key);
        String comment = req == null || req.comment() == null || req.comment().isBlank() ? null : clip(req.comment().strip(), 500);
        if (grade == null && comment == null) {
            if (f != null) f.delete();
            return;
        }
        if (f == null) {
            f = new GradeFinal();
            f.id = key;
        }
        f.grade = grade;
        f.comment = comment;
        f.persist();
    }

    /** Klassentermine (Schularbeit, Test, Abgabe), die man als Leistung übernehmen kann. */
    public List<GradeDtos.EventOption> events(Gradebook g) {
        List<Long> used = GradeColumn.<GradeColumn>list("gradebookId = ?1 and calendarEventId is not null", g.id).stream()
                .map(c -> c.calendarEventId).toList();
        List<CalendarEvent> list = CalendarEvent.list("scope = ?1 and classroomId = ?2 and kind <> ?3 order by date",
                CalendarEvent.Scope.CLASS, g.classroomId, EventKind.TERMIN);
        return list.stream()
                .filter(e -> e.subjectCode == null || e.subjectCode.equals(g.subjectCode))
                .filter(e -> !used.contains(e.id))
                .map(e -> new GradeDtos.EventOption(e.id, e.title, e.kind.name(), e.date, e.subjectCode)).toList();
    }

    /** CSV für Excel (Semikolon, UTF-8 mit BOM, Dezimalkomma). */
    public String csv(Gradebook g) {
        GradebookView v = view(g);
        Map<Long, String> catNames = v.categories().stream().collect(Collectors.toMap(CategoryDto::id, CategoryDto::name));
        StringBuilder sb = new StringBuilder("﻿");
        List<String> head = new ArrayList<>(List.of("Name"));
        v.columns().forEach(c -> head.add(c.name() + " (" + catNames.get(c.categoryId()) + (c.scale().equals("POINTS")
                ? ", " + c.maxPoints().stripTrailingZeros().toPlainString() + " P." : "") + ")"));
        v.categories().forEach(c -> head.add("Ø " + c.name() + " (" + c.weight() + " %)"));
        head.addAll(List.of("Ø gesamt", "Vorschlag", "Note"));
        sb.append(head.stream().map(GradeService::csvCell).collect(Collectors.joining(";"))).append("\r\n");
        for (StudentRow r : v.students()) {
            List<String> row = new ArrayList<>(List.of(r.name()));
            for (ColumnDto c : v.columns()) {
                EntryDto e = r.entries().get(c.id());
                row.add(e == null ? "" : e.absent() ? "fehlt"
                        : c.scale().equals("POINTS") ? (e.points() == null ? "" : num(e.points().doubleValue()) + " (" + e.effective() + ")")
                        : e.grade() == null ? "" : num(e.grade().doubleValue()));
            }
            v.categories().forEach(c -> row.add(r.categoryAverages().get(c.id()) == null ? "" : num(r.categoryAverages().get(c.id()))));
            row.add(r.average() == null ? "" : num(r.average()));
            row.add(r.suggestion() == null ? "" : String.valueOf(r.suggestion()));
            row.add(r.finalGrade() == null ? "" : String.valueOf(r.finalGrade()));
            sb.append(row.stream().map(GradeService::csvCell).collect(Collectors.joining(";"))).append("\r\n");
        }
        return sb.toString();
    }

    // ── Hilfen ────────────────────────────────────────────────

    static Integer effective(GradeColumn col, GradeEntry e, GradeCalculator.Key key) {
        Double v = value(col, e, key);
        return v == null ? null : (int) Math.round(Math.ceil(v - 0.5));
    }

    /** Note (1–5) einer Eintragung, {@code null} wenn sie nicht zählt. */
    static Double value(GradeColumn col, GradeEntry e, GradeCalculator.Key key) {
        if (e.absent) return null;
        if ("POINTS".equals(col.scale)) {
            if (e.points == null || col.maxPoints == null) return null;
            return (double) key.gradeFor(e.points.doubleValue() * 100 / col.maxPoints.doubleValue());
        }
        return e.grade == null ? null : e.grade.doubleValue();
    }

    List<AppUser> students(Long classroomId) {
        return ClassroomMember.ofClassroom(classroomId).stream().filter(m -> m.role != ClassRole.TEACHER).map(m -> m.user)
                .sorted(Comparator.comparing((AppUser u) -> lastName(u.displayName), GERMAN).thenComparing(u -> u.displayName, GERMAN))
                .toList();
    }

    private static List<GradeCategory> categories(Long gradebookId) {
        return GradeCategory.list("gradebookId = ?1 order by position, id", gradebookId);
    }

    private static List<GradeColumn> columns(Long gradebookId) {
        return GradeColumn.list("gradebookId = ?1 order by coalesce(date, cast('9999-12-31' as date)), position, id", gradebookId);
    }

    private static Map<Long, Map<Long, GradeEntry>> entries(List<GradeColumn> cols) {
        if (cols.isEmpty()) return Map.of();
        List<GradeEntry> list = GradeEntry.list("id.columnId in ?1", cols.stream().map(c -> c.id).toList());
        Map<Long, Map<Long, GradeEntry>> out = new HashMap<>();
        for (GradeEntry e : list) out.computeIfAbsent(e.id.studentId, k -> new HashMap<>()).put(e.id.columnId, e);
        return out;
    }

    private GradeCategory category(Gradebook g, Long id) {
        GradeCategory c = GradeCategory.findById(id);
        if (c == null || !c.gradebookId.equals(g.id)) throw ApiException.notFound("Bereich nicht gefunden.");
        return c;
    }

    private GradeColumn column(Gradebook g, Long id) {
        GradeColumn c = GradeColumn.findById(id);
        if (c == null || !c.gradebookId.equals(g.id)) throw ApiException.notFound("Leistung nicht gefunden.");
        return c;
    }

    private static CategoryDto dto(GradeCategory c) {
        return new CategoryDto(c.id, c.name, c.weight, c.position);
    }

    private static ColumnDto dto(GradeColumn c, List<Integer> values) {
        Double avg = values == null || values.isEmpty() ? null
                : GradeCalculator.round2(values.stream().mapToInt(Integer::intValue).average().orElse(0) / 10);
        return new ColumnDto(c.id, c.categoryId, c.name, c.kind, c.scale, c.maxPoints, c.weight, c.date, c.calendarEventId,
                c.visibleToStudents, c.position, avg);
    }

    private static String kindOf(EventKind k) {
        return switch (k) {
            case SCHULARBEIT -> "SCHULARBEIT";
            case TEST -> "TEST";
            case ABGABE -> "ABGABE";
            default -> "SONSTIGES";
        };
    }

    private static String lastName(String n) {
        int i = n.lastIndexOf(' ');
        return i < 0 ? n : n.substring(i + 1);
    }

    private static String clip(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static String num(double d) {
        String s = d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(GradeCalculator.round2(d));
        return s.replace('.', ',');
    }

    private static String csvCell(String s) {
        String v = s == null ? "" : s;
        if (v.startsWith("=") || v.startsWith("+") || v.startsWith("-") || v.startsWith("@")) v = "'" + v; // keine Formeln in Excel
        return v.contains(";") || v.contains("\"") || v.contains("\n") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    private static ApiException forbidden(String msg) {
        return new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", msg);
    }
}
