package at.schoolhub.chat;

import at.schoolhub.chat.ChatDtos.AttachmentDto;
import at.schoolhub.chat.ChatDtos.ChatSummary;
import at.schoolhub.chat.ChatDtos.Contact;
import at.schoolhub.chat.ChatDtos.LastMessage;
import at.schoolhub.chat.ChatDtos.MessageDto;
import at.schoolhub.chat.ChatDtos.MessagePage;
import at.schoolhub.chat.ChatDtos.ReadState;
import at.schoolhub.chat.ChatDtos.SearchHit;
import at.schoolhub.chat.ChatDtos.UserRef;
import at.schoolhub.classroom.ClassRole;
import at.schoolhub.classroom.Classroom;
import at.schoolhub.classroom.ClassroomMember;
import at.schoolhub.common.ApiException;
import at.schoolhub.files.ContentTypes;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.core.Response;

import java.text.Collator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Chat-Logik. Wer darf mit wem schreiben?
 * <ul>
 *   <li>Gruppenchat: alle Mitglieder des Klassenraums.</li>
 *   <li>Einzelchat: Personen, die einen Klassenraum teilen. Lehrkräfte können zusätzlich allen
 *       Lehrkräften ihrer Schule schreiben.</li>
 *   <li>Admins nehmen nicht an Chats teil und können sie auch nicht lesen.</li>
 * </ul>
 * Methoden ohne eigenen Transaktionshinweis laufen in der Transaktion des Aufrufers.
 */
@ApplicationScoped
public class ChatService {

    static final int PAGE_SIZE = 40;
    static final int MAX_BODY = 4000;
    private static final Collator GERMAN = Collator.getInstance(Locale.GERMAN);

    @Inject
    EntityManager em;
    @Inject
    ChatHub hub;

    // ── Zugriff ───────────────────────────────────────────────

    /** Prüft, ob jemand den Chat sehen darf. 404, damit fremde Chats nicht erratbar sind. */
    public Chat require(Long chatId, AppUser me) {
        Chat c = Chat.findById(chatId);
        if (c == null || !canAccess(c, me.id)) throw ApiException.notFound("Diesen Chat gibt es nicht.");
        return c;
    }

    boolean canAccess(Chat c, Long userId) {
        return c.type == Chat.Type.GROUP
                ? ClassroomMember.of(c.classroomId, userId).isPresent()
                : ChatParticipant.findById(new ChatParticipant.Key(c.id, userId)) != null;
    }

    /** Alle, die Ereignisse dieses Chats bekommen. */
    public List<Long> recipients(Chat c) {
        if (c.type == Chat.Type.GROUP) {
            return em.createQuery("select m.id.userId from ClassroomMember m where m.id.classroomId = :c", Long.class)
                    .setParameter("c", c.classroomId).getResultList();
        }
        return em.createQuery("select p.id.userId from ChatParticipant p where p.id.chatId = :c", Long.class)
                .setParameter("c", c.id).getResultList();
    }

    /** Personen, denen ich direkt schreiben darf. */
    public List<Contact> contacts(AppUser me) {
        if (me.role == Role.ADMIN) return List.of();
        Map<Long, Contact> out = new LinkedHashMap<>();
        List<ClassroomMember> shared = em.createQuery("""
                        select m2 from ClassroomMember m1, ClassroomMember m2 join fetch m2.user
                        where m1.id.userId = :me and m2.id.classroomId = m1.id.classroomId and m2.id.userId <> :me
                        """, ClassroomMember.class)
                .setParameter("me", me.id).getResultList();
        Map<Long, String> classNames = Classroom.<Classroom>listAll().stream().collect(Collectors.toMap(c -> c.id, c -> c.name));
        for (ClassroomMember m : shared) {
            boolean teacher = m.role == ClassRole.TEACHER;
            String label = teacher ? (m.head ? "Klassenvorstand " + classNames.get(m.id.classroomId) : "Lehrkraft")
                    : (m.role == ClassRole.CLASS_REP ? "Klassensprecher:in " : "") + classNames.get(m.id.classroomId);
            out.merge(m.user.id, new Contact(m.user.id, m.user.displayName, label.strip(), teacher ? "TEACHER" : "STUDENT"),
                    (a, b) -> a.label().startsWith("Klassenvorstand") ? a : b);
        }
        if (me.role == Role.LEHRER) {
            List<AppUser> teachers = AppUser.list("role = ?1 and school = ?2 and id <> ?3", Role.LEHRER, me.school, me.id);
            teachers.forEach(t -> out.putIfAbsent(t.id, new Contact(t.id, t.displayName, "Lehrkraft", "TEACHER")));
        }
        return out.values().stream()
                .sorted(Comparator.comparing(Contact::group).reversed().thenComparing(Contact::name, GERMAN))
                .toList();
    }

    // ── Chats ─────────────────────────────────────────────────

    /** Legt fehlende Klassenchats an. Eigene Transaktion, damit parallele Aufrufe nicht kollidieren. */
    public void ensureGroupChats(Long userId) {
        QuarkusTransaction.requiringNew().run(() -> em.createNativeQuery("""
                        insert into chat (type, classroom_id)
                        select 'GROUP', m.classroom_id from classroom_member m where m.user_id = :u
                        on conflict (classroom_id) do nothing
                        """).setParameter("u", userId).executeUpdate());
    }

    public List<ChatSummary> list(AppUser me) {
        if (me.role == Role.ADMIN) return List.of();
        List<Chat> chats = em.createQuery("""
                        select c from Chat c where
                          (c.type = at.schoolhub.chat.Chat.Type.GROUP and c.classroomId in
                            (select m.id.classroomId from ClassroomMember m where m.id.userId = :me))
                          or (c.type = at.schoolhub.chat.Chat.Type.DIRECT and c.id in
                            (select p.id.chatId from ChatParticipant p where p.id.userId = :me))
                        """, Chat.class).setParameter("me", me.id).getResultList();
        return chats.stream().map(c -> summary(c, me))
                .sorted(Comparator.comparing((ChatSummary s) -> s.lastMessage() == null ? Instant.EPOCH : s.lastMessage().createdAt())
                        .reversed().thenComparing(ChatSummary::title, GERMAN))
                .toList();
    }

    public ChatSummary summary(Chat c, AppUser me) {
        ChatMessage last = ChatMessage.<ChatMessage>find("chatId = ?1 order by id desc", c.id).firstResult();
        long lastRead = ChatRead.lastRead(c.id, me.id);
        long unread = ChatMessage.count("chatId = ?1 and id > ?2 and sender.id <> ?3 and deletedAt is null", c.id, lastRead, me.id);
        LastMessage lm = last == null ? null : new LastMessage(last.id, last.sender.displayName,
                last.sender.id.equals(me.id), preview(last), last.createdAt);
        if (c.type == Chat.Type.GROUP) {
            Classroom room = Classroom.findById(c.classroomId);
            int members = (int) ClassroomMember.count("id.classroomId", c.classroomId);
            return new ChatSummary(c.id, "GROUP", room.name, "Klassenchat, " + members + " Mitglieder", room.id, null,
                    lm, unread, members, false);
        }
        AppUser other = otherOf(c, me.id);
        return new ChatSummary(c.id, "DIRECT", other.displayName, labelOf(other), null,
                new UserRef(other.id, other.displayName, labelOf(other)), lm, unread, 2, hub.isOnline(other.id));
    }

    /** Öffnet den Einzelchat mit jemandem (legt ihn bei Bedarf an). */
    public Chat openDirect(AppUser me, Long otherId) {
        if (otherId == null || otherId.equals(me.id)) throw ApiException.badRequest("USER", "Ungültige Person.");
        boolean allowed = contacts(me).stream().anyMatch(c -> c.id().equals(otherId));
        if (!allowed) {
            throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN",
                    "Du kannst nur Personen aus deinen Klassen schreiben.");
        }
        return Chat.direct(me.id, otherId).orElseGet(() -> {
            Chat c = new Chat();
            c.type = Chat.Type.DIRECT;
            c.directKey = Chat.directKey(me.id, otherId);
            c.persist();
            ChatParticipant.of(c.id, me.id).persist();
            ChatParticipant.of(c.id, otherId).persist();
            return c;
        });
    }

    // ── Nachrichten ───────────────────────────────────────────

    public MessagePage messages(Chat c, AppUser me, Long before) {
        List<ChatMessage> page = (before == null
                ? ChatMessage.find("chatId = ?1 order by id desc", c.id)
                : ChatMessage.find("chatId = ?1 and id < ?2 order by id desc", c.id, before))
                .page(0, PAGE_SIZE + 1).list();
        boolean more = page.size() > PAGE_SIZE;
        List<ChatMessage> slice = new ArrayList<>(more ? page.subList(0, PAGE_SIZE) : page);
        slice.sort(Comparator.comparing(m -> m.id));
        Map<Long, List<ChatAttachment>> files = attachments(slice.stream().map(m -> m.id).toList());
        Map<Long, String> labels = labels(c);

        List<Long> people = recipients(c);
        Map<Long, Long> reads = em.createQuery("select r from ChatRead r where r.id.chatId = :c", ChatRead.class)
                .setParameter("c", c.id).getResultList().stream()
                .collect(Collectors.toMap(r -> r.id.userId, r -> r.lastReadId));
        Map<Long, String> names = people.isEmpty() ? Map.of() : AppUser.<AppUser>list("id in ?1", people).stream()
                .collect(Collectors.toMap(u -> u.id, u -> u.displayName));
        List<ReadState> readStates = people.stream().filter(id -> reads.containsKey(id))
                .map(id -> new ReadState(id, names.get(id), reads.get(id))).toList();

        Map<Long, ChatDtos.PollDto> polls = polls(slice.stream().map(m -> m.id).toList(), me.id);
        return new MessagePage(slice.stream().map(m -> dto(m, files.getOrDefault(m.id, List.of()), labels, polls.get(m.id))).toList(),
                more, readStates, people.size());
    }

    public MessageDto toDto(ChatMessage m, List<ChatAttachment> files, Chat c) {
        return dto(m, files, labels(c), polls(List.of(m.id), null).get(m.id));
    }

    // ── Umfragen ──────────────────────────────────────────────

    /** Umfragen zu Nachrichten; {@code me} = für wen (eigene Stimmen), null bei Live-Ereignissen. */
    public Map<Long, ChatDtos.PollDto> polls(List<Long> messageIds, Long me) {
        if (messageIds.isEmpty()) return Map.of();
        List<ChatPoll> polls = ChatPoll.list("messageId in ?1", messageIds);
        if (polls.isEmpty()) return Map.of();
        List<Long> pollIds = polls.stream().map(p -> p.messageId).toList();
        List<ChatPollOption> options = ChatPollOption.list("messageId in ?1 order by position", pollIds);
        List<Long> optionIds = options.stream().map(o -> o.id).toList();
        List<ChatPollVote> votes = optionIds.isEmpty() ? List.of() : ChatPollVote.list("id.optionId in ?1", optionIds);
        java.util.Set<Long> voterIds = votes.stream().map(v -> v.id.userId).collect(Collectors.toSet());
        Map<Long, String> names = voterIds.isEmpty() ? Map.of() : AppUser.<AppUser>list("id in ?1", voterIds).stream()
                .collect(Collectors.toMap(u -> u.id, u -> u.displayName));
        Map<Long, Long> senders = ChatMessage.<ChatMessage>list("id in ?1", pollIds).stream()
                .collect(Collectors.toMap(m -> m.id, m -> m.sender.id));
        Map<Long, ChatDtos.PollDto> out = new java.util.HashMap<>();
        for (ChatPoll p : polls) {
            List<ChatPollOption> opts = options.stream().filter(o -> o.messageId.equals(p.messageId)).toList();
            java.util.Set<Long> pollVoters = new java.util.HashSet<>();
            List<Long> mine = new ArrayList<>();
            List<ChatDtos.PollOptionDto> dtos = new ArrayList<>();
            for (ChatPollOption o : opts) {
                List<ChatPollVote> v = votes.stream().filter(x -> x.id.optionId.equals(o.id)).toList();
                v.forEach(x -> pollVoters.add(x.id.userId));
                if (me != null && v.stream().anyMatch(x -> x.id.userId.equals(me))) mine.add(o.id);
                dtos.add(new ChatDtos.PollOptionDto(o.id, o.text, v.size(),
                        p.anonymous ? List.of() : v.stream().map(x -> names.getOrDefault(x.id.userId, "?")).sorted(GERMAN).toList()));
            }
            out.put(p.messageId, new ChatDtos.PollDto(p.question, p.multiple, p.anonymous, p.closed, dtos, pollVoters.size(),
                    me == null ? List.of() : mine, me != null && me.equals(senders.get(p.messageId)) && !p.closed));
        }
        return out;
    }

    /** Setzt den Lesestand (nur vorwärts) und informiert die anderen. */
    public long markRead(Chat c, AppUser me, Long lastReadId) {
        long max = em.createQuery("select coalesce(max(m.id), 0) from ChatMessage m where m.chatId = :c", Long.class)
                .setParameter("c", c.id).getSingleResult();
        long target = lastReadId == null ? max : Math.min(lastReadId, max);
        ChatRead r = ChatRead.findById(new ChatParticipant.Key(c.id, me.id));
        if (r == null) {
            r = new ChatRead();
            r.id = new ChatParticipant.Key(c.id, me.id);
        }
        if (target > r.lastReadId) {
            r.lastReadId = target;
            r.updatedAt = Instant.now();
            r.persist();
            hub.sendAfterCommit(recipients(c), new ChatDtos.ReadEvent(c.id, me.id, target));
        } else {
            r.persist();
        }
        return r.lastReadId;
    }

    /** "… schreibt": geht nur an die anderen, wird nicht gespeichert. */
    public void typing(Long userId, Long chatId) {
        QuarkusTransaction.requiringNew().run(() -> {
            Chat c = Chat.findById(chatId);
            AppUser u = AppUser.findById(userId);
            if (c == null || u == null || !canAccess(c, userId)) return;
            List<Long> others = recipients(c).stream().filter(id -> !id.equals(userId)).toList();
            hub.send(others, new ChatDtos.TypingEvent(chatId, userId, u.displayName));
        });
    }

    public List<SearchHit> search(AppUser me, String q) {
        if (q == null || q.strip().length() < 2 || me.role == Role.ADMIN) return List.of();
        List<ChatSummary> mine = list(me);
        if (mine.isEmpty()) return List.of();
        Map<Long, String> titles = mine.stream().collect(Collectors.toMap(ChatSummary::id, ChatSummary::title));
        String like = "%" + q.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        List<ChatMessage> hits = em.createQuery("""
                        select m from ChatMessage m join fetch m.sender
                        where m.chatId in :chats and m.deletedAt is null and lower(m.body) like :q escape '\\'
                        order by m.id desc
                        """, ChatMessage.class)
                .setParameter("chats", titles.keySet()).setParameter("q", like).setMaxResults(20).getResultList();
        return hits.stream().map(m -> new SearchHit(m.chatId, titles.get(m.chatId), m.id, m.sender.displayName,
                excerptAround(m.body, q.strip(), 120), m.createdAt)).toList();
    }

    // ── Hilfen ────────────────────────────────────────────────

    private MessageDto dto(ChatMessage m, List<ChatAttachment> files, Map<Long, String> labels, ChatDtos.PollDto poll) {
        boolean deleted = m.deletedAt != null;
        return new MessageDto(m.id, m.chatId, new UserRef(m.sender.id, m.sender.displayName, labels.get(m.sender.id)),
                deleted ? null : m.body, m.createdAt, deleted,
                deleted ? List.of() : files.stream().map(f -> new AttachmentDto(f.id, f.originalName, f.contentType,
                        f.sizeBytes, ContentTypes.inline(f.contentType))).toList(),
                deleted ? null : poll);
    }

    /** Rollenbezeichnung je Person in diesem Chat (für Gruppenchats). */
    private Map<Long, String> labels(Chat c) {
        if (c.type != Chat.Type.GROUP) return Map.of();
        return ClassroomMember.ofClassroom(c.classroomId).stream().collect(Collectors.toMap(m -> m.id.userId,
                m -> m.head ? "Klassenvorstand" : m.role == ClassRole.STUDENT ? "" : m.role.label()));
    }

    static Map<Long, List<ChatAttachment>> attachments(Collection<Long> messageIds) {
        if (messageIds.isEmpty()) return Map.of();
        List<ChatAttachment> list = ChatAttachment.list("messageId in ?1 order by id", messageIds);
        return list.stream().collect(Collectors.groupingBy(a -> a.messageId));
    }

    private AppUser otherOf(Chat c, Long me) {
        Long otherId = em.createQuery("select p.id.userId from ChatParticipant p where p.id.chatId = :c and p.id.userId <> :me", Long.class)
                .setParameter("c", c.id).setParameter("me", me).getResultStream().findFirst().orElse(me);
        return AppUser.findById(otherId);
    }

    static String labelOf(AppUser u) {
        if (u.role == Role.LEHRER) return "Lehrkraft";
        if (u.role == Role.ADMIN) return "Administrator";
        return u.klasse != null ? "Schüler:in, " + u.klasse : "Schüler:in";
    }

    static String preview(ChatMessage m) {
        if (m.deletedAt != null) return "Nachricht gelöscht";
        if (ChatPoll.findById(m.id) != null) return "Umfrage: " + (m.body == null ? "" : m.body);
        String body = m.body == null ? "" : m.body.replaceAll("\\s+", " ").strip();
        if (body.isEmpty()) {
            long n = ChatAttachment.count("messageId", m.id);
            return n == 1 ? "Datei gesendet" : n + " Dateien gesendet";
        }
        return body.length() > 90 ? body.substring(0, 90) + " …" : body;
    }

    static String excerptAround(String body, String q, int max) {
        String flat = body.replaceAll("\\s+", " ");
        int i = flat.toLowerCase(Locale.ROOT).indexOf(q.toLowerCase(Locale.ROOT));
        if (flat.length() <= max || i < 0) return flat.length() <= max ? flat : flat.substring(0, max) + " …";
        int start = Math.max(0, i - max / 3);
        int end = Math.min(flat.length(), start + max);
        return (start > 0 ? "… " : "") + flat.substring(start, end) + (end < flat.length() ? " …" : "");
    }
}
