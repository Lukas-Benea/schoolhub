package at.schoolhub.files;

import at.schoolhub.TestAuth;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class FileResourceTest {

    @Inject
    FileStorage storage;

    private static RequestSpecification as(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona));
    }

    private static long classroom(String persona, String name) {
        List<Map<String, Object>> list = as(persona).get("/api/classrooms").then().extract().path("$");
        return list.stream().filter(c -> name.equals(c.get("name"))).map(c -> ((Number) c.get("id")).longValue())
                .findFirst().orElseThrow();
    }

    private static long folder(long classroomId, String name) {
        List<Map<String, Object>> list = as("schueler").get("/api/classrooms/" + classroomId + "/files")
                .then().extract().path("folders");
        return list.stream().filter(f -> name.equals(f.get("name"))).map(f -> ((Number) f.get("id")).longValue())
                .findFirst().orElseThrow();
    }

    @Test
    void rootListsSeededFoldersAndAttachments() {
        long id = classroom("schueler", "4BHITM");
        as("schueler").get("/api/classrooms/" + id + "/files").then()
                .statusCode(200)
                .body("folders.name", hasItems("AM", "ITP", "POS"))
                .body("attachmentCount", greaterThan(0))
                .body("canUpload", is(true))
                .body("canManageFolders", is(false));
        as("schueler").get("/api/classrooms/" + id + "/files?folder=attachments").then()
                .statusCode(200)
                .body("files.name", hasItem("Projektauftrag Vorlage.pdf"));
    }

    @Test
    void uploadDownloadAndDeleteOwnFile() throws Exception {
        long id = classroom("schueler", "4BHITM");
        long pos = folder(id, "POS");
        Map<String, Object> created = as("schueler")
                .multiPart("folderId", String.valueOf(pos))
                .multiPart("file", "gruber_ue07.txt", "Lösung Übung 7".getBytes(StandardCharsets.UTF_8), "text/plain")
                .post("/api/classrooms/" + id + "/files").then().statusCode(201)
                .body("name", is("gruber_ue07.txt"))
                .body("previewable", is(true))
                .body("canDelete", is(true))
                .extract().path("$");
        int fileId = (Integer) created.get("id");

        as("schueler2").get("/api/files/" + fileId + "/content").then()
                .statusCode(200)
                .header("Content-Type", containsString("text/plain"))
                .header("Content-Disposition", startsWith("inline"))
                .header("X-Content-Type-Options", "nosniff")
                .body(is("Lösung Übung 7"));
        as("schueler2").get("/api/files/" + fileId + "/content?download=true").then()
                .header("Content-Disposition", startsWith("attachment"));

        // Andere Klasse: unsichtbar
        as("schueler3").get("/api/files/" + fileId + "/content").then().statusCode(404);
        // Fremde Datei löschen: verboten
        as("schueler2").delete("/api/files/" + fileId).then().statusCode(403);

        String key = StoredFileKey.of(fileId);
        assertThat(Files.exists(storage.path(key))).isTrue();
        as("schueler").delete("/api/files/" + fileId).then().statusCode(204);
        assertThat(Files.exists(storage.path(key))).isFalse();
    }

    @Test
    void dangerousTypesAreNeverShownInline() {
        long id = classroom("schueler", "4BHITM");
        int fileId = as("schueler")
                .multiPart("file", "bild.svg", "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(), "image/svg+xml")
                .post("/api/classrooms/" + id + "/files").then().statusCode(201)
                .body("previewable", is(false))
                .extract().path("id");
        as("schueler").get("/api/files/" + fileId + "/content").then()
                .header("Content-Disposition", startsWith("attachment"));
        as("schueler").delete("/api/files/" + fileId).then().statusCode(204);
    }

    @Test
    void pathTraversalInNameIsStripped() {
        long id = classroom("schueler", "4BHITM");
        int fileId = as("schueler")
                .multiPart("file", "../../etc/passwd", "x".getBytes(), "text/plain")
                .post("/api/classrooms/" + id + "/files").then().statusCode(201)
                .body("name", is("passwd"))
                .extract().path("id");
        as("schueler").delete("/api/files/" + fileId).then().statusCode(204);
    }

    @Test
    void tooLargeFilesAreRejected() {
        long id = classroom("schueler", "4BHITM");
        byte[] big = new byte[(int) (1.5 * 1024 * 1024)]; // Testlimit ist 1 MB
        as("schueler").multiPart("file", "gross.bin", big, "application/octet-stream")
                .post("/api/classrooms/" + id + "/files").then()
                .statusCode(413)
                .body("code", is("TOO_LARGE"));
    }

    @Test
    void foldersCanOnlyBeManagedByTeachersAndReps() {
        long id = classroom("schueler", "4BHITM");
        as("schueler").contentType(ContentType.JSON).body("{\"name\":\"Privat\"}")
                .post("/api/classrooms/" + id + "/folders").then().statusCode(403);

        int folderId = as("schueler2").contentType(ContentType.JSON).body("{\"name\":\"Wandertag\"}")
                .post("/api/classrooms/" + id + "/folders").then().statusCode(201).extract().path("id");
        as("lehrer").contentType(ContentType.JSON).body("{\"name\":\"wandertag\"}")
                .post("/api/classrooms/" + id + "/folders").then().statusCode(409).body("code", is("EXISTS"));
        as("lehrer").contentType(ContentType.JSON).body("{\"name\":\"\"}")
                .post("/api/classrooms/" + id + "/folders").then().statusCode(400);

        int fileId = as("schueler").multiPart("folderId", String.valueOf(folderId))
                .multiPart("file", "foto.jpg", new byte[]{1, 2, 3}, "image/jpeg")
                .post("/api/classrooms/" + id + "/files").then().statusCode(201).extract().path("id");
        as("schueler2").delete("/api/folders/" + folderId).then().statusCode(409).body("code", is("NOT_EMPTY"));
        as("lehrer").delete("/api/files/" + fileId).then().statusCode(204); // Lehrkraft darf fremde Dateien löschen
        as("schueler2").delete("/api/folders/" + folderId).then().statusCode(204);
    }

    @Test
    void folderOfOtherClassroomIsRejected() {
        long own = classroom("lehrer", "4BHITM");
        long other = classroom("lehrer", "4AHITM");
        long pos = folder(own, "POS");
        as("lehrer").multiPart("folderId", String.valueOf(pos))
                .multiPart("file", "x.txt", "x".getBytes(), "text/plain")
                .post("/api/classrooms/" + other + "/files").then().statusCode(404);
    }
}
