package at.schoolhub.timetable;

import at.schoolhub.TestAuth;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class ElementTimetableTest {

    static RequestSpecification as(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona));
    }

    private static final String WEEK = "&from=2026-11-23&to=2026-11-27";

    @Test
    void classTeacherAndRoomPlans() {
        as("schueler").get("/api/timetable/element?type=klasse&name=4AHITM" + WEEK).then().statusCode(200)
                .body("lessons.size()", greaterThan(10))
                .body("lessons.every { it.klassen.contains('4AHITM') }", is(true))
                .body("lessons.every { it.note == null }", is(true));
        as("schueler").get("/api/timetable/element?type=lehrer&name=hub" + WEEK).then().statusCode(200)
                .body("lessons.size()", greaterThan(0))
                .body("lessons.every { l -> l.teachers.any { it.code == 'HUB' || it.originalCode == 'HUB' } }", is(true));
        as("schueler").get("/api/timetable/element?type=raum&name=LAB1" + WEEK).then().statusCode(200)
                .body("lessons.size()", greaterThan(0))
                .body("lessons.every { l -> l.rooms.any { it.code == 'LAB1' } }", is(true));
    }

    @Test
    void unknownElementAndBadInput() {
        as("schueler").get("/api/timetable/element?type=raum&name=XYZ" + WEEK).then().statusCode(404);
        as("schueler").get("/api/timetable/element?type=schule&name=4AHITM" + WEEK).then().statusCode(400);
        as("schueler").get("/api/timetable/element?type=klasse&name=4A%3Bdrop" + WEEK).then().statusCode(400);
    }
}
