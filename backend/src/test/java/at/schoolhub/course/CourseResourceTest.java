package at.schoolhub.course;

import at.schoolhub.TestAuth;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class CourseResourceTest {

    static final int YEAR = SchoolYear.of(LocalDate.now(ZoneId.of("Europe/Vienna")));

    static RequestSpecification as(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona));
    }

    static int pos() {
        return as("lehrer").get("/api/courses").then().statusCode(200)
                .extract().path("courses.find { it.subjectCode == 'POS' }.id");
    }

    static int item(int course, String persona, String title) {
        return as(persona).get("/api/courses/" + course).then().statusCode(200)
                .extract().path("sections.collectMany { it.items }.find { it.title == '" + title + "' }.id");
    }

    // ── Schuljahr-Filter ──────────────────────────────────────

    @Test
    void studentSeesCurrentYearWithGradeTabs() {
        as("schueler").get("/api/courses").then().statusCode(200)
                .body("year", is(YEAR))
                .body("canCreate", is(false))
                .body("tabs.label", contains("1. Jahr", "2. Jahr", "3. Jahr", "4. Jahr"))
                .body("tabs.find { it.current }.year", is(YEAR))
                .body("courses.findAll { it.source == 'SCHOOLHUB' }.subjectCode", containsInAnyOrder("POS", "AM"))
                .body("courses.every { it.schoolYear == " + YEAR + " }", is(true));
    }

    @Test
    void olderYearsOnlyViaFilterAndSearchWorks() {
        as("schueler").get("/api/courses?year=" + (YEAR - 1)).then().statusCode(200)
                .body("courses.findAll { it.source == 'SCHOOLHUB' }.size()", is(1))
                .body("courses.every { it.schoolYearLabel == '" + SchoolYear.label(YEAR - 1) + "' }", is(true));
        as("schueler").get("/api/courses?q=mathe").then().statusCode(200)
                .body("courses.findAll { it.source == 'SCHOOLHUB' }.subjectCode", contains("AM"));
    }

    @Test
    void tabsForStudentsFollowGradeAndTeachersSeeSchoolYears() {
        var student = new at.schoolhub.user.AppUser();
        student.role = at.schoolhub.user.Role.SCHUELER;
        student.klasse = "3AHIF";
        var tabs = CourseService.tabs(student, 2026, java.util.Set.of(2026, 2025));
        org.assertj.core.api.Assertions.assertThat(tabs).extracting(CourseDtos.YearTab::label)
                .containsExactly("1. Jahr", "2. Jahr", "3. Jahr");
        org.assertj.core.api.Assertions.assertThat(tabs).extracting(CourseDtos.YearTab::year).containsExactly(2024, 2025, 2026);

        var teacher = new at.schoolhub.user.AppUser();
        teacher.role = at.schoolhub.user.Role.LEHRER;
        var t = CourseService.tabs(teacher, 2026, java.util.Set.of(2023, 2027));
        org.assertj.core.api.Assertions.assertThat(t).extracting(CourseDtos.YearTab::label).containsExactly("2023/24", "2026/27");
    }

    // ── Rechte ────────────────────────────────────────────────

    @Test
    void studentSeesNoDraftsNoHiddenSectionsNoFutureReleases() {
        int id = pos();
        as("schueler").get("/api/courses/" + id).then().statusCode(200)
                .body("canEdit", is(false))
                .body("sections.title", not(hasItem("Vorbereitung Test 2")))
                .body("sections.collectMany { it.items }.title", not(hasItem("Projektabgabe")))
                .body("sections.collectMany { it.items }.title", not(hasItem("Projektauftrag")))
                .body("sections.collectMany { it.items }.find { it.title == 'Übung 07: Collections' }.state", is("SUBMITTED"))
                .body("sections.collectMany { it.items }.find { it.title == 'Übung 07: Collections' }.mySubmission.files.name",
                        contains("uebung07_gruber.zip"))
                .body("sections.collectMany { it.items }.find { it.title == 'Übung 07: Collections' }.submissionCount", nullValue());
        as("lehrer").get("/api/courses/" + id).then().statusCode(200)
                .body("canEdit", is(true))
                .body("sections.title", hasItem("Vorbereitung Test 2"))
                .body("sections.collectMany { it.items }.find { it.title == 'Projektabgabe' }.visible", is(false))
                .body("sections.collectMany { it.items }.find { it.title == 'Projektauftrag' }.released", is(false))
                .body("sections.collectMany { it.items }.find { it.title == 'Übung 07: Collections' }.submissionCount", is(2));
    }

    @Test
    void materialCompletionIsPersonalAndCanBeReversed() {
        int course = pos();
        int file = item(course, "schueler", "Semesterplan POS");
        String url = "/api/courses/" + course + "/items/" + file + "/completion";
        String completed = "sections.collectMany { it.items }.find { it.id == " + file + " }.completed";
        for (int n = 0; n < 2; n++) {
            as("schueler").contentType(ContentType.JSON).body(Map.of("completed", true))
                    .put(url).then().statusCode(200).body(completed, is(true));
        }
        as("schueler2").get("/api/courses/" + course).then().statusCode(200).body(completed, is(false));
        as("schueler").contentType(ContentType.JSON).body(Map.of("completed", false))
                .put(url).then().statusCode(200).body(completed, is(false));
    }

    @Test
    void hiddenContentIsNotReachableDirectly() {
        int id = pos();
        int hiddenFile = item(id, "lehrer", "Übungsblatt Test 2");
        as("schueler").get("/api/courses/" + id + "/items/" + hiddenFile + "/file").then().statusCode(404);
        as("lehrer").get("/api/courses/" + id + "/items/" + hiddenFile + "/file").then().statusCode(200);
        int visibleFile = item(id, "schueler", "Semesterplan POS");
        as("schueler").get("/api/courses/" + id + "/items/" + visibleFile + "/file?download=true").then().statusCode(200)
                .header("Content-Disposition", startsWith("attachment"));
    }

    @Test
    void outsidersGetNotFoundAndStudentsCannotEdit() {
        int id = pos();
        as("schueler3").get("/api/courses/" + id).then().statusCode(404);
        as("schueler3").get("/api/courses").then().statusCode(200).body("courses.id", not(hasItem(id)));
        as("schueler").contentType(ContentType.JSON).body("{\"title\":\"Hack\"}")
                .post("/api/courses/" + id + "/sections").then().statusCode(403);
        as("schueler").contentType(ContentType.JSON).body("{\"name\":\"Mein Kurs\"}").post("/api/courses").then().statusCode(403);
    }

    @Test
    void studentsSeeOnlyTheirOwnSubmissions() {
        int id = pos();
        int ue7 = item(id, "lehrer", "Übung 07: Collections");
        as("schueler").get("/api/courses/" + id + "/items/" + ue7 + "/submissions").then().statusCode(403);

        List<Map<String, Object>> rows = as("lehrer").get("/api/courses/" + id + "/items/" + ue7 + "/submissions").then()
                .statusCode(200)
                .body("submitted", is(2))
                .body("total", is(18))
                .body("rows.find { it.studentName == 'Jonas Mayer' }.status", is("LATE"))
                .body("rows.find { it.studentName == 'Lena Berger' }.status", is("OVERDUE"))
                .extract().path("rows");
        int jonasFile = (Integer) ((List<Map<String, Object>>) rows.stream().filter(r -> "Jonas Mayer".equals(r.get("studentName")))
                .findFirst().orElseThrow().get("files")).get(0).get("id");
        int miaFile = (Integer) ((List<Map<String, Object>>) rows.stream().filter(r -> "Mia Gruber".equals(r.get("studentName")))
                .findFirst().orElseThrow().get("files")).get(0).get("id");

        as("schueler").get("/api/course-files/" + jonasFile).then().statusCode(404);
        as("schueler").get("/api/course-files/" + miaFile).then().statusCode(200);
        as("schueler2").get("/api/course-files/" + jonasFile).then().statusCode(200);
        as("lehrer").get("/api/course-files/" + jonasFile).then().statusCode(200);
    }

    // ── Abgabe-Validierung ────────────────────────────────────

    @Test
    void submissionChecksTypeCountAndRole() {
        int id = pos();
        int ue8 = item(id, "schueler", "Übung 08: Streams");
        String url = "/api/courses/" + id + "/items/" + ue8 + "/submission";

        as("schueler").multiPart("files", "loesung.txt", "x".getBytes()).post(url).then()
                .statusCode(400).body("code", is("TYPE")).body("message", containsString("zip"));
        as("schueler").contentType("multipart/form-data").multiPart("other", "x").post(url).then()
                .statusCode(400).body("code", is("NO_FILES"));
        as("lehrer").multiPart("files", "loesung.zip", "x".getBytes()).post(url).then().statusCode(403);

        as("schueler").multiPart("files", "v1.zip", "eins".getBytes()).post(url).then().statusCode(200)
                .body("sections.collectMany { it.items }.find { it.id == " + ue8 + " }.state", is("SUBMITTED"));
        as("schueler").get("/api/courses/assignments").then().statusCode(200)
                .body("find { it.itemId == " + ue8 + " }.state", is("SUBMITTED"));
        // Neue Abgabe ersetzt die alte vollständig
        as("schueler").multiPart("files", "v2.ZIP", "zwei".getBytes()).post(url).then().statusCode(200)
                .body("sections.collectMany { it.items }.find { it.id == " + ue8 + " }.mySubmission.files.name", contains("v2.ZIP"));
        // Zurückziehen vor der Frist geht
        as("schueler").delete(url).then().statusCode(200)
                .body("sections.collectMany { it.items }.find { it.id == " + ue8 + " }.state", is("OPEN"));

        // Nach der Frist nicht mehr
        int ue7 = item(id, "schueler", "Übung 07: Collections");
        as("schueler").delete("/api/courses/" + id + "/items/" + ue7 + "/submission").then().statusCode(409);
    }

    @Test
    void submissionChecksSize() {
        int id = pos();
        int section = as("lehrer").get("/api/courses/" + id).then().extract().path("sections[0].id");
        as("lehrer").contentType(ContentType.JSON)
                .body("{\"kind\":\"ASSIGNMENT\",\"title\":\"Größentest\",\"visible\":true,\"maxMb\":1,\"allowedTypes\":\".PDF, zip\"}")
                .post("/api/courses/" + id + "/sections/" + section + "/items").then().statusCode(200)
                .body("sections[0].items.find { it.title == 'Größentest' }.allowedTypes", contains("pdf", "zip"));
        int item = item(id, "schueler", "Größentest");
        as("schueler").multiPart("files", "gross.pdf", new byte[1024 * 1024 + 10]).post("/api/courses/" + id + "/items/" + item + "/submission")
                .then().statusCode(413).body("code", is("TOO_LARGE"));
        as("lehrer").delete("/api/courses/" + id + "/items/" + item).then().statusCode(200);
    }

    // ── Lehrkraft-Bearbeitung ─────────────────────────────────

    @Test
    void teacherCreatesCourseForClassAndEditsStructure() {
        List<Map<String, Object>> rooms = as("lehrer").get("/api/courses/options").then().statusCode(200).extract().path("classrooms");
        Number room = (Number) rooms.stream().filter(r -> "4AHITM".equals(r.get("name"))).findFirst().orElseThrow().get("id");

        Map<String, Object> c = as("lehrer").contentType(ContentType.JSON)
                .body("{\"name\":\"ITP 4AHITM\",\"subjectCode\":\"itp\",\"classroomId\":" + room + "}")
                .post("/api/courses").then().statusCode(201)
                .body("subjectCode", is("ITP")).body("schoolYear", is(YEAR)).body("students", greaterThan(0))
                .body("sections.title", contains("Allgemeines")).extract().path("$");
        int id = (Integer) c.get("id");
        as("schueler3").get("/api/courses/" + id).then().statusCode(200).body("canEdit", is(false));

        as("lehrer").contentType(ContentType.JSON).body("{\"title\":\"Woche 2\"}").post("/api/courses/" + id + "/sections")
                .then().statusCode(200).body("sections.title", contains("Allgemeines", "Woche 2"));
        List<Integer> ids = as("lehrer").get("/api/courses/" + id).then().extract().path("sections.id");
        as("lehrer").contentType(ContentType.JSON).body(Map.of("ids", List.of(ids.get(1), ids.get(0))))
                .put("/api/courses/" + id + "/sections/order").then().statusCode(200)
                .body("sections.title", contains("Woche 2", "Allgemeines"));
        as("lehrer").contentType(ContentType.JSON).body(Map.of("ids", List.of(ids.get(1))))
                .put("/api/courses/" + id + "/sections/order").then().statusCode(400);

        String items = "/api/courses/" + id + "/sections/" + ids.get(0) + "/items";
        as("lehrer").contentType(ContentType.JSON).body("{\"kind\":\"LINK\",\"title\":\"Böse\",\"url\":\"javascript:alert(1)\"}")
                .post(items).then().statusCode(400).body("code", is("URL"));
        as("lehrer").contentType(ContentType.JSON).body("{\"kind\":\"TEXT\",\"title\":\"Entwurf\",\"visible\":false}")
                .post(items).then().statusCode(200);
        as("schueler3").get("/api/courses/" + id).then().body("sections.collectMany { it.items }.title", not(hasItem("Entwurf")));
        int draft = item(id, "lehrer", "Entwurf");
        as("lehrer").contentType(ContentType.JSON).body("{\"visible\":true}").put("/api/courses/" + id + "/items/" + draft)
                .then().statusCode(200);
        as("schueler3").get("/api/courses/" + id).then().body("sections.collectMany { it.items }.title", hasItem("Entwurf"));

        as("lehrer").multiPart("file", "Angabe.pdf", "%PDF-1.4".getBytes()).post("/api/courses/" + id + "/sections/" + ids.get(1) + "/files")
                .then().statusCode(200).body("sections.find { it.id == " + ids.get(1) + " }.items.file.name", contains("Angabe.pdf"));

        as("lehrer").delete("/api/courses/" + id).then().statusCode(204);
        as("lehrer").get("/api/courses/" + id).then().statusCode(404);
    }

    @Test
    void upcomingAndRecentFilesForToday() {
        as("schueler").get("/api/courses/upcoming").then().statusCode(200)
                .body("title", hasItems("Übung 08: Streams", "Hausübung Ableitungen"))
                .body("title", not(hasItem("Projektabgabe")))
                .body("title", not(hasItem("Übung 07: Collections")));
        as("schueler").get("/api/courses/recent-files?days=7").then().statusCode(200)
                .body("title", hasItem("Folien: Streams und Lambdas"))
                .body("title", not(hasItem("Übungsblatt Test 2")));
    }
}
