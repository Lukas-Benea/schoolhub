package at.schoolhub.classroom;

import at.schoolhub.common.TimeProvider;
import at.schoolhub.timetable.TimetableDtos.Lesson;
import at.schoolhub.timetable.TimetableService;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Hält Klassenräume und Mitgliedschaften mit Untis in Sync.
 * <ul>
 *   <li>Schüler:innen gehören zum Klassenraum ihrer Untis-Klasse. Wechselt die Klasse, wechselt der Raum.</li>
 *   <li>Lehrkräfte gehören zu allen Klassen, die sie in den nächsten vier Wochen laut Stundenplan unterrichten.
 *       Einmal hinzugefügt, bleiben sie Mitglied (z. B. über Ferien hinweg).</li>
 * </ul>
 * Untis gibt Schülerkonten keine Klassenlisten. Im echten Modus erscheinen Mitglieder deshalb,
 * sobald sie sich das erste Mal bei SchoolHub anmelden.
 */
@ApplicationScoped
public class ClassroomSync {

    private static final Logger LOG = Logger.getLogger(ClassroomSync.class);

    @Inject
    TimetableService timetable;
    @Inject
    TimeProvider time;

    /** Wird nach jedem Untis-Login aufgerufen. Fehler hier dürfen den Login nicht verhindern. */
    public void afterLogin(AppUser user) {
        try {
            if (user.role == Role.LEHRER) {
                LocalDate today = time.today();
                List<Lesson> lessons = timetable.timetable(user.id, today, today.plusDays(27)).lessons();
                Set<String> klassen = new TreeSet<>();
                lessons.forEach(l -> klassen.addAll(l.klassen()));
                QuarkusTransaction.requiringNew().run(() -> {
                    for (String k : klassen) {
                        join(ensure(user.school, k, null), user.id, ClassRole.TEACHER, false);
                    }
                });
            } else if (user.role == Role.SCHUELER && user.klasse != null) {
                QuarkusTransaction.requiringNew().run(() -> joinAsStudent(user, user.klasse));
            }
        } catch (RuntimeException e) {
            LOG.warnf("Klassenräume für %s nicht aktualisiert: %s", user.username, e.getMessage());
        }
    }

    /** Muss in einer Transaktion laufen. */
    public Classroom ensure(String school, String name, String longName) {
        Classroom c = Classroom.find(school, name).orElseGet(() -> {
            Classroom n = new Classroom();
            n.school = school;
            n.name = name;
            return n;
        });
        if (longName != null && !longName.isBlank()) c.longName = longName;
        c.persist();
        return c;
    }

    /** Muss in einer Transaktion laufen. Eine bestehende Rolle wird nur von Schüler:in zu Lehrkraft geändert. */
    public ClassroomMember join(Classroom c, Long userId, ClassRole role, boolean head) {
        ClassroomMember m = ClassroomMember.of(c.id, userId).orElse(null);
        if (m == null) {
            m = new ClassroomMember();
            m.id = new ClassroomMember.Key(c.id, userId);
            m.role = role;
        } else if (role == ClassRole.TEACHER) {
            m.role = ClassRole.TEACHER;
        }
        m.head = m.head || head;
        m.persist();
        return m;
    }

    /** Muss in einer Transaktion laufen. Entfernt alte Klassen derselben Schule (Klassenwechsel). */
    public void joinAsStudent(AppUser user, String klasse) {
        Classroom c = ensure(user.school, klasse, null);
        join(c, user.id, ClassRole.STUDENT, false);
        for (ClassroomMember m : ClassroomMember.ofUser(user.id)) {
            if (!m.id.classroomId.equals(c.id) && m.role != ClassRole.TEACHER) {
                Classroom other = Classroom.findById(m.id.classroomId);
                if (other != null && other.school.equals(user.school)) m.delete();
            }
        }
    }
}
