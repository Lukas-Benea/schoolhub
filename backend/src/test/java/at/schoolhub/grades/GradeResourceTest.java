package at.schoolhub.grades;

import at.schoolhub.TestAuth;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class GradeResourceTest {

    static RequestSpecification as(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona));
    }

    static int posBook() {
        return as("lehrer").get("/api/gradebooks").then().statusCode(200).extract().path("find { it.subjectCode == 'POS' }.id");
    }

    @Test
    void teacherSeesOwnGradebooksWithCalculatedAverages() {
        int id = posBook();
        as("lehrer").get("/api/gradebooks/" + id).then()
                .statusCode(200)
                .body("className", is("4BHITM"))
                .body("categories.name", contains("Schularbeiten", "Tests und Abgaben", "Mitarbeit"))
                .body("columns.size()", is(4))
                .body("students.size()", is(18))
                // Mia: Test 31/40 = 77,5 % → 2, Übung 1, Projekt 2 → Tests Ø 1,67; Mitarbeit 2 → (1,67·30 + 2·20)/50 = 1,8
                .body("students.find { it.name == 'Mia Gruber' }.average", is(1.8f))
                .body("students.find { it.name == 'Mia Gruber' }.suggestion", is(2));
    }

    @Test
    void otherTeachersAndStudentsCannotOpen() {
        int id = posBook();
        as("schueler").get("/api/gradebooks/" + id).then().statusCode(404);
        as("admin").get("/api/gradebooks/" + id).then().statusCode(404);
        as("schueler").contentType(ContentType.JSON).body("{\"classroomId\":1,\"subjectCode\":\"POS\"}")
                .post("/api/gradebooks").then().statusCode(403);
    }

    @Test
    void createWithDefaultsColumnsEntriesAndFinal() {
        List<Map<String, Object>> rooms = as("lehrer").get("/api/gradebooks/options").then().statusCode(200)
                .body("subjectCodes", hasItem("POS")).extract().path("classrooms");
        Number room = (Number) rooms.stream().filter(r -> "4AHITM".equals(r.get("name"))).findFirst().orElseThrow().get("id");

        Map<String, Object> book = as("lehrer").contentType(ContentType.JSON)
                .body("{\"classroomId\":" + room + ",\"subjectCode\":\"WMC\"}").post("/api/gradebooks").then()
                .statusCode(200).body("title", is("WMC 4AHITM")).body("categories.size()", is(3)).extract().path("$");
        int id = (Integer) book.get("id");
        as("lehrer").contentType(ContentType.JSON).body("{\"classroomId\":" + room + ",\"subjectCode\":\"WMC\"}")
                .post("/api/gradebooks").then().statusCode(409);

        int mitarbeit = as("lehrer").get("/api/gradebooks/" + id).then().extract().path("categories.find { it.name == 'Mitarbeit' }.id");
        int tests = as("lehrer").get("/api/gradebooks/" + id).then().extract().path("categories.find { it.name == 'Tests und Abgaben' }.id");

        as("lehrer").contentType(ContentType.JSON)
                .body("{\"categoryId\":" + tests + ",\"name\":\"Quiz\",\"kind\":\"TEST\",\"scale\":\"POINTS\"}")
                .post("/api/gradebooks/" + id + "/columns").then().statusCode(400).body("code", is("MAX"));
        Map<String, Object> view = as("lehrer").contentType(ContentType.JSON)
                .body("{\"categoryId\":" + tests + ",\"name\":\"Quiz\",\"kind\":\"TEST\",\"scale\":\"POINTS\",\"maxPoints\":20}")
                .post("/api/gradebooks/" + id + "/columns").then().statusCode(200).extract().path("$");
        as("lehrer").contentType(ContentType.JSON)
                .body("{\"categoryId\":" + mitarbeit + ",\"name\":\"Mitarbeit\",\"kind\":\"MITARBEIT\",\"scale\":\"GRADE\",\"visibleToStudents\":true}")
                .post("/api/gradebooks/" + id + "/columns").then().statusCode(200);

        Map<String, Object> full = as("lehrer").get("/api/gradebooks/" + id).then().extract().path("$");
        int quiz = (Integer) ((List<Map<String, Object>>) full.get("columns")).stream().filter(c -> "Quiz".equals(c.get("name"))).findFirst().orElseThrow().get("id");
        int mit = (Integer) ((List<Map<String, Object>>) full.get("columns")).stream().filter(c -> "Mitarbeit".equals(c.get("name"))).findFirst().orElseThrow().get("id");
        int student = (Integer) ((List<Map<String, Object>>) full.get("students")).get(0).get("id");

        as("lehrer").contentType(ContentType.JSON).body("[{\"columnId\":" + quiz + ",\"studentId\":" + student + ",\"points\":25}]")
                .put("/api/gradebooks/" + id + "/entries").then().statusCode(400).body("code", is("POINTS"));
        as("lehrer").contentType(ContentType.JSON).body("[{\"columnId\":" + mit + ",\"studentId\":" + student + ",\"grade\":6}]")
                .put("/api/gradebooks/" + id + "/entries").then().statusCode(400).body("code", is("GRADE"));
        as("lehrer").contentType(ContentType.JSON).body("""
                        [{"columnId":%d,"studentId":%d,"points":17},
                         {"columnId":%d,"studentId":%d,"grade":3}]""".formatted(quiz, student, mit, student))
                .put("/api/gradebooks/" + id + "/entries").then().statusCode(200)
                // 17/20 = 85 % → 2 (Tests 30), Mitarbeit 3 (20) → (2·30 + 3·20)/50 = 2,4
                .body("students.find { it.id == " + student + " }.entries.'" + quiz + "'.effective", is(2))
                .body("students.find { it.id == " + student + " }.average", is(2.4f))
                .body("students.find { it.id == " + student + " }.suggestion", is(2));

        // Fehlt → zählt nicht
        as("lehrer").contentType(ContentType.JSON).body("[{\"columnId\":" + quiz + ",\"studentId\":" + student + ",\"absent\":true}]")
                .put("/api/gradebooks/" + id + "/entries").then()
                .body("students.find { it.id == " + student + " }.average", is(3.0f));

        // Gewichte ändern
        as("lehrer").contentType(ContentType.JSON).body("{\"name\":\"Mitarbeit\",\"weight\":101}")
                .put("/api/gradebooks/" + id + "/categories/" + mitarbeit).then().statusCode(400);

        // Zeugnisnote festlegen
        as("lehrer").contentType(ContentType.JSON).body("{\"grade\":2,\"comment\":\"Steigerung im 2. Quartal\"}")
                .put("/api/gradebooks/" + id + "/final/" + student).then().statusCode(200)
                .body("students.find { it.id == " + student + " }.finalGrade", is(2));

        // Bereich mit Leistungen lässt sich nicht löschen
        as("lehrer").delete("/api/gradebooks/" + id + "/categories/" + mitarbeit).then().statusCode(409);

        // CSV für Excel
        String csv = as("lehrer").get("/api/gradebooks/" + id + "/export.csv").then().statusCode(200)
                .header("Content-Type", containsString("text/csv")).extract().asString();
        org.assertj.core.api.Assertions.assertThat(csv).startsWith("﻿Name;").contains("Quiz (Tests und Abgaben, 20 P.)").contains("fehlt");

        as("lehrer").delete("/api/gradebooks/" + id).then().statusCode(204);
        org.assertj.core.api.Assertions.assertThat(view).isNotNull();
    }

    @Test
    void studentsSeeOnlyReleasedColumns() {
        as("schueler").get("/api/grades/me").then()
                .statusCode(200)
                .body("subjectCode", hasItems("POS", "AM"))
                .body("find { it.subjectCode == 'POS' }.columns.name", not(hasItem("Projekt Zwischenstand")))
                .body("find { it.subjectCode == 'POS' }.columns.find { it.name.startsWith('Test 1') }.entry.effective", is(2))
                .body("find { it.subjectCode == 'POS' }.showAverage", is(true))
                .body("find { it.subjectCode == 'POS' }.average", notNullValue())
                .body("find { it.subjectCode == 'AM' }.showAverage", is(false))
                .body("find { it.subjectCode == 'AM' }.average", nullValue());
        // Lehrkraft hat dort keine Noten
        as("lehrer").get("/api/grades/me").then().statusCode(200).body("size()", is(0));
    }

    @Test
    void calendarEventsCanBecomeColumns() {
        int am = as("lehrer").get("/api/gradebooks").then().extract().path("size()");
        org.assertj.core.api.Assertions.assertThat(am).isGreaterThanOrEqualTo(1);
        int id = posBook();
        as("lehrer").get("/api/gradebooks/" + id + "/events").then().statusCode(200)
                .body("subjectCode", everyItem(anyOf(nullValue(), is("POS"))));
    }
}
