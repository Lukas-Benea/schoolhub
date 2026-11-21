package at.schoolhub.chat;

import at.schoolhub.TestAuth;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Echte WebSocket-Verbindungen gegen den laufenden Server (JDK-Client). */
@QuarkusTest
class ChatSocketTest {

    @TestHTTPResource("/")
    URI base;

    /** Sammelt eingehende Texte; {@code closed} wird mit dem Close-Code erfüllt. */
    static class Collector implements WebSocket.Listener {
        final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();
        private final StringBuilder partial = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                messages.add(partial.toString());
                partial.setLength(0);
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
            closed.complete(statusCode);
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            closed.complete(-1);
        }

        String next(String type) throws InterruptedException {
            long until = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < until) {
                String m = messages.poll(200, TimeUnit.MILLISECONDS);
                if (m != null && m.contains("\"type\":\"" + type + "\"")) return m;
            }
            throw new AssertionError("Kein Ereignis vom Typ " + type + " erhalten");
        }
    }

    private String ticket(String token) {
        return given().auth().oauth2(token).post("/api/chats/ws-ticket").then().statusCode(200).extract().path("ticket");
    }

    private WebSocket connect(String ticket, Collector c) throws Exception {
        URI uri = URI.create("ws://" + base.getHost() + ":" + base.getPort() + "/ws/chat?ticket=" + ticket);
        return HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(uri, c).get(5, TimeUnit.SECONDS);
    }

    private long groupChat(String token) {
        List<Map<String, Object>> list = given().auth().oauth2(token).get("/api/chats").then().extract().path("$");
        return list.stream().filter(c -> "GROUP".equals(c.get("type")) && "4BHITM".equals(c.get("title")))
                .map(c -> ((Number) c.get("id")).longValue()).findFirst().orElseThrow();
    }

    @Test
    void newMessagesArriveLive() throws Exception {
        String mia = TestAuth.demoToken("schueler");
        String jonas = TestAuth.demoToken("schueler2");
        long group = groupChat(mia);

        Collector c = new Collector();
        WebSocket ws = connect(ticket(mia), c);
        c.next("hello");

        given().auth().oauth2(jonas).multiPart("body", "Live-Test 123").post("/api/chats/" + group + "/messages")
                .then().statusCode(201);

        String event = c.next("message");
        assertThat(event).contains("\"chatId\":" + group).contains("Live-Test 123").contains("Jonas Mayer");
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "fertig").get(2, TimeUnit.SECONDS);
    }

    @Test
    void typingIsForwardedToOthers() throws Exception {
        String mia = TestAuth.demoToken("schueler");
        String jonas = TestAuth.demoToken("schueler2");
        long group = groupChat(mia);

        Collector miaEvents = new Collector();
        WebSocket miaWs = connect(ticket(mia), miaEvents);
        miaEvents.next("hello");
        Collector jonasEvents = new Collector();
        WebSocket jonasWs = connect(ticket(jonas), jonasEvents);
        jonasEvents.next("hello");

        jonasWs.sendText("{\"type\":\"typing\",\"chatId\":" + group + "}", true).get(2, TimeUnit.SECONDS);
        assertThat(miaEvents.next("typing")).contains("Jonas Mayer");

        miaWs.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS);
        jonasWs.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS);
    }

    @Test
    void readReceiptsArriveLive() throws Exception {
        String mia = TestAuth.demoToken("schueler");
        String jonas = TestAuth.demoToken("schueler2");
        long group = groupChat(mia);
        int id = given().auth().oauth2(jonas).multiPart("body", "Bitte lesen").post("/api/chats/" + group + "/messages")
                .then().extract().path("id");

        Collector jonasEvents = new Collector();
        WebSocket ws = connect(ticket(jonas), jonasEvents);
        jonasEvents.next("hello");
        given().auth().oauth2(mia).contentType("application/json").body("{\"lastReadId\":" + id + "}")
                .post("/api/chats/" + group + "/read").then().statusCode(200);
        assertThat(jonasEvents.next("read")).contains("\"lastReadId\":" + id);
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS);
    }

    @Test
    void invalidOrReusedTicketIsRejected() throws Exception {
        Collector bad = new Collector();
        connect("gibt-es-nicht", bad);
        assertThat(bad.closed.get(5, TimeUnit.SECONDS)).isEqualTo(ChatSocket.UNAUTHORIZED);

        String t = ticket(TestAuth.demoToken("schueler"));
        Collector first = new Collector();
        WebSocket ok = connect(t, first);
        first.next("hello");
        Collector second = new Collector();
        connect(t, second);
        assertThat(second.closed.get(5, TimeUnit.SECONDS)).isEqualTo(ChatSocket.UNAUTHORIZED);
        ok.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS);
    }

    @Test
    void queryParamParsing() {
        assertThat(ChatSocket.queryParam("a=1&ticket=abc%2Bx", "ticket")).isEqualTo("abc+x");
        assertThat(ChatSocket.queryParam(null, "ticket")).isNull();
        assertThat(ChatSocket.queryParam("ticketx=1", "ticket")).isNull();
    }
}
