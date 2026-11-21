package at.schoolhub.chat;

import at.schoolhub.chat.ChatDtos.ChatSummary;
import at.schoolhub.chat.ChatDtos.Contact;
import at.schoolhub.chat.ChatDtos.DirectRequest;
import at.schoolhub.chat.ChatDtos.MessageDto;
import at.schoolhub.chat.ChatDtos.MessagePage;
import at.schoolhub.chat.ChatDtos.ReadRequest;
import at.schoolhub.chat.ChatDtos.SearchHit;
import at.schoolhub.common.ApiException;
import at.schoolhub.files.ContentTypes;
import at.schoolhub.files.FileService;
import at.schoolhub.files.FileStorage;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.CurrentUser;
import at.schoolhub.user.Role;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Path("/api")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class ChatResource {

    static final int MAX_ATTACHMENTS = 5;

    @Inject
    ChatService chats;
    @Inject
    ChatHub hub;
    @Inject
    WsTickets tickets;
    @Inject
    FileService files;
    @Inject
    FileStorage storage;
    @Inject
    CurrentUser currentUser;
    @Inject
    ChatPush chatPush;

    /** Einmal-Ticket für den WebSocket (30 s gültig). */
    @POST
    @Path("/chats/ws-ticket")
    public Map<String, String> ticket() {
        return Map.of("ticket", tickets.issue(currentUser.id()));
    }

    @GET
    @Path("/chats")
    @Transactional
    public List<ChatSummary> list() {
        AppUser me = currentUser.get();
        if (me.role != Role.ADMIN) chats.ensureGroupChats(me.id);
        return chats.list(me);
    }

    @GET
    @Path("/chats/contacts")
    @Transactional
    public List<Contact> contacts() {
        return chats.contacts(currentUser.get());
    }

    @GET
    @Path("/chats/search")
    @Transactional
    public List<SearchHit> search(@QueryParam("q") String q) {
        return chats.search(currentUser.get(), q);
    }

    /** Einzelchat mit einer Person öffnen (oder anlegen). */
    @POST
    @Path("/chats/direct")
    @Transactional
    public ChatSummary direct(DirectRequest req) {
        AppUser me = currentUser.get();
        Chat c = chats.openDirect(me, req == null ? null : req.userId());
        return chats.summary(c, me);
    }

    @GET
    @Path("/chats/{id}")
    @Transactional
    public ChatSummary get(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        return chats.summary(chats.require(id, me), me);
    }

    @GET
    @Path("/chats/{id}/messages")
    @Transactional
    public MessagePage messages(@PathParam("id") Long id, @QueryParam("before") Long before) {
        AppUser me = currentUser.get();
        return chats.messages(chats.require(id, me), me, before);
    }

    @POST
    @Path("/chats/{id}/messages")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Transactional
    public Response send(@PathParam("id") Long id, @RestForm String body, @RestForm("files") List<FileUpload> uploads) {
        AppUser me = currentUser.get();
        Chat c = chats.require(id, me);
        String text = body == null ? "" : body.strip();
        List<FileUpload> attached = uploads == null ? List.of() : uploads;
        if (text.isEmpty() && attached.isEmpty()) throw ApiException.badRequest("BODY", "Die Nachricht ist leer.");
        if (text.length() > ChatService.MAX_BODY) throw ApiException.badRequest("BODY", "Höchstens " + ChatService.MAX_BODY + " Zeichen.");
        if (attached.size() > MAX_ATTACHMENTS) throw ApiException.badRequest("FILES", "Höchstens " + MAX_ATTACHMENTS + " Dateien pro Nachricht.");
        attached.forEach(files::checkSize);

        ChatMessage m = new ChatMessage();
        m.chatId = c.id;
        m.sender = me;
        m.body = text.isEmpty() ? null : text;
        m.persist();
        List<ChatAttachment> saved = new ArrayList<>();
        for (FileUpload u : attached) {
            FileService.Stored s = files.store(u);
            ChatAttachment a = new ChatAttachment();
            a.messageId = m.id;
            a.chatId = c.id;
            a.originalName = s.name();
            a.contentType = s.contentType();
            a.sizeBytes = s.size();
            a.storageKey = s.key();
            a.persist();
            saved.add(a);
        }
        c.lastMessageAt = m.createdAt;
        chats.markRead(c, me, m.id); // eigene Nachricht gilt als gelesen

        MessageDto dto = chats.toDto(m, saved, c);
        List<Long> recipients = chats.recipients(c);
        hub.sendAfterCommit(recipients, new ChatDtos.MessageEvent(dto));
        chatPush.afterCommit(c, me, dto, recipients);
        return Response.status(Response.Status.CREATED).entity(dto).build();
    }

    /** Eigene Nachricht löschen. Sie bleibt als „gelöscht“ im Verlauf, Text und Dateien verschwinden. */
    @DELETE
    @Path("/chat-messages/{id}")
    @Transactional
    public Response delete(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        ChatMessage m = ChatMessage.findById(id);
        if (m == null) throw ApiException.notFound("Nachricht nicht gefunden.");
        Chat c = chats.require(m.chatId, me);
        if (!m.sender.id.equals(me.id)) {
            throw new ApiException(Response.Status.FORBIDDEN, "FORBIDDEN", "Du kannst nur eigene Nachrichten löschen.");
        }
        if (m.deletedAt == null) {
            m.deletedAt = Instant.now();
            m.body = null;
            List<ChatAttachment> attached = ChatAttachment.list("messageId", m.id);
            for (ChatAttachment a : attached) {
                files.deleteAfterCommit(a.storageKey);
                a.delete();
            }
            hub.sendAfterCommit(chats.recipients(c), new ChatDtos.DeletedEvent(c.id, m.id));
        }
        return Response.noContent().build();
    }

    @POST
    @Path("/chats/{id}/read")
    @Transactional
    public Map<String, Long> read(@PathParam("id") Long id, ReadRequest req) {
        AppUser me = currentUser.get();
        Chat c = chats.require(id, me);
        return Map.of("lastReadId", chats.markRead(c, me, req == null ? null : req.lastReadId()));
    }

    @GET
    @Path("/chat-files/{id}/content")
    @Transactional
    public Response file(@PathParam("id") Long id, @QueryParam("download") boolean download) {
        ChatAttachment a = ChatAttachment.findById(id);
        if (a == null) throw ApiException.notFound("Datei nicht gefunden.");
        chats.require(a.chatId, currentUser.get());
        java.nio.file.Path path = storage.path(a.storageKey);
        if (!Files.exists(path)) throw ApiException.notFound("Die Datei fehlt im Speicher.");
        boolean inline = !download && ContentTypes.inline(a.contentType);
        String type = a.contentType.startsWith("text/") ? a.contentType + "; charset=utf-8" : a.contentType;
        String ascii = a.originalName.replaceAll("[^\\x20-\\x7E]", "_").replace("\"", "");
        Response.ResponseBuilder r = Response.ok(path.toFile(), type)
                .header("Content-Disposition", (inline ? "inline" : "attachment") + "; filename=\"" + ascii
                        + "\"; filename*=UTF-8''" + URLEncoder.encode(a.originalName, StandardCharsets.UTF_8).replace("+", "%20"))
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "private, max-age=300");
        if (inline) r.header("Content-Security-Policy", "sandbox; default-src 'none'; img-src 'self'; media-src 'self'; style-src 'unsafe-inline'");
        return r.build();
    }
}
