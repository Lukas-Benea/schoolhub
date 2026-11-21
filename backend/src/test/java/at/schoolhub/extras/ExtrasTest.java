package at.schoolhub.extras;

import at.schoolhub.TestAuth;
import at.schoolhub.TestTime;
import at.schoolhub.untis.UntisCache;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.AuthSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

/** Stufe-8-Extras: Fehlstunden-Ampel, Hausübungen, freie Räume, Umfragen, iCal. */
@QuarkusTest
class ExtrasTest {

    @Inject
    UntisCache cache;

    static RequestSpecification as(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona));
    }

    // ── Fehlstunden-Ampel ─────────────────────────────────────

    @Test
    void absenceTrafficLight() {
        TestTime.install(LocalDateTime.of(2026, 11, 21, 10, 0));
        cache.evictUser(QuarkusTransaction.requiringNew().call(() -> AppUser.find(AuthSource.UNTIS, "htl-demo", "schueler").orElseThrow().id));
        as("schueler").get("/api/absences/stats").then()
                .statusCode(200)
                .body("semester", is("1. Semester"))
                .body("from", is("2026-09-01"))
                .body("held", greaterThan(300))
                .body("missed", greaterThan(10))
                .body("subjects.subjectCode", hasItems("POS", "AM", "D"))
                .body("subjects.level", everyItem(isOneOf("GREEN", "YELLOW", "RED")))
                .body("limit", is(30.0f));
        as("lehrer").get("/api/absences/stats").then().statusCode(200).body("subjects", empty());
    }

    // ── Hausübungen ───────────────────────────────────────────

    @Test
    void homeworkTracker() {
        int id = as("schueler").contentType(ContentType.JSON)
                .body("{\"title\":\"Übungsblatt 7\",\"subjectCode\":\"AM\",\"dueDate\":\"2026-11-25\"}")
                .post("/api/homework").then().statusCode(201).body("done", is(false)).extract().path("id");
        as("schueler").contentType(ContentType.JSON).body("{\"title\":\" \"}").post("/api/homework").then().statusCode(400);
        as("schueler").get("/api/homework").then().body("find { it.id == " + id + " }.subjectCode", is("AM"));
        as("schueler2").put("/api/homework/" + id).then().statusCode(anyOf(is(404), is(415)));
        as("schueler").contentType(ContentType.JSON).body("{\"done\":true}").put("/api/homework/" + id).then()
                .statusCode(200).body("done", is(true)).body("title", is("Übungsblatt 7"));
        as("schueler2").get("/api/homework").then().body("id", not(hasItem(id)));
        as("schueler").delete("/api/homework/" + id).then().statusCode(204);
    }

    // ── Freie Räume ───────────────────────────────────────────

    @Test
    void freeRooms() {
        // Dienstag, 24.11.: 4BHITM hat in Einheit 1 DBI im LAB2
        as("schueler").get("/api/rooms/free?date=2026-11-24").then()
                .statusCode(200)
                .body("timegrid.size()", is(10))
                .body("rooms.code", hasItems("E58", "LAB1", "BIB"))
                .body("rooms.find { it.code == 'LAB2' }.busyUnits", hasItem("1"))
                .body("rooms.find { it.code == 'AULA' }.busyUnits", empty());
        as("schueler").get("/api/rooms/free?date=morgen").then().statusCode(400);
    }

    // ── Umfragen ──────────────────────────────────────────────

    private static long groupChat(String persona) {
        List<Map<String, Object>> list = as(persona).get("/api/chats").then().extract().path("$");
        return list.stream().filter(c -> "GROUP".equals(c.get("type")) && "4BHITM".equals(c.get("title")))
                .map(c -> ((Number) c.get("id")).longValue()).findFirst().orElseThrow();
    }

    @Test
    void pollsInChat() {
        long chat = groupChat("schueler2");
        as("schueler2").contentType(ContentType.JSON).body("{\"question\":\"Wohin?\",\"options\":[\"Nur eine\"]}")
                .post("/api/chats/" + chat + "/polls").then().statusCode(400).body("code", is("OPTIONS"));

        Map<String, Object> msg = as("schueler2").contentType(ContentType.JSON)
                .body("{\"question\":\"Wohin geht der Wandertag?\",\"options\":[\"Kahlenberg\",\"Donauinsel\",\"Lainzer Tiergarten\"]}")
                .post("/api/chats/" + chat + "/polls").then().statusCode(201)
                .body("poll.options.size()", is(3)).body("poll.canClose", is(true)).extract().path("$");
        int id = (Integer) msg.get("id");
        List<Map<String, Object>> options = (List<Map<String, Object>>) ((Map<String, Object>) msg.get("poll")).get("options");
        int kahlenberg = (Integer) options.get(0).get("id");
        int donau = (Integer) options.get(1).get("id");

        as("schueler").contentType(ContentType.JSON).body("{\"optionIds\":[" + kahlenberg + "," + donau + "]}")
                .post("/api/polls/" + id + "/vote").then().statusCode(400).body("code", is("SINGLE"));
        as("schueler").contentType(ContentType.JSON).body("{\"optionIds\":[" + kahlenberg + "]}")
                .post("/api/polls/" + id + "/vote").then().statusCode(200)
                .body("options[0].votes", is(1)).body("options[0].voters", contains("Mia Gruber")).body("myVotes", contains(kahlenberg));
        // Stimme ändern
        as("schueler").contentType(ContentType.JSON).body("{\"optionIds\":[" + donau + "]}")
                .post("/api/polls/" + id + "/vote").then().body("options[0].votes", is(0)).body("options[1].votes", is(1));

        as("schueler").get("/api/chats/" + chat + "/messages").then()
                .body("messages.find { it.id == " + id + " }.poll.myVotes", contains(donau))
                .body("messages.find { it.id == " + id + " }.poll.totalVoters", is(1));

        // Andere Klasse darf nicht abstimmen
        as("schueler3").contentType(ContentType.JSON).body("{\"optionIds\":[" + donau + "]}")
                .post("/api/polls/" + id + "/vote").then().statusCode(404);
        // Nur wer gestartet hat, beendet
        as("schueler").post("/api/polls/" + id + "/close").then().statusCode(403);
        as("schueler2").post("/api/polls/" + id + "/close").then().statusCode(200).body("closed", is(true));
        as("schueler").contentType(ContentType.JSON).body("{\"optionIds\":[" + kahlenberg + "]}")
                .post("/api/polls/" + id + "/vote").then().statusCode(409);
    }

    // ── iCal ──────────────────────────────────────────────────

    @Test
    void icalSubscription() {
        TestTime.install(LocalDateTime.of(2026, 11, 21, 10, 0));
        as("schueler").delete("/api/ical").then().statusCode(204);
        as("schueler").get("/api/ical").then().body("link", nullValue());
        String url = as("schueler").post("/api/ical").then().statusCode(200).extract().path("link.url");
        assertThat(url).contains("/api/ical/feed/").endsWith(".ics");
        String path = url.substring(url.indexOf("/api/ical/feed/"));

        String ics = given().get(path).then().statusCode(200)
                .header("Content-Type", containsString("text/calendar")).extract().asString();
        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n")
                .contains("X-WR-CALNAME:SchoolHub – Mia Gruber")
                .contains("SUMMARY:POS")
                .contains("STATUS:CANCELLED")
                .contains("LOCATION:LAB1");
        assertThat(ics.lines()).allMatch(l -> l.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 75);

        // Neuer Link → alter funktioniert nicht mehr
        as("schueler").post("/api/ical").then().statusCode(200);
        given().get(path).then().statusCode(404);
        given().get("/api/ical/feed/kurz.ics").then().statusCode(404);
    }
}
