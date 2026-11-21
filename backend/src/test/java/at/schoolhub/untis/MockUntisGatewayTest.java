package at.schoolhub.untis;

import at.schoolhub.timetable.LessonStatus;
import at.schoolhub.timetable.TimetableMapper;
import at.schoolhub.untis.UntisModels.LoginType;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.untis.UntisModels.UntisPeriod;
import at.schoolhub.untis.UntisModels.UntisSession;
import at.schoolhub.untis.mock.MockSchool;
import at.schoolhub.untis.mock.MockUntisGateway;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MockUntisGatewayTest {

    private final MockUntisGateway mock = new MockUntisGateway();
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    private static UntisLogin login(String user, String secret, LoginType type) {
        return new UntisLogin("mock", MockSchool.SCHOOL_KEY, user, secret, type);
    }

    @Test
    void studentLoginWithPassword() {
        UntisSession s = mock.authenticate(login("schueler", "demo", LoginType.PASSWORD));
        assertThat(s.personType()).isEqualTo(5);
        assertThat(s.klasseName()).isEqualTo("4BHITM");
        assertThat(s.displayName()).isEqualTo("Mia Gruber");
    }

    @Test
    void loginWithSecret() {
        UntisSession s = mock.authenticate(login("lehrer", "jbsw y3dp ehpk 3pxp", LoginType.SECRET));
        assertThat(s.personType()).isEqualTo(2);
    }

    @Test
    void wrongPasswordFails() {
        assertThatThrownBy(() -> mock.authenticate(login("schueler", "falsch", LoginType.PASSWORD)))
                .extracting(e -> ((UntisException) e).kind())
                .isEqualTo(UntisException.Kind.BAD_CREDENTIALS);
    }

    @Test
    void weekOf4BHITMHasRealisticShapeAndChanges() {
        List<UntisPeriod> week = mock.timetable(login("schueler", "demo", LoginType.PASSWORD), MONDAY, MONDAY.plusDays(6));

        assertThat(week).hasSize(MockSchool.WEEK_PLANS.get("4BHITM").size());
        assertThat(week).allSatisfy(p -> {
            assertThat(p.date().getDayOfWeek()).isNotIn(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
            assertThat(p.klassen().get(0).name()).isEqualTo("4BHITM");
        });
        Set<LessonStatus> statuses = week.stream().map(TimetableMapper::status).collect(Collectors.toSet());
        assertThat(statuses).contains(LessonStatus.NORMAL, LessonStatus.SUBSTITUTION, LessonStatus.CANCELLED,
                LessonStatus.ROOM_CHANGE, LessonStatus.EXAM);
        // jeder Schultag hat mindestens eine Änderung → "Heute" zeigt in der Demo immer etwas
        for (int d = 0; d < 5; d++) {
            LocalDate day = MONDAY.plusDays(d);
            assertThat(week.stream().filter(p -> p.date().equals(day)).map(TimetableMapper::status))
                    .anyMatch(st -> st != LessonStatus.NORMAL);
        }
    }

    @Test
    void isDeterministic() {
        UntisLogin l = login("schueler", "demo", LoginType.PASSWORD);
        assertThat(mock.timetable(l, MONDAY, MONDAY.plusDays(4)))
                .isEqualTo(mock.timetable(l, MONDAY, MONDAY.plusDays(4)));
    }

    @Test
    void teacherSeesOwnLessonsAcrossClasses() {
        List<UntisPeriod> week = mock.timetable(login("lehrer", "demo", LoginType.PASSWORD), MONDAY, MONDAY.plusDays(6));
        assertThat(week).isNotEmpty();
        assertThat(week).allSatisfy(p -> assertThat(p.teachers())
                .anyMatch(t -> t.name().equals("HUB") || "HUB".equals(t.orgName())));
        assertThat(week.stream().map(p -> p.klassen().get(0).name()).distinct().count()).isGreaterThan(1);
    }

    @Test
    void weekendIsEmpty() {
        LocalDate saturday = LocalDate.of(2026, 11, 21);
        assertThat(mock.timetable(login("schueler", "demo", LoginType.PASSWORD), saturday, saturday.plusDays(1))).isEmpty();
    }
}
