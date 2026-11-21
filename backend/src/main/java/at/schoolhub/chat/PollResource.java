package at.schoolhub.chat;

import at.schoolhub.chat.ChatDtos.MessageDto;
import at.schoolhub.chat.ChatDtos.PollRequest;
import at.schoolhub.chat.ChatDtos.VoteRequest;
import at.schoolhub.common.ApiException;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.CurrentUser;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

import java.util.LinkedHashSet;
import java.util.List;

/** Umfragen im Chat: anlegen, abstimmen (Stimme ändern jederzeit), schließen. Ergebnisse kommen live. */
@Path("/api")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class PollResource {

    @Inject
    ChatService chats;
    @Inject
    ChatHub hub;
    @Inject
    CurrentUser currentUser;

    @POST
    @Path("/chats/{id}/polls")
    @Transactional
    public Response create(@PathParam("id") Long chatId, PollRequest req) {
        AppUser me = currentUser.get();
        Chat c = chats.require(chatId, me);
        String q = req == null || req.question() == null ? "" : req.question().strip();
        if (q.isEmpty() || q.length() > 300) throw ApiException.badRequest("QUESTION", "Bitte eine Frage (bis 300 Zeichen) eingeben.");
        List<String> options = req.options() == null ? List.of() : req.options().stream()
                .map(o -> o == null ? "" : o.strip()).filter(o -> !o.isEmpty()).distinct().toList();
        if (options.size() < 2 || options.size() > 8) throw ApiException.badRequest("OPTIONS", "Eine Umfrage braucht 2 bis 8 Antworten.");
        if (options.stream().anyMatch(o -> o.length() > 120)) throw ApiException.badRequest("OPTIONS", "Antworten höchstens 120 Zeichen.");

        ChatMessage m = new ChatMessage();
        m.chatId = c.id;
        m.sender = me;
        m.body = q;
        m.persist();
        ChatPoll p = new ChatPoll();
        p.messageId = m.id;
        p.question = q;
        p.multiple = req.multiple();
        p.anonymous = req.anonymous();
        p.persist();
        int pos = 0;
        for (String o : options) {
            ChatPollOption opt = new ChatPollOption();
            opt.messageId = m.id;
            opt.text = o;
            opt.position = pos++;
            opt.persist();
        }
        c.lastMessageAt = m.createdAt;
        chats.markRead(c, me, m.id);
        MessageDto dto = chats.toDto(m, List.of(), c);
        hub.sendAfterCommit(chats.recipients(c), new ChatDtos.MessageEvent(dto));
        return Response.status(Response.Status.CREATED).entity(personal(m.id, me, dto)).build();
    }

    /** Eigene Stimme setzen (ersetzt die bisherige). Leere Liste = Stimme zurückziehen. */
    @POST
    @Path("/polls/{messageId}/vote")
    @Transactional
    public ChatDtos.PollDto vote(@PathParam("messageId") Long messageId, VoteRequest req) {
        AppUser me = currentUser.get();
        ChatPoll p = poll(messageId, me);
        if (p.closed) throw new ApiException(Response.Status.CONFLICT, "CLOSED", "Die Umfrage ist beendet.");
        List<Long> valid = ChatPollOption.<ChatPollOption>list("messageId", messageId).stream().map(o -> o.id).toList();
        List<Long> chosen = req == null || req.optionIds() == null ? List.of() : List.copyOf(new LinkedHashSet<>(req.optionIds()));
        if (!valid.containsAll(chosen)) throw ApiException.badRequest("OPTION", "Unbekannte Antwort.");
        if (!p.multiple && chosen.size() > 1) throw ApiException.badRequest("SINGLE", "Hier ist nur eine Antwort möglich.");
        ChatPollVote.delete("id.userId = ?1 and id.optionId in ?2", me.id, valid);
        for (Long o : chosen) {
            ChatPollVote v = new ChatPollVote();
            v.id = new ChatPollVote.Key(o, me.id);
            v.persist();
        }
        return broadcast(p, me);
    }

    @POST
    @Path("/polls/{messageId}/close")
    @Transactional
    public ChatDtos.PollDto close(@PathParam("messageId") Long messageId) {
        AppUser me = currentUser.get();
        ChatPoll p = poll(messageId, me);
        ChatMessage m = ChatMessage.findById(messageId);
        if (!m.sender.id.equals(me.id)) throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", "Nur wer die Umfrage gestartet hat, kann sie beenden.");
        p.closed = true;
        return broadcast(p, me);
    }

    private ChatPoll poll(Long messageId, AppUser me) {
        ChatPoll p = ChatPoll.findById(messageId);
        ChatMessage m = p == null ? null : ChatMessage.findById(messageId);
        if (p == null || m == null || m.deletedAt != null) throw ApiException.notFound("Umfrage nicht gefunden.");
        chats.require(m.chatId, me);
        return p;
    }

    private ChatDtos.PollDto broadcast(ChatPoll p, AppUser me) {
        ChatMessage m = ChatMessage.findById(p.messageId);
        Chat c = Chat.findById(m.chatId);
        ChatDtos.PollDto shared = chats.polls(List.of(p.messageId), null).get(p.messageId);
        hub.sendAfterCommit(chats.recipients(c), new ChatDtos.PollEvent(c.id, p.messageId, shared));
        return chats.polls(List.of(p.messageId), me.id).get(p.messageId);
    }

    private MessageDto personal(Long messageId, AppUser me, MessageDto dto) {
        ChatDtos.PollDto poll = chats.polls(List.of(messageId), me.id).get(messageId);
        return new MessageDto(dto.id(), dto.chatId(), dto.sender(), dto.body(), dto.createdAt(), dto.deleted(), dto.attachments(), poll);
    }
}
