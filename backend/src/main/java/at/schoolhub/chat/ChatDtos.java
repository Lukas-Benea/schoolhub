package at.schoolhub.chat;

import java.time.Instant;
import java.util.List;

public final class ChatDtos {

    private ChatDtos() {
    }

    public record UserRef(Long id, String name, String label) {
    }

    public record LastMessage(Long id, String senderName, boolean mine, String preview, Instant createdAt) {
    }

    public record ChatSummary(Long id, String type, String title, String subtitle, Long classroomId, UserRef other,
                              LastMessage lastMessage, long unreadCount, int memberCount, boolean otherOnline) {
    }

    public record AttachmentDto(Long id, String name, String contentType, long size, boolean previewable) {
    }

    public record MessageDto(Long id, Long chatId, UserRef sender, String body, Instant createdAt, boolean deleted,
                             List<AttachmentDto> attachments, PollDto poll) {
    }

    public record PollOptionDto(Long id, String text, int votes, List<String> voters) {
    }

    /** Umfrage mit Ergebnis. {@code myVotes} ist nur in persönlichen Antworten gefüllt, nie in Live-Ereignissen. */
    public record PollDto(String question, boolean multiple, boolean anonymous, boolean closed, List<PollOptionDto> options,
                          int totalVoters, List<Long> myVotes, boolean canClose) {
    }

    public record PollRequest(String question, List<String> options, boolean multiple, boolean anonymous) {
    }

    public record VoteRequest(List<Long> optionIds) {
    }

    public record PollEvent(String type, Long chatId, Long messageId, PollDto poll) {
        public PollEvent(Long chatId, Long messageId, PollDto poll) {
            this("poll", chatId, messageId, poll);
        }
    }

    public record ReadState(Long userId, String name, long lastReadId) {
    }

    public record MessagePage(List<MessageDto> messages, boolean hasMore, List<ReadState> reads, int memberCount) {
    }

    public record Contact(Long id, String name, String label, String group) {
    }

    public record SearchHit(Long chatId, String chatTitle, Long messageId, String senderName, String excerpt,
                            Instant createdAt) {
    }

    public record ReadRequest(Long lastReadId) {
    }

    public record DirectRequest(Long userId) {
    }

    // ── Ereignisse über den WebSocket ─────────────────────────

    public record MessageEvent(String type, Long chatId, MessageDto message) {
        public MessageEvent(MessageDto m) {
            this("message", m.chatId(), m);
        }
    }

    public record DeletedEvent(String type, Long chatId, Long messageId) {
        public DeletedEvent(Long chatId, Long messageId) {
            this("message-deleted", chatId, messageId);
        }
    }

    public record ReadEvent(String type, Long chatId, Long userId, long lastReadId) {
        public ReadEvent(Long chatId, Long userId, long lastReadId) {
            this("read", chatId, userId, lastReadId);
        }
    }

    public record TypingEvent(String type, Long chatId, Long userId, String name) {
        public TypingEvent(Long chatId, Long userId, String name) {
            this("typing", chatId, userId, name);
        }
    }

    public record ChatEvent(String type, Long chatId) {
        public ChatEvent(Long chatId) {
            this("chat", chatId);
        }
    }
}
