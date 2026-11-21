package at.schoolhub.chat;

import at.schoolhub.TestAuth;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
class ChatResourceTest {

    static RequestSpecification as(String persona) {
        return given().auth().oauth2(TestAuth.demoToken(persona));
    }

    static long groupChat(String persona) {
        List<Map<String, Object>> list = as(persona).get("/api/chats").then().statusCode(200).extract().path("$");
        return list.stream().filter(c -> "GROUP".equals(c.get("type")) && "4BHITM".equals(c.get("title")))
                .map(c -> ((Number) c.get("id")).longValue()).findFirst().orElseThrow();
    }

    static long contactId(String persona, String name) {
        List<Map<String, Object>> list = as(persona).get("/api/chats/contacts").then().statusCode(200).extract().path("$");
        return list.stream().filter(c -> name.equals(c.get("name"))).map(c -> ((Number) c.get("id")).longValue())
                .findFirst().orElseThrow();
    }

    @Test
    void studentSeesClassChatAndDirectChats() {
        as("schueler").get("/api/chats").then()
                .statusCode(200)
                .body("find { it.type == 'GROUP' }.title", is("4BHITM"))
                .body("find { it.type == 'GROUP' }.subtitle", startsWith("Klassenchat"))
                .body("find { it.title == 'Thomas Huber' }.type", is("DIRECT"))
                .body("find { it.title == 'Thomas Huber' }.subtitle", is("Lehrkraft"))
                .body("find { it.title == 'Thomas Huber' }.lastMessage.preview", not(emptyOrNullString()));
    }

    @Test
    void adminHasNoChats() {
        long group = groupChat("schueler");
        as("admin").get("/api/chats").then().statusCode(200).body("size()", is(0));
        as("admin").get("/api/chats/" + group + "/messages").then().statusCode(404);
    }

    @Test
    void otherClassCannotReadClassChat() {
        long group = groupChat("schueler");
        as("schueler3").get("/api/chats/" + group + "/messages").then().statusCode(404);
        as("schueler3").multiPart("body", "Hallo?").post("/api/chats/" + group + "/messages").then().statusCode(404);
    }

    @Test
    void sendReadAndUnread() {
        long group = groupChat("schueler");
        as("schueler").contentType(ContentType.JSON).body("{}").post("/api/chats/" + group + "/read").then().statusCode(200);
        as("schueler").get("/api/chats/" + group).then().body("unreadCount", is(0));

        int id = as("schueler2").multiPart("body", "Wer hat das Ladekabel vergessen?")
                .post("/api/chats/" + group + "/messages").then()
                .statusCode(201)
                .body("sender.name", is("Jonas Mayer"))
                .body("sender.label", is("Klassensprecher:in"))
                .extract().path("id");

        as("schueler2").get("/api/chats/" + group).then().body("unreadCount", is(0)); // eigene zählt nicht
        as("schueler").get("/api/chats/" + group).then().body("unreadCount", is(1));
        as("schueler").get("/api/chats/" + group + "/messages").then()
                .body("messages[-1].id", is(id))
                .body("messages[-1].body", is("Wer hat das Ladekabel vergessen?"));

        as("schueler").contentType(ContentType.JSON).body("{\"lastReadId\":" + id + "}")
                .post("/api/chats/" + group + "/read").then().body("lastReadId", is(id));
        as("schueler").get("/api/chats/" + group).then().body("unreadCount", is(0));
        as("schueler2").get("/api/chats/" + group + "/messages").then()
                .body("reads.find { it.name == 'Mia Gruber' }.lastReadId", greaterThanOrEqualTo(id));
    }

    @Test
    void emptyMessagesAreRejected() {
        long group = groupChat("schueler");
        as("schueler").multiPart("body", "   ").post("/api/chats/" + group + "/messages").then()
                .statusCode(400).body("code", is("BODY"));
    }

    @Test
    void attachmentsAreVisibleOnlyToChatMembers() {
        long group = groupChat("schueler");
        Map<String, Object> msg = as("schueler")
                .multiPart("files", "notizen.txt", "Mitschrift POS".getBytes(StandardCharsets.UTF_8), "text/plain")
                .post("/api/chats/" + group + "/messages").then()
                .statusCode(201)
                .body("body", nullValue())
                .body("attachments[0].name", is("notizen.txt"))
                .extract().path("$");
        int fileId = (Integer) ((List<Map<String, Object>>) msg.get("attachments")).get(0).get("id");
        as("schueler2").get("/api/chat-files/" + fileId + "/content").then().statusCode(200).body(is("Mitschrift POS"));
        as("schueler3").get("/api/chat-files/" + fileId + "/content").then().statusCode(404);
    }

    @Test
    void onlyOwnMessagesCanBeDeleted() {
        long group = groupChat("schueler");
        int id = as("schueler").multiPart("body", "Ups, falscher Chat").post("/api/chats/" + group + "/messages")
                .then().statusCode(201).extract().path("id");
        as("schueler2").delete("/api/chat-messages/" + id).then().statusCode(403);
        as("schueler").delete("/api/chat-messages/" + id).then().statusCode(204);
        as("schueler2").get("/api/chats/" + group + "/messages").then()
                .body("messages.find { it.id == " + id + " }.deleted", is(true))
                .body("messages.find { it.id == " + id + " }.body", nullValue());
    }

    @Test
    void directChatsFollowClassMembership() {
        long emma = contactId("schueler", "Emma Wimmer");
        long first = ((Number) as("schueler").contentType(ContentType.JSON).body("{\"userId\":" + emma + "}")
                .post("/api/chats/direct").then().statusCode(200)
                .body("type", is("DIRECT"))
                .body("title", is("Emma Wimmer"))
                .extract().path("id")).longValue();
        long again = ((Number) as("schueler").contentType(ContentType.JSON).body("{\"userId\":" + emma + "}")
                .post("/api/chats/direct").then().statusCode(200).extract().path("id")).longValue();
        org.assertj.core.api.Assertions.assertThat(again).isEqualTo(first);

        // Clara Wieser geht in die 4AHITM – keine gemeinsame Klasse
        long clara = contactId("lehrer", "Clara Wieser");
        as("schueler").contentType(ContentType.JSON).body("{\"userId\":" + clara + "}")
                .post("/api/chats/direct").then().statusCode(403);
    }

    @Test
    void teachersCanReachAllTeachers() {
        as("lehrer").get("/api/chats/contacts").then()
                .statusCode(200)
                .body("findAll { it.group == 'TEACHER' }.size()", greaterThanOrEqualTo(12))
                .body("name", hasItem("Clara Wieser"));
        as("schueler").get("/api/chats/contacts").then()
                .body("name", not(hasItem("Clara Wieser")))
                .body("find { it.name == 'Thomas Huber' }.label", is("Klassenvorstand 4BHITM"));
    }

    @Test
    void searchFindsOnlyOwnChats() {
        as("schueler").get("/api/chats/search?q=klassenfoto").then()
                .statusCode(200)
                .body("chatTitle", hasItem("4BHITM"))
                .body("[0].excerpt", containsStringIgnoringCase("Klassenfoto"));
        as("schueler3").get("/api/chats/search?q=klassenfoto").then().body("size()", is(0));
        as("schueler").get("/api/chats/search?q=k").then().body("size()", is(0)); // zu kurz
        as("schueler").get("/api/chats/search?q=100%25").then().statusCode(200); // % wird escaped
    }

    @Test
    void wsTicketRequiresLogin() {
        given().post("/api/chats/ws-ticket").then().statusCode(401);
        as("schueler").post("/api/chats/ws-ticket").then().statusCode(200).body("ticket", not(emptyOrNullString()));
    }
}
