package at.schoolhub.files;

import java.time.Instant;
import java.util.List;

public final class FileDtos {

    private FileDtos() {
    }

    public record Crumb(Long id, String name) {
    }

    public record FolderDto(Long id, String name, long fileCount, boolean canDelete) {
    }

    public record FileDto(Long id, String name, String contentType, long size, String uploaderName,
                          Instant createdAt, boolean previewable, boolean canDelete, Long announcementId) {
    }

    public record Listing(Long folderId, String view, List<Crumb> path, List<FolderDto> folders, List<FileDto> files,
                          long attachmentCount, boolean canUpload, boolean canManageFolders, long maxBytes) {
    }

    public record NewFolder(String name, Long parentId) {
    }
}
