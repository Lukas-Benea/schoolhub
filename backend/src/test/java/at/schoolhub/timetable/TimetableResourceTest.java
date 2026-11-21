package at.schoolhub.timetable;

import at.schoolhub.TestAuth;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class TimetableResourceTest {

    private static final String WEEK = "from=2026-11-23&to=2026-11-29";
    private String token;

    @BeforeEach
    void login() {
        token = TestAuth.demoToken("schueler");
    }

    @Test
    void returnsWeekWithStatusesAndColors() {
        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then()
                .statusCode(200)
                .body("source", is("mock"))
                .body("lessons.size()", greaterThan(25))
                .body("lessons.status", hasItems("NORMAL", "SUBSTITUTION", "CANCELLED", "ROOM_CHANGE", "EXAM"))
                .body("lessons.color", everyItem(matchesPattern("^#[0-9A-Fa-f]{6}$")))
                .body("lessons[0].key", startsWith("2026-11-23_0800_"))
                .body("lessons[0].unit", is("1"))
                .body("nextRefreshAt", notNullValue());
    }

    @Test
    void substitutionShowsOriginalTeacher() {
        List<String> originals = given().auth().oauth2(token).get("/api/timetable?" + WEEK).then()
                .extract().path("lessons.findAll { it.status == 'SUBSTITUTION' }.teachers.flatten().originalCode");
        org.assertj.core.api.Assertions.assertThat(originals).isNotEmpty().doesNotContainNull();
    }

    @Test
    void customColorIsApplied() {
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"color\":\"#123abc\"}")
                .put("/api/subject-styles/POS").then()
                .statusCode(200)
                .body("POS", is("#123ABC"));

        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then()
                .body("lessons.findAll { it.subject.code == 'POS' }.color", everyItem(is("#123ABC")));

        given().auth().oauth2(token).delete("/api/subject-styles/POS").then().statusCode(200).body("POS", nullValue());
    }

    @Test
    void invalidColorIsRejected() {
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"color\":\"rot\"}")
                .put("/api/subject-styles/POS").then()
                .statusCode(400).body("code", is("COLOR"));
    }

    @Test
    void notesAreStoredPerLesson() {
        String key = given().auth().oauth2(token).get("/api/timetable?" + WEEK).then()
                .extract().path("lessons[0].key");

        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"text\":\"  Taschenrechner mitnehmen  \"}")
                .put("/api/lesson-notes/" + key).then()
                .statusCode(200).body("text", is("Taschenrechner mitnehmen"));

        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then()
                .body("lessons.find { it.key == '" + key + "' }.note", is("Taschenrechner mitnehmen"));

        // Notizen sind privat: ein anderer Schüler sieht sie nicht
        given().auth().oauth2(TestAuth.demoToken("schueler2")).get("/api/timetable?" + WEEK).then()
                .body("lessons.find { it.key == '" + key + "' }.note", nullValue());

        given().auth().oauth2(token).delete("/api/lesson-notes/" + key).then().statusCode(204);
        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then()
                .body("lessons.find { it.key == '" + key + "' }.note", nullValue());
    }

    @Test
    void invalidNoteKeyIsRejected() {
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"text\":\"x\"}")
                .put("/api/lesson-notes/irgendwas").then().statusCode(400);
    }

    @Test
    void tooLongRangeIsRejected() {
        given().auth().oauth2(token).get("/api/timetable?from=2026-01-01&to=2026-06-30").then()
                .statusCode(400).body("code", is("RANGE"));
        given().auth().oauth2(token).get("/api/timetable?from=gestern").then()
                .statusCode(400).body("code", is("DATE"));
    }

    @Test
    void metaContainsSubjectsTeachersRoomsAndGrid() {
        given().auth().oauth2(token).get("/api/timetable/meta").then()
                .statusCode(200)
                .body("subjects.code", hasItems("POS", "AM", "MEDT"))
                .body("teachers.code", hasItem("HUB"))
                .body("rooms.code", hasItem("E58"))
                .body("timegrid.size()", is(10));
    }

    @Test
    void adminWithoutUntisGets409() {
        given().auth().oauth2(TestAuth.demoToken("admin")).get("/api/timetable?" + WEEK).then()
                .statusCode(409).body("code", is("NO_UNTIS"));
    }

    @Test
    void requiresLogin() {
        given().get("/api/timetable").then().statusCode(401);
    }
}
