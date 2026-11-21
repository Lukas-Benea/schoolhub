package at.schoolhub.chat;

import at.schoolhub.files.FileService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.websockets.next.WebSocketConnection;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hält die offenen WebSocket-Verbindungen und verteilt Ereignisse an die richtigen Personen.
 * Eine Person kann mehrere Verbindungen haben (z. B. Laptop und Handy).
 * <p>Läuft in einer Instanz im Speicher. Für mehrere Backend-Instanzen bräuchte es einen
 * Pub/Sub-Kanal (z. B. PostgreSQL LISTEN/NOTIFY).</p>
 */
@ApplicationScoped
public class ChatHub {

    private static final Logger LOG = Logger.getLogger(ChatHub.class);

    @Inject
    ObjectMapper json;
    @Inject
    FileService files;

    private final Map<String, Long> userByConnection = new ConcurrentHashMap<>();
    private final Map<Long, Set<WebSocketConnection>> connectionsByUser = new ConcurrentHashMap<>();

    public void register(WebSocketConnection c, Long userId) {
        userByConnection.put(c.id(), userId);
        connectionsByUser.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).add(c);
    }

    public void unregister(WebSocketConnection c) {
        Long userId = userByConnection.remove(c.id());
        if (userId != null) {
            Set<WebSocketConnection> set = connectionsByUser.get(userId);
            if (set != null) {
                set.removeIf(x -> x.id().equals(c.id()));
                if (set.isEmpty()) connectionsByUser.remove(userId);
            }
        }
    }

    public Long userOf(WebSocketConnection c) {
        return userByConnection.get(c.id());
    }

    public boolean isOnline(Long userId) {
        return connectionsByUser.containsKey(userId);
    }

    /** Sendet sofort. */
    public void send(Collection<Long> userIds, Object event) {
        String text;
        try {
            text = json.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        for (Long id : userIds) {
            for (WebSocketConnection c : connectionsByUser.getOrDefault(id, Set.of())) {
                if (!c.isOpen()) continue;
                c.sendText(text).subscribe().with(ok -> {
                }, err -> LOG.debugf("Senden an %s fehlgeschlagen: %s", id, err.getMessage()));
            }
        }
    }

    /** Sendet erst, wenn die laufende Transaktion erfolgreich gespeichert ist – sonst sähen Clients Daten, die es nicht gibt. */
    public void sendAfterCommit(Collection<Long> userIds, Object event) {
        Set<Long> copy = Set.copyOf(userIds);
        files.afterCompletion(committed -> {
            if (committed) send(copy, event);
        });
    }
}
