package at.schoolhub.chat;

import jakarta.enterprise.context.ApplicationScoped;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Einmal-Tickets für den WebSocket-Aufbau. Browser können beim WebSocket keinen Authorization-Header
 * setzen; statt das JWT in die URL zu schreiben (landet in Logs), holt der Client per REST ein
 * Ticket, das 30 Sekunden gilt und nur einmal verwendet werden kann.
 */
@ApplicationScoped
public class WsTickets {

    static final long TTL_SECONDS = 30;

    private record Ticket(Long userId, Instant expires) {
    }

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Ticket> tickets = new ConcurrentHashMap<>();

    public String issue(Long userId) {
        Instant now = Instant.now();
        tickets.values().removeIf(t -> t.expires().isBefore(now));
        byte[] raw = new byte[24];
        random.nextBytes(raw);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        tickets.put(ticket, new Ticket(userId, now.plusSeconds(TTL_SECONDS)));
        return ticket;
    }

    /** Liefert den Benutzer und entwertet das Ticket. */
    public Optional<Long> consume(String ticket) {
        if (ticket == null) return Optional.empty();
        Ticket t = tickets.remove(ticket);
        if (t == null || t.expires().isBefore(Instant.now())) return Optional.empty();
        return Optional.of(t.userId());
    }
}
