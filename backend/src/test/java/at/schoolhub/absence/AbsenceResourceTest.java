package at.schoolhub.absence;

import at.schoolhub.TestAuth;
import at.schoolhub.TestTime;
import at.schoolhub.untis.UntisCache;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.AuthSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class AbsenceResourceTest {

    @Inject
    UntisCache cache;
    private String token;

    @BeforeEach
    void setUp() {
        TestTime.install(LocalDateTime.of(2026, 11, 21, 10, 0)); // Samstag
        token = TestAuth.demoToken("schueler");
        Long id = QuarkusTransaction.requiringNew().call(() -> AppUser.find(AuthSource.UNTIS, "htl-demo", "schueler").orElseThrow().id);
        cache.evictUser(id);
    }

    @Test
    void listsAbsencesWithDeadlines() {
        given().auth().oauth2(token).get("/api/absences").then()
                .statusCode(200)
                .body("supported", is(true))
                .body("deadlineDays", is(7))
                .body("from", is("2026-09-01"))
                .body("summary.total", is(5))
                .body("summary.open", is(2))
                .body("summary.excused", is(3))
                // Krank Mi + Do → zurück Fr → Frist Fr + 7
                .body("absences.find { it.startDate == '2026-11-18' }.endDate", is("2026-11-19"))
                .body("absences.find { it.startDate == '2026-11-18' }.returnDate", is("2026-11-20"))
                .body("absences.find { it.startDate == '2026-11-18' }.deadline", is("2026-11-27"))
                .body("absences.find { it.startDate == '2026-11-18' }.daysLeft", is(6))
                .body("absences.find { it.startDate == '2026-11-18' }.state", is("OPEN"))
                .body("absences.find { it.startDate == '2026-11-18' }.schoolDays", is(2))
                // Arzttermin Mo 08:00–09:40 → gleicher Tag
                .body("absences.find { it.reason == 'Arzttermin' }.fullDays", is(false))
                .body("absences.find { it.reason == 'Arzttermin' }.returnDate", is("2026-11-16"))
                .body("absences.find { it.reason == 'Arzttermin' }.daysLeft", is(2));
    }

    @Test
    void remindersOnlyContainOpenOnesSortedByDeadline() {
        List<Map<String, Object>> list = given().auth().oauth2(token).get("/api/absences/reminders").then()
                .statusCode(200).body("size()", is(2)).extract().path("$");
        org.assertj.core.api.Assertions.assertThat(list.get(0).get("reason")).isEqualTo("Arzttermin");
    }

    @Test
    void handedInHidesReminderUntilUndone() {
        long id = ((Number) given().auth().oauth2(token).get("/api/absences/reminders").then()
                .extract().path("[0].id")).longValue();
        given().auth().oauth2(token).post("/api/absences/" + id + "/handed-in").then().statusCode(204);
        given().auth().oauth2(token).get("/api/absences").then()
                .body("absences.find { it.id == " + id + " }.state", is("HANDED_IN"))
                .body("absences.find { it.id == " + id + " }.handedInAt", notNullValue())
                .body("summary.handedIn", is(1));
        given().auth().oauth2(token).get("/api/absences/reminders").then().body("size()", is(1));
        given().auth().oauth2(token).delete("/api/absences/" + id + "/handed-in").then().statusCode(204);
        given().auth().oauth2(token).get("/api/absences/reminders").then().body("size()", is(2));
    }

    @Test
    void deadlineFollowsSetting() {
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body("{\"theme\":\"system\",\"defaultView\":\"WEEK\",\"showWeekend\":false,\"excuseDeadlineDays\":3}")
                .put("/api/settings").then().statusCode(200).body("excuseDeadlineDays", is(3));
        given().auth().oauth2(token).get("/api/absences").then()
                .body("absences.find { it.reason == 'Arzttermin' }.state", is("OVERDUE"))
                .body("absences.find { it.reason == 'Arzttermin' }.daysLeft", is(-2))
                .body("summary.overdue", is(1));
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body("{\"theme\":\"system\",\"defaultView\":\"WEEK\",\"showWeekend\":false,\"excuseDeadlineDays\":0}")
                .put("/api/settings").then().statusCode(400).body("code", is("DEADLINE"));
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body("{\"theme\":\"system\",\"defaultView\":\"WEEK\",\"showWeekend\":false,\"excuseDeadlineDays\":7}")
                .put("/api/settings").then().statusCode(200);
    }

    @Test
    void teachersAndAdminsGetNoAbsences() {
        String teacher = TestAuth.demoToken("lehrer");
        given().auth().oauth2(teacher).get("/api/absences").then()
                .statusCode(200).body("supported", is(false)).body("absences", empty());
        given().auth().oauth2(teacher).get("/api/absences/reminders").then().body("size()", is(0));
        given().auth().oauth2(teacher).post("/api/absences/1/handed-in").then().statusCode(403);
        given().auth().oauth2(TestAuth.demoToken("admin")).get("/api/absences").then().body("supported", is(false));
    }
}
