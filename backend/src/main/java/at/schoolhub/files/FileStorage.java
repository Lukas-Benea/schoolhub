package at.schoolhub.files;

import at.schoolhub.common.AppConfig;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * Legt Dateien unter einem zufälligen Schlüssel auf der Platte ab. Der Originalname steht nur in der
 * Datenbank – so kann ein Dateiname nie einen Pfad außerhalb des Speicherordners erzeugen.
 */
@ApplicationScoped
public class FileStorage implements BlobStore {

    private static final Logger LOG = Logger.getLogger(FileStorage.class);

    @Inject
    AppConfig config;

    private Path root;

    void onStart(@Observes StartupEvent e) {
        root();
    }

    public Path root() {
        if (root == null) {
            root = Path.of(config.files().dir()).toAbsolutePath().normalize();
            try {
                Files.createDirectories(root);
            } catch (IOException ex) {
                throw new UncheckedIOException("Speicherordner nicht anlegbar: " + root, ex);
            }
            LOG.infof("Dateien werden gespeichert in %s", root);
        }
        return root;
    }

    public long maxBytes() {
        return config.files().maxMb() * 1024L * 1024L;
    }

    /** Verschiebt eine hochgeladene Temp-Datei in den Speicher. */
    public String store(Path source) {
        String key = UUID.randomUUID().toString();
        try {
            Files.move(source, path(key), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                Files.copy(source, path(key), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
        return key;
    }

    public String store(byte[] content) {
        String key = UUID.randomUUID().toString();
        try {
            Files.write(path(key), content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return key;
    }

    public Path path(String key) {
        if (!key.matches("^[0-9a-f-]{36}$")) {
            throw new IllegalArgumentException("Ungültiger Speicherschlüssel");
        }
        return root().resolve(key);
    }

    public void delete(String key) {
        try {
            Files.deleteIfExists(path(key));
        } catch (IOException e) {
            LOG.warnf("Datei %s konnte nicht gelöscht werden: %s", key, e.getMessage());
        }
    }
}
