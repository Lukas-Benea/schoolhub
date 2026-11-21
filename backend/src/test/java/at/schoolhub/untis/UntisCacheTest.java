package at.schoolhub.untis;

import at.schoolhub.TestAuth;
import at.schoolhub.TestTime;
import at.schoolhub.untis.mock.MockUntisGateway;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.AuthSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.mockito.InjectSpy;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Untis darf höchstens alle 15 Minuten gefragt werden – auch wenn die App öfter lädt. */
@QuarkusTest
class UntisCacheTest {

    @InjectSpy
    MockUntisGateway untis;
    @Inject
    UntisCache cache;

    private TestTime clock;
    private String token;
    private static final LocalDate MONDAY = LocalDate.of(2027, 3, 1);
    private static final String WEEK = "from=2027-03-01&to=2027-03-05";

    @BeforeEach
    void setUp() {
        clock = TestTime.install(LocalDateTime.of(2027, 3, 1, 9, 0));
        token = TestAuth.demoToken("schueler3");
        Long userId = QuarkusTransaction.requiringNew().call(() ->
                AppUser.find(AuthSource.UNTIS, "htl-demo", "schueler3").orElseThrow().id);
        cache.evictUser(userId);
        clearInvocations(untis);
    }

    @Test
    void secondRequestWithin15MinutesIsServedFromCache() {
        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then().statusCode(200);
        clock.advanceMinutes(14);
        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then().statusCode(200);

        verify(untis, times(1)).timetable(any(), eq(MONDAY), eq(MONDAY.plusDays(6)));
        verify(untis, times(1)).masterData(any());
    }

    @Test
    void afterFifteenMinutesUntisIsAskedAgain() {
        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then().statusCode(200);
        clock.advanceMinutes(16);
        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then().statusCode(200);

        verify(untis, times(2)).timetable(any(), eq(MONDAY), eq(MONDAY.plusDays(6)));
        verify(untis, times(1)).masterData(any()); // Stammdaten: 24 h
    }

    @Test
    void refreshButtonRespectsLimit() {
        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then().statusCode(200);
        clock.advanceMinutes(5);
        given().auth().oauth2(token).post("/api/timetable/refresh?date=2027-03-03").then()
                .statusCode(200)
                .body("refreshed", is(false));
        clock.advanceMinutes(11);
        given().auth().oauth2(token).post("/api/timetable/refresh?date=2027-03-03").then()
                .statusCode(200)
                .body("refreshed", is(true));
        verify(untis, times(2)).timetable(any(), eq(MONDAY), eq(MONDAY.plusDays(6)));
    }

    @Test
    void staleDataIsServedWhenUntisIsDown() {
        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then().statusCode(200).body("stale", is(false));
        clock.advanceMinutes(20);
        doThrow(new UntisException(UntisException.Kind.UNAVAILABLE, 503, "down"))
                .when(untis).timetable(any(), any(), any());

        given().auth().oauth2(token).get("/api/timetable?" + WEEK).then()
                .statusCode(200)
                .body("stale", is(true));
    }
}
