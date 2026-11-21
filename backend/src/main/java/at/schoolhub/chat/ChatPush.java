package at.schoolhub.chat;

import at.schoolhub.classroom.Classroom;
import at.schoolhub.files.FileService;
import at.schoolhub.push.PushService;
import at.schoolhub.push.PushService.Notification;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.UserSettings;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;

/**
 * Push für neue Chat-Nachrichten – nur an Personen, die gerade keine offene Verbindung haben
 * (wer die App offen hat, sieht die Nachricht ohnehin live). Gleiche Chats ersetzen ihre Benachrichtigung.
 */
@ApplicationScoped
public class ChatPush {

    @Inject
    ChatHub hub;
    @Inject
    PushService push;
    @Inject
    FileService files;
    @Inject
    org.eclipse.microprofile.context.ManagedExecutor executor;

    /** Muss in der Transaktion des Sendens aufgerufen werden; verschickt nach dem Commit. */
    public void afterCommit(Chat chat, AppUser sender, ChatDtos.MessageDto msg, List<Long> recipients) {
        String title;
        if (chat.type == Chat.Type.GROUP) {
            Classroom room = Classroom.findById(chat.classroomId);
            title = (room != null ? room.name : "Klassenchat") + ": " + sender.displayName;
        } else {
            title = sender.displayName;
        }
        String body = msg.body() != null ? msg.body()
                : msg.attachments().size() == 1 ? "Hat eine Datei geschickt" : "Hat " + msg.attachments().size() + " Dateien geschickt";
        String text = body.length() > 180 ? body.substring(0, 180) + " …" : body;
        List<Long> targets = recipients.stream().filter(id -> !id.equals(sender.id)).toList();
        Long chatId = chat.id;
        files.afterCompletion(committed -> {
            if (!committed) return;
            List<Long> offline = targets.stream().filter(id -> !hub.isOnline(id)).toList();
            if (offline.isEmpty()) return;
            // Datenbank-Abfragen und Versand im Hintergrund, nicht im Abschluss der Transaktion
            executor.runAsync(() -> {
                for (Long id : offline) {
                    boolean wants = QuarkusTransaction.requiringNew().call(() -> UserSettings.forUser(id).pushChat);
                    if (wants) push.send(id, new Notification(title, text, "/chats/" + chatId, "chat-" + chatId, true, 6 * 3600));
                }
            });
        });
    }
}
