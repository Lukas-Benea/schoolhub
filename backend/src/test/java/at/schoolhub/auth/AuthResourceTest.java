package at.schoolhub.auth;

import at.schoolhub.TestAuth;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class AuthResourceTest {

    @Test
    void configShowsMockModeAndPersonas() {
        given().get("/api/auth/config").then()
                .statusCode(200)
                .body("mockMode", is(true))
                .body("loginTypes", hasItems("PASSWORD", "SECRET"))
                .body("demoPersonas.key", contains("schueler", "lehrer", "admin"));
    }

    @Test
    void demoStudentLogin() {
        given().contentType(ContentType.JSON).body("{\"persona\":\"schueler\"}")
                .post("/api/auth/login/demo").then()
                .statusCode(200)
                .body("token", not(emptyOrNullString()))
                .body("user.role", is("SCHUELER"))
                .body("user.klasse", is("4BHITM"))
                .body("user.displayName", is("Mia Gruber"))
                .body("user.untisConnected", is(true));
    }

    @Test
    void untisPasswordLogin() {
        given().contentType(ContentType.JSON)
                .body("{\"username\":\"schueler2\",\"secret\":\"demo\",\"type\":\"PASSWORD\"}")
                .post("/api/auth/login/untis").then()
                .statusCode(200)
                .body("user.username", is("schueler2"))
                .body("user.role", is("SCHUELER"));
    }

    @Test
    void untisSecretLoginGivesTeacherRole() {
        given().contentType(ContentType.JSON)
                .body("{\"username\":\"lehrer\",\"secret\":\"JBSW Y3DP EHPK 3PXP\",\"type\":\"SECRET\"}")
                .post("/api/auth/login/untis").then()
                .statusCode(200)
                .body("user.role", is("LEHRER"));
    }

    @Test
    void wrongUntisPasswordIs401() {
        given().contentType(ContentType.JSON)
                .body("{\"username\":\"schueler\",\"secret\":\"falsch\",\"type\":\"PASSWORD\"}")
                .post("/api/auth/login/untis").then()
                .statusCode(401)
                .body("code", is("UNTIS_BAD_CREDENTIALS"))
                .body("message", containsString("falsch"));
    }

    @Test
    void missingFieldsAre400() {
        given().contentType(ContentType.JSON)
                .body("{\"secret\":\"demo\",\"type\":\"PASSWORD\"}")
                .post("/api/auth/login/untis").then()
                .statusCode(400);
    }

    @Test
    void localAdminLogin() {
        given().contentType(ContentType.JSON)
                .body("{\"username\":\"admin\",\"password\":\"admin-test\"}")
                .post("/api/auth/login/local").then()
                .statusCode(200)
                .body("user.role", is("ADMIN"))
                .body("user.untisConnected", is(false));

        given().contentType(ContentType.JSON)
                .body("{\"username\":\"admin\",\"password\":\"nope\"}")
                .post("/api/auth/login/local").then()
                .statusCode(401)
                .body("code", is("BAD_CREDENTIALS"));
    }

    @Test
    void meRequiresToken() {
        given().get("/api/auth/me").then().statusCode(401);
        given().auth().oauth2("kaputt.token.xyz").get("/api/auth/me").then().statusCode(401);
        given().auth().oauth2(TestAuth.demoToken("lehrer")).get("/api/auth/me").then()
                .statusCode(200)
                .body("role", is("LEHRER"))
                .body("displayName", is("Thomas Huber"));
    }

    @Test
    void adminEndpointsNeedAdminRole() {
        given().auth().oauth2(TestAuth.demoToken("schueler")).get("/api/admin/status").then().statusCode(403);
        given().auth().oauth2(TestAuth.demoToken("admin")).get("/api/admin/status").then()
                .statusCode(200)
                .body("untisMode", is("mock"))
                .body("cacheMinutes", is(15));
    }
}
