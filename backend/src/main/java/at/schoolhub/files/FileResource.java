package at.schoolhub.files;

import at.schoolhub.classroom.ClassroomAccess;
import at.schoolhub.common.ApiException;
import at.schoolhub.files.FileDtos.Crumb;
import at.schoolhub.files.FileDtos.FileDto;
import at.schoolhub.files.FileDtos.FolderDto;
import at.schoolhub.files.FileDtos.Listing;
import at.schoolhub.files.FileDtos.NewFolder;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.CurrentUser;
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
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Dateiablage eines Klassenraums: Ordner, Upload, Vorschau/Download. */
@Path("/api")
@RolesAllowed({"SCHUELER", "LEHRER", "ADMIN"})
public class FileResource {

    private static final Collator GERMAN = Collator.getInstance(Locale.GERMAN);
    public static final String ATTACHMENTS_VIEW = "attachments";

    @Inject
    ClassroomAccess access;
    @Inject
    FileService files;
    @Inject
    FileStorage storage;
    @Inject
    CurrentUser currentUser;

    /** {@code folder} leer = oberste Ebene, {@code folder=attachments} = alle Anhänge aus Ankündigungen. */
    @GET
    @Path("/classrooms/{id}/files")
    @Transactional
    public Listing list(@PathParam("id") Long classroomId, @QueryParam("folder") String folder) {
        AppUser me = currentUser.get();
        ClassroomAccess.Perms p = access.require(classroomId, me);

        if (ATTACHMENTS_VIEW.equals(folder)) {
            List<StoredFile> list = StoredFile.list("classroomId = ?1 and announcementId is not null order by createdAt desc", classroomId);
            return new Listing(null, ATTACHMENTS_VIEW, List.of(new Crumb(null, "Anhänge aus Ankündigungen")), List.of(),
                    list.stream().map(f -> dto(f, p, me)).toList(), list.size(), false, false, storage.maxBytes());
        }

        Long folderId = parseFolder(folder);
        FileFolder current = folderId == null ? null : folder(folderId, classroomId);
        List<FileFolder> sub = folderId == null
                ? FileFolder.list("classroomId = ?1 and parentId is null", classroomId)
                : FileFolder.list("classroomId = ?1 and parentId = ?2", classroomId, folderId);
        List<StoredFile> list = folderId == null
                ? StoredFile.list("classroomId = ?1 and folderId is null and announcementId is null order by createdAt desc", classroomId)
                : StoredFile.list("folderId = ?1 order by createdAt desc", folderId);

        List<FolderDto> folders = sub.stream()
                .sorted(Comparator.comparing(f -> f.name, GERMAN))
                .map(f -> new FolderDto(f.id, f.name,
                        StoredFile.count("folderId", f.id) + FileFolder.count("parentId", f.id),
                        p.canModerate() || (p.canManageFolders() && f.createdBy.equals(me.id))))
                .toList();
        long attachments = folderId == null
                ? StoredFile.count("classroomId = ?1 and announcementId is not null", classroomId) : 0;
        return new Listing(folderId, "folder", path(current), folders, list.stream().map(f -> dto(f, p, me)).toList(),
                attachments, true, p.canManageFolders(), storage.maxBytes());
    }

    @POST
    @Path("/classrooms/{id}/folders")
    @Transactional
    public Response createFolder(@PathParam("id") Long classroomId, NewFolder dto) {
        AppUser me = currentUser.get();
        ClassroomAccess.Perms p = access.require(classroomId, me);
        if (!p.canManageFolders()) throw ClassroomAccess.forbidden("Ordner legen Lehrkräfte und Klassensprecher:innen an.");
        String raw = dto == null || dto.name() == null ? "" : dto.name().strip();
        if (raw.isEmpty()) throw ApiException.badRequest("NAME", "Bitte einen Ordnernamen eingeben.");
        String name = ContentTypes.cleanName(raw);
        if (name.length() > 80) throw ApiException.badRequest("NAME", "Der Name ist zu lang (max. 80 Zeichen).");
        Long parent = dto.parentId();
        if (parent != null) {
            FileFolder pf = folder(parent, classroomId);
            if (depth(pf) >= 3) throw ApiException.badRequest("DEPTH", "Höchstens drei Ordner-Ebenen.");
        }
        boolean exists = parent == null
                ? FileFolder.count("classroomId = ?1 and parentId is null and lower(name) = lower(?2)", classroomId, name) > 0
                : FileFolder.count("parentId = ?1 and lower(name) = lower(?2)", parent, name) > 0;
        if (exists) throw new ApiException(Response.Status.CONFLICT, "EXISTS", "Einen Ordner „" + name + "“ gibt es hier schon.");
        FileFolder f = new FileFolder();
        f.classroomId = classroomId;
        f.parentId = parent;
        f.name = name;
        f.createdBy = me.id;
        f.persist();
        return Response.status(Response.Status.CREATED).entity(new FolderDto(f.id, f.name, 0, true)).build();
    }

    @DELETE
    @Path("/folders/{id}")
    @Transactional
    public Response deleteFolder(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        FileFolder f = FileFolder.findById(id);
        if (f == null) throw ApiException.notFound("Ordner nicht gefunden.");
        ClassroomAccess.Perms p = access.require(f.classroomId, me);
        if (!(p.canModerate() || (p.canManageFolders() && f.createdBy.equals(me.id)))) {
            throw ClassroomAccess.forbidden("Du kannst diesen Ordner nicht löschen.");
        }
        if (StoredFile.count("folderId", id) > 0 || FileFolder.count("parentId", id) > 0) {
            throw new ApiException(Response.Status.CONFLICT, "NOT_EMPTY", "Der Ordner ist nicht leer. Lösche zuerst die Dateien darin.");
        }
        f.delete();
        return Response.noContent().build();
    }

    @POST
    @Path("/classrooms/{id}/files")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Transactional
    public Response upload(@PathParam("id") Long classroomId, @RestForm("folderId") Long folderId,
                           @RestForm("file") FileUpload upload) {
        AppUser me = currentUser.get();
        ClassroomAccess.Perms p = access.require(classroomId, me);
        if (upload == null) throw ApiException.badRequest("FILE", "Keine Datei ausgewählt.");
        if (folderId != null) folder(folderId, classroomId);
        StoredFile f = files.save(classroomId, folderId, null, me, upload);
        return Response.status(Response.Status.CREATED).entity(dto(f, p, me)).build();
    }

    /** Liefert den Inhalt. Nur sichere Typen (PDF, Bilder, Text) werden im Browser angezeigt, alles andere heruntergeladen. */
    @GET
    @Path("/files/{id}/content")
    @Transactional
    public Response content(@PathParam("id") Long id, @QueryParam("download") boolean download) {
        StoredFile f = load(id);
        java.nio.file.Path path = storage.path(f.storageKey);
        if (!Files.exists(path)) throw ApiException.notFound("Die Datei fehlt im Speicher.");
        boolean inline = !download && ContentTypes.inline(f.contentType);
        String type = f.contentType.startsWith("text/") ? f.contentType + "; charset=utf-8" : f.contentType;
        String ascii = f.originalName.replaceAll("[^\\x20-\\x7E]", "_").replace("\"", "");
        String disposition = (inline ? "inline" : "attachment") + "; filename=\"" + ascii + "\"; filename*=UTF-8''"
                + URLEncoder.encode(f.originalName, StandardCharsets.UTF_8).replace("+", "%20");
        Response.ResponseBuilder r = Response.ok(path.toFile(), type)
                .header("Content-Disposition", disposition)
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "private, max-age=300");
        if (inline) r.header("Content-Security-Policy", "sandbox; default-src 'none'; img-src 'self'; media-src 'self'; style-src 'unsafe-inline'");
        return r.build();
    }

    @DELETE
    @Path("/files/{id}")
    @Transactional
    public Response delete(@PathParam("id") Long id) {
        AppUser me = currentUser.get();
        StoredFile f = load(id);
        ClassroomAccess.Perms p = access.require(f.classroomId, me);
        if (!p.isAuthorOrModerator(f.uploader.id, me.id)) throw ClassroomAccess.forbidden("Du kannst nur eigene Dateien löschen.");
        files.delete(f);
        return Response.noContent().build();
    }

    // ── Hilfen ────────────────────────────────────────────────

    private StoredFile load(Long id) {
        StoredFile f = StoredFile.findById(id);
        if (f == null) throw ApiException.notFound("Datei nicht gefunden.");
        access.require(f.classroomId, currentUser.get());
        return f;
    }

    private static FileFolder folder(Long id, Long classroomId) {
        FileFolder f = FileFolder.findById(id);
        if (f == null || !f.classroomId.equals(classroomId)) throw ApiException.notFound("Ordner nicht gefunden.");
        return f;
    }

    private static Long parseFolder(String folder) {
        if (folder == null || folder.isBlank()) return null;
        try {
            return Long.valueOf(folder);
        } catch (NumberFormatException e) {
            throw ApiException.badRequest("FOLDER", "Ungültiger Ordner.");
        }
    }

    private static List<Crumb> path(FileFolder current) {
        List<Crumb> crumbs = new ArrayList<>();
        for (FileFolder f = current; f != null; f = f.parentId == null ? null : FileFolder.findById(f.parentId)) {
            crumbs.addFirst(new Crumb(f.id, f.name));
        }
        return crumbs;
    }

    private static int depth(FileFolder f) {
        int d = 1;
        while (f.parentId != null) {
            f = FileFolder.findById(f.parentId);
            d++;
        }
        return d;
    }

    private static FileDto dto(StoredFile f, ClassroomAccess.Perms p, AppUser me) {
        return new FileDto(f.id, f.originalName, f.contentType, f.sizeBytes, f.uploader.displayName, f.createdAt,
                ContentTypes.inline(f.contentType), p.isAuthorOrModerator(f.uploader.id, me.id), f.announcementId);
    }
}
