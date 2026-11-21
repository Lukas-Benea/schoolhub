package at.schoolhub.classroom;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static at.schoolhub.classroom.ClassroomTestSupport.as;
import static at.schoolhub.classroom.ClassroomTestSupport.classroomId;
import static at.schoolhub.classroom.ClassroomTestSupport.userId;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class ClassroomResourceTest {

    @Test
    void studentSeesOnlyOwnClass() {
        as("schueler").get("/api/classrooms").then()
                .statusCode(200)
                .body("size()", is(1))
                .body("[0].name", is("4BHITM"))
                .body("[0].myRole", is("STUDENT"))
                .body("[0].headTeacher", is("Thomas Huber"))
                .body("[0].memberCount", greaterThan(20))
                .body("[0].latest", notNullValue());
    }

    @Test
    void teacherSeesAllTaughtClasses() {
        as("lehrer").get("/api/classrooms").then()
                .statusCode(200)
                .body("name", hasItems("4BHITM", "4AHITM", "3BHITM", "2AHIF"))
                .body("myRole", everyItem(is("TEACHER")));
    }

    @Test
    void adminSeesEverything() {
        as("admin").get("/api/classrooms").then().statusCode(200).body("size()", greaterThanOrEqualTo(4));
    }

    @Test
    void foreignClassroomIsHidden() {
        long other = classroomId("lehrer", "4AHITM");
        as("schueler").get("/api/classrooms/" + other).then().statusCode(404);
        as("schueler").get("/api/classrooms/" + other + "/announcements").then().statusCode(404);
        as("schueler").get("/api/classrooms/" + other + "/files").then().statusCode(404);
    }

    @Test
    void detailContainsPermissions() {
        long id = classroomId("schueler", "4BHITM");
        as("schueler").get("/api/classrooms/" + id).then()
                .statusCode(200)
                .body("myRoleLabel", is("Schüler:in"))
                .body("perms.canPost", is(false))
                .body("perms.canModerate", is(false));
        as("schueler2").get("/api/classrooms/" + id).then()
                .body("myRole", is("CLASS_REP"))
                .body("perms.canPost", is(true))
                .body("perms.canModerate", is(false));
        as("lehrer").get("/api/classrooms/" + id).then()
                .body("perms.canModerate", is(true));
    }

    @Test
    void membersAreOrderedTeachersFirstWithHead() {
        long id = classroomId("schueler", "4BHITM");
        as("schueler").get("/api/classrooms/" + id + "/members").then()
                .statusCode(200)
                .body("[0].displayName", is("Thomas Huber"))
                .body("[0].roleLabel", is("Klassenvorstand"))
                .body("find { it.displayName == 'Jonas Mayer' }.role", is("CLASS_REP"))
                .body("find { it.displayName == 'Mia Gruber' }.me", is(true))
                .body("find { it.displayName == 'Emma Wimmer' }.registered", is(false));
    }

    @Test
    void onlyTeachersAndRepsPost() {
        long id = classroomId("schueler", "4BHITM");
        as("schueler").multiPart("body", "Hallo").post("/api/classrooms/" + id + "/announcements").then()
                .statusCode(403);
        as("schueler2").multiPart("body", "Klassenfoto ist am Montag!").post("/api/classrooms/" + id + "/announcements")
                .then().statusCode(201);
        as("lehrer").multiPart("body", "   ").post("/api/classrooms/" + id + "/announcements").then()
                .statusCode(400).body("code", is("BODY"));
    }

    @Test
    void teacherPostsWithAttachmentAndStudentsCommentAndReadState() {
        long id = classroomId("schueler", "4BHITM");
        as("schueler").post("/api/classrooms/" + id + "/seen").then().statusCode(204);
        as("schueler").get("/api/classrooms").then().body("[0].unreadCount", is(0));

        int annId = as("lehrer")
                .multiPart("body", "Neue Übung online")
                .multiPart("files", "uebung.txt", "Aufgabe 1".getBytes(StandardCharsets.UTF_8), "text/plain")
                .post("/api/classrooms/" + id + "/announcements").then().statusCode(201)
                .extract().path("id");

        as("schueler").get("/api/classrooms").then().body("[0].unreadCount", greaterThanOrEqualTo(1));
        as("schueler").get("/api/classrooms/" + id + "/announcements").then()
                .statusCode(200)
                .body("items.find { it.id == " + annId + " }.attachments[0].name", is("uebung.txt"))
                .body("items.find { it.id == " + annId + " }.unread", is(true))
                .body("items.find { it.id == " + annId + " }.canDelete", is(false));

        int commentId = as("schueler").contentType(ContentType.JSON).body("{\"body\":\"Bis wann?\"}")
                .post("/api/announcements/" + annId + "/comments").then().statusCode(201).extract().path("id");
        as("schueler2").delete("/api/comments/" + commentId).then().statusCode(403);
        as("lehrer").delete("/api/comments/" + commentId).then().statusCode(204);

        as("schueler").post("/api/classrooms/" + id + "/seen").then().statusCode(204);
        as("schueler").get("/api/classrooms").then().body("[0].unreadCount", is(0));

        as("schueler").delete("/api/announcements/" + annId).then().statusCode(403);
        as("lehrer").delete("/api/announcements/" + annId).then().statusCode(204);
    }

    @Test
    void onlyTeachersPin() {
        long id = classroomId("schueler", "4BHITM");
        int annId = as("schueler2").multiPart("body", "Bitte anpinnen").post("/api/classrooms/" + id + "/announcements")
                .then().statusCode(201).extract().path("id");
        as("schueler2").contentType(ContentType.JSON).body("{\"pinned\":true}").put("/api/announcements/" + annId + "/pin")
                .then().statusCode(403);
        as("lehrer").contentType(ContentType.JSON).body("{\"pinned\":true}").put("/api/announcements/" + annId + "/pin")
                .then().statusCode(204);
        as("schueler").get("/api/classrooms/" + id + "/announcements").then()
                .body("pinned.id", hasItem(annId));
        as("schueler2").delete("/api/announcements/" + annId).then().statusCode(204); // eigene darf man löschen
    }

    @Test
    void authorCanEditOthersCannot() {
        long id = classroomId("schueler", "4BHITM");
        int annId = as("schueler2").multiPart("body", "Tippfeler").post("/api/classrooms/" + id + "/announcements")
                .then().extract().path("id");
        as("lehrer").contentType(ContentType.JSON).body("{\"body\":\"x\"}").put("/api/announcements/" + annId).then().statusCode(403);
        as("schueler2").contentType(ContentType.JSON).body("{\"body\":\"Tippfehler\"}").put("/api/announcements/" + annId)
                .then().statusCode(204);
        as("schueler").get("/api/classrooms/" + id + "/announcements").then()
                .body("items.find { it.id == " + annId + " }.body", is("Tippfehler"))
                .body("items.find { it.id == " + annId + " }.editedAt", notNullValue());
        as("lehrer").delete("/api/announcements/" + annId).then().statusCode(204);
    }

    @Test
    void teacherAppointsClassRep() {
        long id = classroomId("schueler", "4BHITM");
        long mia = userId(id, "Mia Gruber");
        as("schueler2").contentType(ContentType.JSON).body("{\"role\":\"CLASS_REP\"}")
                .put("/api/classrooms/" + id + "/members/" + mia + "/role").then().statusCode(403);
        as("lehrer").contentType(ContentType.JSON).body("{\"role\":\"CLASS_REP\"}")
                .put("/api/classrooms/" + id + "/members/" + mia + "/role").then().statusCode(200)
                .body("find { it.displayName == 'Mia Gruber' }.role", is("CLASS_REP"));
        as("schueler").get("/api/classrooms/" + id).then().body("perms.canPost", is(true));
        as("lehrer").contentType(ContentType.JSON).body("{\"role\":\"TEACHER\"}")
                .put("/api/classrooms/" + id + "/members/" + mia + "/role").then().statusCode(400);
        as("lehrer").contentType(ContentType.JSON).body("{\"role\":\"STUDENT\"}")
                .put("/api/classrooms/" + id + "/members/" + mia + "/role").then().statusCode(200);
    }

    @Test
    void feedListsLatestAnnouncements() {
        as("schueler").get("/api/classrooms/feed?limit=3").then()
                .statusCode(200)
                .body("size()", is(3))
                .body("classroomName", everyItem(is("4BHITM")))
                .body("[0].excerpt", not(emptyOrNullString()));
    }

    @Test
    void requiresLogin() {
        given().get("/api/classrooms").then().statusCode(401);
    }
}
