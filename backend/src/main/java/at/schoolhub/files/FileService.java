package at.schoolhub.files;

import at.schoolhub.common.ApiException;
import at.schoolhub.user.AppUser;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import org.jboss.resteasy.reactive.multipart.FileUpload;

/**
 * Speichert und löscht Dateien so, dass Platte und Datenbank zusammenpassen:
 * Neue Dateien werden wieder entfernt, wenn die Transaktion scheitert; gelöschte Dateien
 * verschwinden erst nach erfolgreichem Commit von der Platte.
 */
@ApplicationScoped
public class FileService {

    @Inject
    FileStorage storage;
    @Inject
    TransactionSynchronizationRegistry tx;

    public void checkSize(FileUpload upload) {
        if (upload.size() > storage.maxBytes()) {
            throw new ApiException(jakarta.ws.rs.core.Response.Status.REQUEST_ENTITY_TOO_LARGE, "TOO_LARGE",
                    "„" + ContentTypes.cleanName(upload.fileName()) + "“ ist größer als "
                            + storage.maxBytes() / 1024 / 1024 + " MB.");
        }
    }

    /** Eine gespeicherte Upload-Datei, bevor sie einem Datensatz zugeordnet wird. */
    public record Stored(String name, String contentType, long size, String key) {
    }

    /**
     * Legt eine hochgeladene Datei im Speicher ab. Muss in einer Transaktion laufen: scheitert sie,
     * wird die Datei wieder entfernt.
     */
    public Stored store(FileUpload upload) {
        checkSize(upload);
        long size = upload.size(); // vor dem Verschieben lesen – danach gibt es die Temp-Datei nicht mehr
        String name = ContentTypes.cleanName(upload.fileName());
        String key = storage.store(upload.uploadedFile());
        afterCompletion(committed -> {
            if (!committed) storage.delete(key);
        });
        return new Stored(name, ContentTypes.forName(name), size, key);
    }

    /** Entfernt eine Datei von der Platte, sobald die Transaktion erfolgreich war. */
    public void deleteAfterCommit(String key) {
        afterCompletion(committed -> {
            if (committed) storage.delete(key);
        });
    }

    /** Muss in einer Transaktion laufen. */
    public StoredFile save(Long classroomId, Long folderId, Long announcementId, AppUser uploader, FileUpload upload) {
        Stored stored = store(upload);
        String name = stored.name();
        long size = stored.size();
        String key = stored.key();

        StoredFile f = new StoredFile();
        f.classroomId = classroomId;
        f.folderId = folderId;
        f.announcementId = announcementId;
        f.uploader = uploader;
        f.originalName = name;
        f.contentType = stored.contentType();
        f.sizeBytes = size;
        f.storageKey = key;
        f.persist();
        return f;
    }

    /** Muss in einer Transaktion laufen. */
    public void delete(StoredFile f) {
        String key = f.storageKey;
        f.delete();
        deleteAfterCommit(key);
    }

    /** Führt Code nach Ende der laufenden Transaktion aus ({@code true} = erfolgreich). */
    public void afterCompletion(java.util.function.Consumer<Boolean> action) {
        tx.registerInterposedSynchronization(new Synchronization() {
            @Override
            public void beforeCompletion() {
            }

            @Override
            public void afterCompletion(int status) {
                action.accept(status == Status.STATUS_COMMITTED);
            }
        });
    }
}
