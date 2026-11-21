package at.schoolhub.push;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/** Verschickt Benachrichtigungen an alle Geräte einer Person und räumt abgelaufene Abos auf. */
@ApplicationScoped
public class PushService {

    private static final Logger LOG = Logger.getLogger(PushService.class);

    /** Eine Benachrichtigung. {@code url} wird beim Antippen geöffnet, gleiche {@code tag}s ersetzen einander. */
    public record Notification(String title, String body, String url, String tag, boolean urgent, int ttlSeconds) {
        public static Notification reminder(String title, String body, String url, String tag) {
            return new Notification(title, body, url, tag, false, 24 * 3600);
        }
    }

    public record SendResult(int sent, int failed, int removed) {
    }

    @Inject
    PushSender sender;
    @Inject
    ObjectMapper json;
    @Inject
    EntityManager em;
    @Inject
    ManagedExecutor executor;

    public SendResult send(Long userId, Notification n) {
        List<PushSubscription> subs = QuarkusTransaction.requiringNew().call(() -> PushSubscription.list("userId", userId));
        if (subs.isEmpty()) return new SendResult(0, 0, 0);
        byte[] payload = payload(n);
        int sent = 0, failed = 0, removed = 0;
        for (PushSubscription s : subs) {
            PushSender.Result r = sender.send(s, payload, n.ttlSeconds(), n.urgent() ? "high" : "normal", n.tag());
            switch (r) {
                case OK -> {
                    sent++;
                    QuarkusTransaction.requiringNew().run(() -> em.createQuery(
                                    "update PushSubscription s set s.lastSuccessAt = :t, s.failureCount = 0 where s.id = :id")
                            .setParameter("t", Instant.now()).setParameter("id", s.id).executeUpdate());
                }
                case GONE -> {
                    removed++;
                    QuarkusTransaction.requiringNew().run(() -> PushSubscription.deleteById(s.id));
                }
                case FAILED -> {
                    failed++;
                    // Nach 10 Fehlschlägen in Folge ist das Abo vermutlich tot
                    QuarkusTransaction.requiringNew().run(() -> {
                        em.createQuery("update PushSubscription s set s.failureCount = s.failureCount + 1 where s.id = :id")
                                .setParameter("id", s.id).executeUpdate();
                        PushSubscription.delete("id = ?1 and failureCount >= 10", s.id);
                    });
                }
            }
        }
        return new SendResult(sent, failed, removed);
    }

    /** Im Hintergrund senden (z. B. Chat), damit Anfragen nicht auf Push-Dienste warten. */
    public void sendAsync(Long userId, Notification n) {
        executor.runAsync(() -> {
            try {
                send(userId, n);
            } catch (RuntimeException e) {
                LOG.warnf("Push an %d fehlgeschlagen: %s", userId, e.getMessage());
            }
        });
    }

    /**
     * Format, das der Angular-Service-Worker (ngsw) direkt anzeigt; beim Antippen öffnet er {@code url}.
     */
    byte[] payload(Notification n) {
        ObjectNode root = json.createObjectNode();
        ObjectNode note = root.putObject("notification");
        note.put("title", n.title());
        note.put("body", n.body());
        note.put("icon", "/icons/icon-192x192.png");
        note.put("badge", "/icons/badge-96x96.png");
        note.put("lang", "de");
        if (n.tag() != null) {
            note.put("tag", n.tag());
            note.put("renotify", true);
        }
        ObjectNode click = note.putObject("data").putObject("onActionClick").putObject("default");
        click.put("operation", "navigateLastFocusedOrOpen");
        click.put("url", n.url());
        String s = root.toString();
        // Längenlimit von Web Push (≈ 4 KB verschlüsselt): Text notfalls kürzen
        if (s.length() > 3000) {
            note.put("body", n.body().substring(0, Math.min(n.body().length(), 1000)) + " …");
            s = root.toString();
        }
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
