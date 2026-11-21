package at.schoolhub.today;

import at.schoolhub.TestAuth;
import at.schoolhub.TestTime;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class TodayServiceTest {

    private ValidatableResponse today(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona)).get("/api/today").then().statusCode(200);
    }

    @Test
    void duringSchoolDayShowsCurrentAndNextLesson() {
        TestTime.install(LocalDateTime.of(2026, 11, 24, 10, 0)); // Dienstag, 3. Stunde
        today("schueler")
                .body("date", is("2026-11-24"))
                .body("isToday", is(true))
                .body("lessons.size()", greaterThan(4))
                .body("next", notNullValue())
                .body("next.start", greaterThan("10:00"))
                .body("changes.size()", greaterThan(0))
                .body("summary.firstStart", is("08:00:00"));
    }

    @Test
    void onWeekendShowsMonday() {
        TestTime.install(LocalDateTime.of(2026, 11, 21, 12, 0)); // Samstag
        today("schueler")
                .body("date", is("2026-11-23"))
                .body("isToday", is(false))
                .body("current", nullValue());
    }

    @Test
    void afterSchoolShowsNextDay() {
        TestTime.install(LocalDateTime.of(2026, 11, 24, 20, 0)); // Dienstagabend
        today("schueler")
                .body("date", is("2026-11-25"))
                .body("isToday", is(false))
                .body("schoolOverToday", is(true));
    }

    @Test
    void adminWithoutUntisGetsEmptyDay() {
        TestTime.install(LocalDateTime.of(2026, 11, 24, 10, 0));
        today("admin")
                .body("untisConnected", is(false))
                .body("lessons", empty());
    }
}
