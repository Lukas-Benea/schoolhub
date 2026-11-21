package at.schoolhub.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.websockets.next.CloseReason;
import io.quarkus.websockets.next.OnClose;
import io.quarkus.websockets.next.OnOpen;
import io.quarkus.websockets.next.OnTextMessage;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;
import jakarta.inject.Inject;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * Live-Kanal für Chats: {@code /ws/chat?ticket=…}. Nachrichten werden per REST geschickt;
 * über den Socket kommen nur Ereignisse (neue Nachricht, gelesen, tippt …).
 * Vom Client wird nur {@code {"type":"typing","chatId":1}} angenommen.
 */
@WebSocket(path = "/ws/chat")
public class ChatSocket {

    static final int UNAUTHORIZED = 4401;

    @Inject
    ChatHub hub;
    @Inject
    WsTickets tickets;
    @Inject
    ChatService chats;
    @Inject
    ObjectMapper json;

    @OnOpen
    public void onOpen(WebSocketConnection connection) {
        String ticket = queryParam(connection.handshakeRequest().query(), "ticket");
        var user = tickets.consume(ticket);
        if (user.isEmpty()) {
            connection.closeAndAwait(new CloseReason(UNAUTHORIZED, "Ticket ungültig oder abgelaufen"));
            return;
        }
        hub.register(connection, user.get());
        connection.sendTextAndAwait("{\"type\":\"hello\"}");
    }

    @OnClose
    public void onClose(WebSocketConnection connection) {
        hub.unregister(connection);
    }

    @OnTextMessage
    public void onText(String text, WebSocketConnection connection) {
        Long userId = hub.userOf(connection);
        if (userId == null) return;
        try {
            JsonNode node = json.readTree(text);
            if ("typing".equals(node.path("type").asText()) && node.hasNonNull("chatId")) {
                chats.typing(userId, node.get("chatId").asLong());
            }
        } catch (Exception ignored) {
            // Ungültige Nachrichten werden ignoriert
        }
    }

    static String queryParam(String query, String name) {
        if (query == null) return null;
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(name)) {
                return URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }
}
