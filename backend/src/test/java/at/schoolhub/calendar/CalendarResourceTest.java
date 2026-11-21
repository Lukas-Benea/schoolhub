package at.schoolhub.calendar;

import at.schoolhub.TestAuth;
import at.schoolhub.TestTime;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class CalendarResourceTest {

    /** Feste Woche ohne Demo-Termine: Mo 1.3.2027 */
    private static final String MONDAY = "2027-03-01";
    private static final String RANGE = "from=2027-03-01&to=2027-03-31";

    @BeforeEach
    void fixTime() {
        TestTime.install(LocalDateTime.of(2027, 3, 1, 9, 0));
    }

    static RequestSpecification as(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona));
    }

    static long classroom(String persona, String name) {
        List<Map<String, Object>> list = as(persona).get("/api/classrooms").then().extract().path("$");
        return list.stream().filter(c -> name.equals(c.get("name"))).map(c -> ((Number) c.get("id")).longValue())
                .findFirst().orElseThrow();
    }

    private static String classEvent(long classroomId, String title, String date, String subject, String kind) {
        return """
                {"scope":"CLASS","classroomId":%d,"kind":"%s","title":"%s","subjectCode":%s,"date":"%s",
                 "startTime":"09:55","endTime":"10:45"}""".formatted(classroomId, kind, title,
                subject == null ? "null" : "\"" + subject + "\"", date);
    }

    private static int create(String persona, String body) {
        return as(persona).contentType(ContentType.JSON).body(body).post("/api/calendar/events")
                .then().statusCode(201).extract().path("id");
    }

    @Test
    void onlyTeachersAndRepsCreateClassEvents() {
        long c = classroom("schueler", "4BHITM");
        as("schueler").contentType(ContentType.JSON).body(classEvent(c, "Test POS", "2027-03-03", "POS", "TEST"))
                .post("/api/calendar/events").then().statusCode(403);
        int byRep = create("schueler2", classEvent(c, "Referat GGP", "2027-03-04", "GGP", "ABGABE"));
        int byTeacher = create("lehrer", classEvent(c, "Test POS: Streams", "2027-03-08", "POS", "TEST"));

        as("schueler").get("/api/calendar?" + RANGE).then()
                .statusCode(200)
                .body("events.find { it.id == " + byRep + " }.classroomName", is("4BHITM"))
                .body("events.find { it.id == " + byTeacher + " }.kindLabel", is("Test"))
                .body("events.find { it.id == " + byTeacher + " }.canEdit", is(false));
        // Andere Klasse sieht nichts
        as("schueler3").get("/api/calendar?" + RANGE).then().body("events.id", not(hasItem(byTeacher)));

        as("lehrer").delete("/api/calendar/events/" + byRep).then().statusCode(204); // Lehrkraft der Klasse darf
        as("lehrer").delete("/api/calendar/events/" + byTeacher).then().statusCode(204);
    }

    @Test
    void privateEventsStayPrivate() {
        int id = create("schueler", """
                {"scope":"PRIVATE","kind":"TERMIN","title":"Fahrstunde","date":"2027-03-05","startTime":"16:00"}""");
        as("schueler").get("/api/calendar?" + RANGE).then()
                .body("events.find { it.id == " + id + " }.scope", is("PRIVATE"))
                .body("events.find { it.id == " + id + " }.canEdit", is(true));
        as("schueler2").get("/api/calendar?" + RANGE).then().body("events.id", not(hasItem(id)));
        as("lehrer").delete("/api/calendar/events/" + id).then().statusCode(404);
        as("schueler").delete("/api/calendar/events/" + id).then().statusCode(204);
    }

    @Test
    void creatorAndTeachersEditOthersCannot() {
        long c = classroom("schueler", "4BHITM");
        int id = create("schueler2", classEvent(c, "Abgabe Plakat", "2027-03-10", null, "ABGABE"));
        String update = classEvent(c, "Abgabe Plakat (verschoben)", "2027-03-12", null, "ABGABE");
        as("schueler").contentType(ContentType.JSON).body(update).put("/api/calendar/events/" + id).then().statusCode(403);
        as("schueler2").contentType(ContentType.JSON).body(update).put("/api/calendar/events/" + id).then()
                .statusCode(200).body("title", is("Abgabe Plakat (verschoben)")).body("date", is("2027-03-12"));
        as("schueler2").contentType(ContentType.JSON)
                .body("{\"scope\":\"PRIVATE\",\"kind\":\"ABGABE\",\"title\":\"x\",\"date\":\"2027-03-12\"}")
                .put("/api/calendar/events/" + id).then().statusCode(400).body("code", is("SCOPE"));
        as("schueler2").delete("/api/calendar/events/" + id).then().statusCode(204);
    }

    @Test
    void validation() {
        long c = classroom("lehrer", "4BHITM");
        as("lehrer").contentType(ContentType.JSON).body("{\"scope\":\"CLASS\",\"classroomId\":" + c + ",\"kind\":\"TEST\",\"title\":\" \",\"date\":\"2027-03-03\"}")
                .post("/api/calendar/events").then().statusCode(400).body("code", is("TITLE"));
        as("lehrer").contentType(ContentType.JSON).body("{\"scope\":\"CLASS\",\"kind\":\"TEST\",\"title\":\"x\",\"date\":\"2027-03-03\"}")
                .post("/api/calendar/events").then().statusCode(400).body("code", is("CLASS"));
        as("lehrer").contentType(ContentType.JSON).body("{\"scope\":\"PRIVATE\",\"kind\":\"TEST\",\"title\":\"x\",\"date\":\"2027-03-03\",\"startTime\":\"10:00\",\"endTime\":\"09:00\"}")
                .post("/api/calendar/events").then().statusCode(400).body("code", is("TIME"));
        as("lehrer").contentType(ContentType.JSON).body("{\"scope\":\"PRIVATE\",\"kind\":\"PARTY\",\"title\":\"x\",\"date\":\"2027-03-03\"}")
                .post("/api/calendar/events").then().statusCode(400);
        as("lehrer").get("/api/calendar?from=2027-01-01&to=2027-12-31").then().statusCode(400).body("code", is("RANGE"));
    }

    @Test
    void remindersDefaultAndCustom() {
        int id = create("schueler", """
                {"scope":"PRIVATE","kind":"TEST","title":"Führerschein Theorie","date":"2027-03-08"}""");
        as("schueler").get("/api/calendar?" + RANGE).then()
                .body("events.find { it.id == " + id + " }.reminders", contains(7, 3, 1))
                .body("events.find { it.id == " + id + " }.customReminders", is(false));

        // 1.3. → 8.3. sind 7 Tage: Standard-Erinnerung "7" greift heute
        as("schueler").get("/api/calendar/upcoming?days=14").then()
                .body("find { it.event.id == " + id + " }.daysUntil", is(7))
                .body("find { it.event.id == " + id + " }.remindToday", is(true));

        as("schueler").contentType(ContentType.JSON).body("{\"days\":[2,14,2,99]}")
                .put("/api/calendar/events/" + id + "/reminders").then().statusCode(400);
        as("schueler").contentType(ContentType.JSON).body("{\"days\":[2,14,2]}")
                .put("/api/calendar/events/" + id + "/reminders").then()
                .statusCode(200).body("reminders", contains(14, 2)).body("customReminders", is(true));
        as("schueler").get("/api/calendar/upcoming?days=14").then()
                .body("find { it.event.id == " + id + " }.remindToday", is(false));

        as("schueler").contentType(ContentType.JSON).body("{\"days\":null}")
                .put("/api/calendar/events/" + id + "/reminders").then().body("customReminders", is(false));
        as("schueler").delete("/api/calendar/events/" + id).then().statusCode(204);
    }

    @Test
    void defaultRemindersComeFromSettings() {
        String token = TestAuth.demoToken("schueler3");
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body("{\"theme\":\"system\",\"defaultView\":\"WEEK\",\"showWeekend\":false,\"reminderDays\":[1,10,1]}")
                .put("/api/settings").then().statusCode(200).body("reminderDays", contains(10, 1));
        given().auth().oauth2(token).get("/api/calendar/options").then()
                .body("defaultReminders", contains(10, 1))
                .body("kinds.value", hasItems("SCHULARBEIT", "TEST", "ABGABE", "TERMIN"))
                .body("classrooms", empty()); // Schüler:in ohne Klassensprecher-Rolle
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body("{\"theme\":\"system\",\"defaultView\":\"WEEK\",\"showWeekend\":false,\"reminderDays\":[7,3,1]}")
                .put("/api/settings").then().statusCode(200);
    }

    @Test
    void untisExamsAppearAndAreReplacedByClassEvents() {
        // Mock-Stundenplan: 4BHITM hat jede Woche eine Prüfung aus Untis
        List<Map<String, Object>> untis = as("schueler").get("/api/calendar?" + RANGE).then()
                .body("untisIncluded", is(true))
                .extract().path("events.findAll { it.source == 'UNTIS' }");
        org.assertj.core.api.Assertions.assertThat(untis).isNotEmpty();
        Map<String, Object> exam = untis.get(0);
        org.assertj.core.api.Assertions.assertThat(exam.get("canEdit")).isEqualTo(false);

        long c = classroom("lehrer", "4BHITM");
        int id = create("lehrer", classEvent(c, "Eigener Eintrag", (String) exam.get("date"), (String) exam.get("subjectCode"), "TEST"));
        as("schueler").get("/api/calendar?" + RANGE).then()
                .body("events.findAll { it.date == '" + exam.get("date") + "' && it.subjectCode == '" + exam.get("subjectCode") + "' }.size()", is(1));
        as("lehrer").delete("/api/calendar/events/" + id).then().statusCode(204);
    }

    @Test
    void classEventsMarkTimetableLessons() {
        long c = classroom("lehrer", "4BHITM");
        // Montag, 3. Stunde 09:55: POS in 4BHITM
        int id = create("lehrer", classEvent(c, "Test POS", MONDAY, "POS", "TEST"));
        as("schueler").get("/api/timetable?from=" + MONDAY + "&to=2027-03-07").then()
                .body("lessons.find { it.date == '" + MONDAY + "' && it.start == '09:55:00' }.eventTitle", is("Test POS"))
                .body("lessons.find { it.date == '" + MONDAY + "' && it.start == '08:00:00' }.eventTitle", nullValue());
        as("lehrer").delete("/api/calendar/events/" + id).then().statusCode(204);
    }

    @Test
    void adminSeesNoClassEventsButCanUsePrivate() {
        as("admin").get("/api/calendar?" + RANGE).then().statusCode(200).body("untisIncluded", is(false));
    }
}
