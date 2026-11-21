package at.schoolhub.classroom;

import at.schoolhub.user.AppUser;
import at.schoolhub.user.AuthSource;
import at.schoolhub.user.Role;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ClassroomSyncTest {

    @Inject
    ClassroomSync sync;

    private AppUser newStudent(String username, String klasse) {
        return QuarkusTransaction.requiringNew().call(() -> {
            AppUser u = new AppUser();
            u.authSource = AuthSource.UNTIS;
            u.school = "sync-test";
            u.username = username;
            u.displayName = username;
            u.role = Role.SCHUELER;
            u.klasse = klasse;
            u.persist();
            return u;
        });
    }

    private List<String> classesOf(Long userId) {
        return QuarkusTransaction.requiringNew().call(() -> ClassroomMember.ofUser(userId).stream()
                .map(m -> Classroom.<Classroom>findById(m.id.classroomId).name).sorted().toList());
    }

    @Test
    void studentJoinsClassroomOfUntisClass() {
        AppUser u = newStudent("sync1", "1AHITM");
        sync.afterLogin(u);
        assertThat(classesOf(u.id)).containsExactly("1AHITM");
    }

    @Test
    void classChangeMovesStudent() {
        AppUser u = newStudent("sync2", "1AHITM");
        sync.afterLogin(u);
        u.klasse = "2AHITM";
        sync.afterLogin(u);
        assertThat(classesOf(u.id)).containsExactly("2AHITM");
    }

    @Test
    void teacherJoinsAllTaughtClassesFromTimetable() {
        // Das Demo-Konto "lehrer" unterrichtet laut Mock-Stundenplan in vier Klassen
        Long id = QuarkusTransaction.requiringNew().call(() ->
                AppUser.find(AuthSource.UNTIS, "htl-demo", "lehrer").orElseThrow().id);
        assertThat(classesOf(id)).contains("2AHIF", "3BHITM", "4AHITM", "4BHITM");
    }

    @Test
    void joiningTwiceKeepsRoleAndHead() {
        QuarkusTransaction.requiringNew().run(() -> {
            Classroom c = sync.ensure("sync-test", "9ZZZ", "Testklasse");
            AppUser t = new AppUser();
            t.authSource = AuthSource.UNTIS;
            t.school = "sync-test";
            t.username = "sync-teacher";
            t.displayName = "T";
            t.role = Role.LEHRER;
            t.persist();
            sync.join(c, t.id, ClassRole.TEACHER, true);
            ClassroomMember again = sync.join(c, t.id, ClassRole.STUDENT, false);
            assertThat(again.role).isEqualTo(ClassRole.TEACHER);
            assertThat(again.head).isTrue();
        });
    }
}
