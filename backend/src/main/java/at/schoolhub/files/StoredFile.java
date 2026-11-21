package at.schoolhub.files;

import at.schoolhub.user.AppUser;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "stored_file")
public class StoredFile extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "classroom_id", nullable = false)
    public Long classroomId;

    @Column(name = "folder_id")
    public Long folderId;

    /** Gesetzt, wenn die Datei an einer Ankündigung hängt. */
    @Column(name = "announcement_id")
    public Long announcementId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploader_id")
    public AppUser uploader;

    @Column(name = "original_name", nullable = false)
    public String originalName;

    @Column(name = "content_type", nullable = false)
    public String contentType;

    @Column(name = "size_bytes", nullable = false)
    public long sizeBytes;

    @Column(name = "storage_key", nullable = false, unique = true)
    public String storageKey;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt = Instant.now();
}
