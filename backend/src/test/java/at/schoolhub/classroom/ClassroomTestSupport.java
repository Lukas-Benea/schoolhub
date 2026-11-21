package at.schoolhub.classroom;

import at.schoolhub.TestAuth;
import io.restassured.specification.RequestSpecification;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;

final class ClassroomTestSupport {

    private ClassroomTestSupport() {
    }

    static RequestSpecification as(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona));
    }

    static long classroomId(String persona, String name) {
        List<Map<String, Object>> list = as(persona).get("/api/classrooms").then().statusCode(200).extract().path("$");
        return list.stream().filter(c -> name.equals(c.get("name"))).map(c -> ((Number) c.get("id")).longValue())
                .findFirst().orElseThrow();
    }

    static long userId(long classroomId, String displayName) {
        List<Map<String, Object>> members = as("lehrer").get("/api/classrooms/" + classroomId + "/members")
                .then().statusCode(200).extract().path("$");
        return members.stream().filter(m -> displayName.equals(m.get("displayName")))
                .map(m -> ((Number) m.get("userId")).longValue()).findFirst().orElseThrow();
    }
}
