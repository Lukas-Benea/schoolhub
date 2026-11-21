package at.schoolhub;

import io.restassured.http.ContentType;

import static io.restassured.RestAssured.given;

public final class TestAuth {

    private TestAuth() {
    }

    /** Meldet ein Demo-Konto an (Mock-Modus) und liefert das JWT. */
    public static String demoToken(String persona) {
        return given().contentType(ContentType.JSON)
                .body("{\"persona\":\"" + persona + "\"}")
                .post("/api/auth/login/demo")
                .then().statusCode(200)
                .extract().path("token");
    }
}
