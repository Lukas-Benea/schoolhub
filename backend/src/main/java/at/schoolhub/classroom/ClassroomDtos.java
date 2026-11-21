package at.schoolhub.classroom;

import java.time.Instant;
import java.util.List;

public final class ClassroomDtos {

    private ClassroomDtos() {
    }

    public record Perms(boolean canPost, boolean canModerate, boolean canManageFolders) {
        static Perms of(ClassroomAccess.Perms p) {
            return new Perms(p.canPost(), p.canModerate(), p.canManageFolders());
        }
    }

    public record AnnouncementPreview(Long id, String authorName, String excerpt, Instant createdAt) {
    }

    public record ClassroomSummary(Long id, String name, String longName, String myRole, int memberCount,
                                   int teacherCount, String headTeacher, long unreadCount,
                                   AnnouncementPreview latest) {
    }

    public record ClassroomDetail(Long id, String name, String longName, String school, String myRole,
                                  String myRoleLabel, Perms perms, int studentCount, int teacherCount,
                                  long fileCount, String headTeacher) {
    }

    public record MemberDto(Long userId, String displayName, String role, String roleLabel, boolean head,
                            boolean registered, boolean me) {
    }

    public record Person(Long id, String name, String role) {
    }

    public record CommentDto(Long id, Person author, String body, Instant createdAt, boolean canDelete) {
    }

    public record AttachmentDto(Long id, String name, String contentType, long size, boolean previewable) {
    }

    public record AnnouncementDto(Long id, Person author, String body, boolean pinned, Instant createdAt,
                                  Instant editedAt, boolean unread, List<AttachmentDto> attachments,
                                  List<CommentDto> comments, boolean canEdit, boolean canDelete, boolean canPin) {
    }

    public record AnnouncementPage(List<AnnouncementDto> pinned, List<AnnouncementDto> items, Long nextBefore) {
    }

    public record FeedItem(Long id, Long classroomId, String classroomName, Person author, String excerpt,
                           Instant createdAt, boolean unread, int attachmentCount, int commentCount) {
    }

    public record RoleChange(String role) {
    }

    public record BodyDto(String body) {
    }

    public record PinDto(boolean pinned) {
    }
}
