package at.schoolhub.classroom;

import at.schoolhub.classroom.ClassroomDtos.AnnouncementDto;
import at.schoolhub.classroom.ClassroomDtos.AnnouncementPage;
import at.schoolhub.classroom.ClassroomDtos.AnnouncementPreview;
import at.schoolhub.classroom.ClassroomDtos.AttachmentDto;
import at.schoolhub.classroom.ClassroomDtos.ClassroomDetail;
import at.schoolhub.classroom.ClassroomDtos.ClassroomSummary;
import at.schoolhub.classroom.ClassroomDtos.CommentDto;
import at.schoolhub.classroom.ClassroomDtos.FeedItem;
import at.schoolhub.classroom.ClassroomDtos.MemberDto;
import at.schoolhub.classroom.ClassroomDtos.Person;
import at.schoolhub.files.ContentTypes;
import at.schoolhub.files.StoredFile;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.text.Collator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Lese-Logik für Klassenräume. Alle Methoden laufen in der Transaktion des Aufrufers. */
@ApplicationScoped
public class ClassroomService {

    static final int PAGE_SIZE = 15;
    private static final Collator GERMAN = Collator.getInstance(Locale.GERMAN);

    @Inject
    ClassroomAccess access;

    public List<ClassroomSummary> list(AppUser me) {
        List<Classroom> rooms;
        Map<Long, ClassroomMember> mine;
        if (me.role == Role.ADMIN) {
            rooms = Classroom.listAll();
            mine = Map.of();
        } else {
            mine = ClassroomMember.ofUser(me.id).stream().collect(Collectors.toMap(m -> m.id.classroomId, Function.identity()));
            rooms = mine.isEmpty() ? List.of() : Classroom.list("id in ?1", mine.keySet());
        }
        List<ClassroomSummary> out = new ArrayList<>();
        for (Classroom c : rooms) {
            List<ClassroomMember> members = ClassroomMember.ofClassroom(c.id);
            ClassroomMember my = mine.get(c.id);
            Announcement latest = Announcement.<Announcement>find("classroomId = ?1 order by createdAt desc", c.id).firstResult();
            out.add(new ClassroomSummary(c.id, c.name, c.longName,
                    my != null ? my.role.name() : "ADMIN",
                    members.size(),
                    (int) members.stream().filter(m -> m.role == ClassRole.TEACHER).count(),
                    headTeacher(members),
                    my != null ? unread(c.id, me.id, my.lastSeenAt) : 0,
                    latest == null ? null : new AnnouncementPreview(latest.id, latest.author.displayName,
                            excerpt(latest.body, 140), latest.createdAt)));
        }
        out.sort(Comparator.comparing(ClassroomSummary::name, GERMAN));
        return out;
    }

    public ClassroomDetail detail(Long classroomId, AppUser me) {
        ClassroomAccess.Perms p = access.require(classroomId, me);
        List<ClassroomMember> members = ClassroomMember.ofClassroom(classroomId);
        Classroom c = p.classroom();
        String role = p.admin() ? "ADMIN" : p.role().name();
        boolean head = !p.admin() && members.stream().anyMatch(m -> m.id.userId.equals(me.id) && m.head);
        String roleLabel = p.admin() ? "Administrator" : head ? "Klassenvorstand" : p.role().label();
        return new ClassroomDetail(c.id, c.name, c.longName, c.school, role, roleLabel, ClassroomDtos.Perms.of(p),
                (int) members.stream().filter(m -> m.role != ClassRole.TEACHER).count(),
                (int) members.stream().filter(m -> m.role == ClassRole.TEACHER).count(),
                StoredFile.count("classroomId", classroomId),
                headTeacher(members));
    }

    public List<MemberDto> members(Long classroomId, AppUser me) {
        access.require(classroomId, me);
        Comparator<ClassroomMember> order = Comparator
                .comparingInt((ClassroomMember m) -> m.role.ordinal())
                .thenComparing(m -> !m.head)
                .thenComparing(m -> lastName(m.user.displayName), GERMAN)
                .thenComparing(m -> m.user.displayName, GERMAN);
        return ClassroomMember.ofClassroom(classroomId).stream().sorted(order)
                .map(m -> new MemberDto(m.user.id, m.user.displayName, m.role.name(),
                        m.head ? "Klassenvorstand" : m.role.label(), m.head,
                        m.user.lastLoginAt != null, m.user.id.equals(me.id)))
                .toList();
    }

    public AnnouncementPage announcements(Long classroomId, AppUser me, Long before) {
        ClassroomAccess.Perms p = access.require(classroomId, me);
        Instant lastSeen = p.admin() ? null : ClassroomMember.of(classroomId, me.id).map(m -> m.lastSeenAt).orElse(null);

        List<Announcement> pinned = before == null
                ? Announcement.list("classroomId = ?1 and pinned = true order by createdAt desc", classroomId)
                : List.of();
        List<Announcement> page = before == null
                ? Announcement.find("classroomId = ?1 and pinned = false order by id desc", classroomId).page(0, PAGE_SIZE + 1).list()
                : Announcement.find("classroomId = ?1 and pinned = false and id < ?2 order by id desc", classroomId, before)
                .page(0, PAGE_SIZE + 1).list();
        boolean more = page.size() > PAGE_SIZE;
        if (more) page = page.subList(0, PAGE_SIZE);

        List<Announcement> all = new ArrayList<>(pinned);
        all.addAll(page);
        Map<Long, String> roles = roleMap(classroomId);
        Map<Long, List<StoredFile>> files = attachments(all.stream().map(a -> a.id).toList());
        Map<Long, List<AnnouncementComment>> comments = comments(all.stream().map(a -> a.id).toList());

        Function<Announcement, AnnouncementDto> map = a -> new AnnouncementDto(
                a.id, person(a.author, roles), a.body, a.pinned, a.createdAt, a.editedAt,
                !a.author.id.equals(me.id) && (lastSeen == null || a.createdAt.isAfter(lastSeen)) && !p.admin(),
                files.getOrDefault(a.id, List.of()).stream().map(ClassroomService::attachment).toList(),
                comments.getOrDefault(a.id, List.of()).stream().map(c -> new CommentDto(c.id, person(c.author, roles),
                        c.body, c.createdAt, p.isAuthorOrModerator(c.author.id, me.id))).toList(),
                a.author.id.equals(me.id),
                p.isAuthorOrModerator(a.author.id, me.id),
                p.canModerate());
        return new AnnouncementPage(pinned.stream().map(map).toList(), page.stream().map(map).toList(),
                more ? page.get(page.size() - 1).id : null);
    }

    /** Neueste Ankündigungen aus allen eigenen Klassen (für die "Heute"-Seite). */
    public List<FeedItem> feed(AppUser me, int limit) {
        Map<Long, ClassroomMember> mine = ClassroomMember.ofUser(me.id).stream()
                .collect(Collectors.toMap(m -> m.id.classroomId, Function.identity()));
        if (mine.isEmpty()) return List.of();
        Map<Long, Classroom> rooms = Classroom.<Classroom>list("id in ?1", mine.keySet()).stream()
                .collect(Collectors.toMap(c -> c.id, Function.identity()));
        List<Announcement> latest = Announcement.find("classroomId in ?1 order by createdAt desc", mine.keySet())
                .page(0, limit).list();
        List<Long> ids = latest.stream().map(a -> a.id).toList();
        Map<Long, List<StoredFile>> files = attachments(ids);
        Map<Long, List<AnnouncementComment>> comments = comments(ids);
        return latest.stream().map(a -> {
            Instant seen = mine.get(a.classroomId).lastSeenAt;
            return new FeedItem(a.id, a.classroomId, rooms.get(a.classroomId).name,
                    new Person(a.author.id, a.author.displayName, null), excerpt(a.body, 180), a.createdAt,
                    !a.author.id.equals(me.id) && (seen == null || a.createdAt.isAfter(seen)),
                    files.getOrDefault(a.id, List.of()).size(), comments.getOrDefault(a.id, List.of()).size());
        }).toList();
    }

    // ── Hilfen ────────────────────────────────────────────────

    static long unread(Long classroomId, Long userId, Instant lastSeen) {
        return lastSeen == null
                ? Announcement.count("classroomId = ?1 and author.id <> ?2", classroomId, userId)
                : Announcement.count("classroomId = ?1 and author.id <> ?2 and createdAt > ?3", classroomId, userId, lastSeen);
    }

    static Map<Long, String> roleMap(Long classroomId) {
        return ClassroomMember.ofClassroom(classroomId).stream().collect(Collectors.toMap(m -> m.id.userId,
                m -> m.head ? "Klassenvorstand" : m.role.label()));
    }

    static Person person(AppUser u, Map<Long, String> roles) {
        return new Person(u.id, u.displayName, roles.getOrDefault(u.id, u.role == Role.ADMIN ? "Administrator" : null));
    }

    static AttachmentDto attachment(StoredFile f) {
        return new AttachmentDto(f.id, f.originalName, f.contentType, f.sizeBytes, ContentTypes.inline(f.contentType));
    }

    static Map<Long, List<StoredFile>> attachments(Collection<Long> announcementIds) {
        if (announcementIds.isEmpty()) return Map.of();
        List<StoredFile> list = StoredFile.list("announcementId in ?1 order by id", announcementIds);
        return list.stream().collect(Collectors.groupingBy(f -> f.announcementId));
    }

    static Map<Long, List<AnnouncementComment>> comments(Collection<Long> announcementIds) {
        if (announcementIds.isEmpty()) return Map.of();
        List<AnnouncementComment> list = AnnouncementComment.list("announcementId in ?1 order by createdAt", announcementIds);
        return list.stream().collect(Collectors.groupingBy(c -> c.announcementId));
    }

    static String headTeacher(List<ClassroomMember> members) {
        return members.stream().filter(m -> m.head).map(m -> m.user.displayName).filter(Objects::nonNull).findFirst().orElse(null);
    }

    static String excerpt(String body, int max) {
        String flat = body.replaceAll("\\s+", " ").strip();
        if (flat.length() <= max) return flat;
        int cut = flat.lastIndexOf(' ', max);
        return flat.substring(0, cut > max / 2 ? cut : max) + " …";
    }

    private static String lastName(String name) {
        int i = name.lastIndexOf(' ');
        return i < 0 ? name : name.substring(i + 1);
    }
}
