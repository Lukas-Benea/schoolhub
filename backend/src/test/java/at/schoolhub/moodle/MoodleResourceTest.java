package at.schoolhub.moodle;

import at.schoolhub.TestAuth;
import at.schoolhub.TestTime;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class MoodleResourceTest {

    @Inject
    MockMoodleGateway mock;
    private String token;

    @BeforeEach
    void setUp() {
        TestTime.install(LocalDateTime.of(2026, 11, 21, 10, 0));
        mock.reset();
        token = TestAuth.demoToken("schueler");
        given().auth().oauth2(token).delete("/api/moodle/connect").then().statusCode(204);
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{}").post("/api/moodle/connect").then()
                .statusCode(200).body("connected", is(true)).body("siteName", is(MockMoodleGateway.SITE));
    }

    @Test
    void notConnectedGives409AndDisconnectWorks() {
        given().auth().oauth2(token).delete("/api/moodle/connect").then().statusCode(204);
        given().auth().oauth2(token).get("/api/moodle/status").then().body("connected", is(false)).body("mode", is("mock"));
        given().auth().oauth2(token).get("/api/moodle/assignments").then().statusCode(409).body("code", is("NO_MOODLE"));
    }

    @Test
    void connectWithPassword() {
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"username\":\"schueler\",\"password\":\"falsch\"}")
                .post("/api/moodle/connect").then().statusCode(401).body("code", is("MOODLE_BAD_CREDENTIALS"));
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"username\":\"schueler\",\"password\":\"demo\"}")
                .post("/api/moodle/connect").then().statusCode(200).body("fullName", is("Mia Gruber"));
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"username\":\"schueler\"}")
                .post("/api/moodle/connect").then().statusCode(400).body("code", is("PASSWORD"));
    }

    @Test
    void listsAssignmentsWithStates() {
        given().auth().oauth2(token).get("/api/moodle/assignments").then()
                .statusCode(200)
                .body("assignments.size()", is(6))
                .body("assignments[0].id", is(704)) // nach Frist sortiert, älteste zuerst
                .body("assignments.find { it.id == 701 }.state", is("OPEN"))
                .body("assignments.find { it.id == 701 }.daysLeft", is(2))
                .body("assignments.find { it.id == 701 }.courseShort", is("4BHITM-POS"))
                .body("assignments.find { it.id == 701 }.url", endsWith("/mod/assign/view.php?id=9701"))
                .body("assignments.find { it.id == 703 }.state", is("DRAFT"))
                .body("assignments.find { it.id == 703 }.fileCount", is(1))
                .body("assignments.find { it.id == 704 }.state", is("GRADED"))
                .body("assignments.find { it.id == 704 }.grade", is("Gut (2)"))
                .body("assignments.find { it.id == 706 }.state", is("OVERDUE"))
                .body("assignments.find { it.id == 706 }.canSubmit", is(true));
    }

    @Test
    void uploadDraftThenSubmitWithConfirmation() {
        given().auth().oauth2(token).get("/api/moodle/assignments/701").then()
                .body("canEdit", is(true)).body("canSubmit", is(false)).body("maxFiles", is(3)).body("files", empty());
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"confirmed\":true}")
                .post("/api/moodle/assignments/701/submit").then().statusCode(409).body("code", is("NOT_SUBMITTABLE"));

        given().auth().oauth2(token)
                .multiPart("files", "a.txt", "A".getBytes(), "text/plain")
                .multiPart("files", "b.txt", "B".getBytes(), "text/plain")
                .multiPart("files", "c.txt", "C".getBytes(), "text/plain")
                .multiPart("files", "d.txt", "D".getBytes(), "text/plain")
                .post("/api/moodle/assignments/701/draft").then().statusCode(400).body("code", is("FILES"));

        given().auth().oauth2(token)
                .multiPart("files", "gruber_ue07.zip", new byte[]{1, 2, 3}, "application/zip")
                .post("/api/moodle/assignments/701/draft").then()
                .statusCode(200)
                .body("files.name", contains("gruber_ue07.zip"))
                .body("assignment.state", is("DRAFT"))
                .body("canSubmit", is(true));

        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"confirmed\":false}")
                .post("/api/moodle/assignments/701/submit").then().statusCode(400).body("code", is("CONFIRM"));
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"confirmed\":true}")
                .post("/api/moodle/assignments/701/submit").then()
                .statusCode(200).body("assignment.state", is("SUBMITTED")).body("canEdit", is(false));

        given().auth().oauth2(token).multiPart("files", "nachtrag.txt", "x".getBytes(), "text/plain")
                .post("/api/moodle/assignments/701/draft").then().statusCode(409).body("code", is("LOCKED"));
        given().auth().oauth2(token).get("/api/moodle/assignments").then()
                .body("assignments.find { it.id == 701 }.state", is("SUBMITTED")); // Liste wurde neu geladen
    }

    @Test
    void submissionStatementMustBeAccepted() {
        given().auth().oauth2(token).get("/api/moodle/assignments/705").then()
                .body("requiresStatement", is(true)).body("statement", containsString("selbstständig"));
        given().auth().oauth2(token).multiPart("files", "auftrag.pdf", new byte[]{1}, "application/pdf")
                .post("/api/moodle/assignments/705/draft").then().statusCode(200);
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"confirmed\":true,\"acceptStatement\":false}")
                .post("/api/moodle/assignments/705/submit").then().statusCode(400).body("code", is("STATEMENT"));
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"confirmed\":true,\"acceptStatement\":true}")
                .post("/api/moodle/assignments/705/submit").then().statusCode(200).body("assignment.state", is("SUBMITTED"));
    }

    @Test
    void deadlinesAppearInCalendar() {
        given().auth().oauth2(token).get("/api/calendar?from=2026-11-01&to=2026-12-31").then()
                .body("events.findAll { it.source == 'MOODLE' }.size()", is(6))
                .body("events.find { it.key == 'moodle-701' }.date", is("2026-11-23"))
                .body("events.find { it.key == 'moodle-701' }.canEdit", is(false))
                .body("events.find { it.key == 'moodle-704' }.done", is(true));
        given().auth().oauth2(token).get("/api/calendar/upcoming?days=14").then()
                .body("find { it.event.key == 'moodle-701' }.daysUntil", is(2));
    }

    @Test
    void teachersSeeDeadlinesButDoNotSubmit() {
        String teacher = TestAuth.demoToken("lehrer");
        given().auth().oauth2(teacher).contentType(ContentType.JSON).body("{}").post("/api/moodle/connect").then().statusCode(200);
        given().auth().oauth2(teacher).get("/api/moodle/assignments").then()
                .body("assignments.size()", is(2))
                .body("assignments.canSubmit", everyItem(is(false)));
        given().auth().oauth2(teacher).get("/api/moodle/assignments/701").then().body("canEdit", is(false));
    }

    @Test
    void adminCannotConnect() {
        given().auth().oauth2(TestAuth.demoToken("admin")).contentType(ContentType.JSON).body("{}")
                .post("/api/moodle/connect").then().statusCode(403);
    }
}
