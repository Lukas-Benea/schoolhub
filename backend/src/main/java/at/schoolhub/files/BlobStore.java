package at.schoolhub.files;

import java.nio.file.Path;

/**
 * Ablage für Dateiinhalte unter einem zufälligen Schlüssel. Heute auf der Platte ({@link FileStorage}),
 * später austauschbar (z. B. S3), ohne dass Klassenräume, Chats oder Kurse etwas davon merken.
 */
public interface BlobStore {

    /** Übernimmt eine Datei (wird verschoben, falls möglich) und liefert den Schlüssel. */
    String store(Path source);

    String store(byte[] content);

    /** Lokaler Pfad zum Ausliefern. */
    Path path(String key);

    void delete(String key);

    long maxBytes();
}
