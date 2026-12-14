package at.schoolhub.moodle;

import at.schoolhub.TestAuth;
import at.schoolhub.course.SchoolYear;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

/** Moodle-Kurse unter "Kurse": Liste, Inhalte, Datei-Download über SchoolHub. Mit dem Demo-Moodle, als Jonas. */
@QuarkusTest
class MoodleCoursesTest {

    static final int YEAR = SchoolYear.of(LocalDate.now(ZoneId.of("Europe/Vienna")));

    static RequestSpecification jonas() {
        return given().auth().oauth2(TestAuth.demoToken("schueler2"));
    }

    @BeforeEach
    void connect() {
        jonas().contentType(ContentType.JSON).body("{}").post("/api/moodle/connect").then().statusCode(200);
    }

    @AfterEach
    void disconnect() {
        jonas().delete("/api/moodle/connect").then().statusCode(204);
    }

    @Test
    void moodleCoursesAppearInTheirSchoolYear() {
        jonas().get("/api/courses").then().statusCode(200)
                .body("moodle", is("CONNECTED"))
                .body("courses.findAll { it.source == 'MOODLE' }.name", hasItems("4BHITM Programmieren und Software Engineering", "4BHITM Deutsch"))
                .body("courses.find { it.source == 'MOODLE' && it.id == 11 }.subjectCode", is("POS"))
                .body("courses.find { it.source == 'MOODLE' && it.id == 11 }.teacher", is("Thomas Huber"))
                .body("courses.find { it.source == 'MOODLE' && it.id == 11 }.openAssignments", is(1))
                .body("courses.findAll { it.source == 'MOODLE' }.id", not(hasItem(21)));
        // Abgeschlossener Kurs aus dem Vorjahr nur unter dem Reiter "3. Jahr"
        jonas().get("/api/courses?year=" + (YEAR - 1)).then().statusCode(200)
                .body("courses.findAll { it.source == 'MOODLE' }.name", contains("3BHITM Programmieren und Software Engineering"));
    }

    @Test
    void contentsWithAssignmentStateAndFileDownload() {
        jonas().get("/api/moodle/courses/11").then().statusCode(200)
                .body("schoolYear", is(YEAR))
                .body("sections.name", contains("Allgemeines", "Kapitel 3"))
                .body("sections[1].modules.find { it.modName == 'assign' }.assignment.name", is("Übung 07: Java Streams"))
                .body("sections[1].modules.find { it.modName == 'folder' }.files.name", contains("Beispiel 1.pdf", "Beispiel 2.pdf"))
                .body("sections[0].modules.find { it.modName == 'url' }.externalUrl", startsWith("https://"))
                // Die Moodle-Adresse mit Token-Bedarf bleibt im Backend
                .body("toString()", not(containsString("pluginfile")));
        jonas().get("/api/moodle/courses/11/modules/1113/files/1?download=true").then().statusCode(200)
                .contentType("application/pdf").header("Content-Disposition", containsString("Beispiel 2.pdf"));
        jonas().get("/api/moodle/courses/11/modules/1113/files/5").then().statusCode(404);
        jonas().get("/api/moodle/courses/11/modules/99999/files/0").then().statusCode(404);
    }

    @Test
    void otherCoursesAndUnconnectedUsers() {
        jonas().get("/api/moodle/courses/999").then().statusCode(404);
        given().auth().oauth2(TestAuth.demoToken("schueler3")).get("/api/moodle/courses/11").then().statusCode(409);
    }

    @Test
    void activityPagesLikeMoodle() {
        // Seite: ganzer Text, Nachbarn in Kursreihenfolge (Beschriftungen zählen nicht)
        jonas().get("/api/moodle/courses/11/modules/1114").then().statusCode(200)
                .body("sectionName", is("Kapitel 3"))
                .body("module.modName", is("page"))
                .body("pageHtml", containsString("Lernziele"))
                .body("previous.cmid", is(1113))
                .body("next.modName", is("assign"));
        jonas().get("/api/moodle/courses/11/modules/1101").then().statusCode(200)
                .body("previous", nullValue())
                .body("discussions.subject", contains("Willkommen im neuen Schuljahr", "Termin für den nächsten Test"));
        long discussion = 1101 * 10 + 2;
        jonas().get("/api/moodle/courses/11/modules/1101/discussions/" + discussion).then().statusCode(200)
                .body("author", contains("Thomas Huber", "Mia Gruber"));
        jonas().get("/api/moodle/courses/11/modules/1101/discussions/12345").then().statusCode(404);
        jonas().get("/api/moodle/courses/11/modules/1111").then().statusCode(404); // Beschriftung ist keine eigene Seite
        jonas().get("/api/moodle/courses/12/modules/1114").then().statusCode(404); // Inhalt aus anderem Kurs
    }
}
