package at.schoolhub.files;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Bestimmt den Dateityp anhand der Endung und entscheidet, was im Browser angezeigt werden darf. */
public final class ContentTypes {

    private static final Map<String, String> BY_EXTENSION = Map.ofEntries(
            Map.entry("pdf", "application/pdf"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("txt", "text/plain"),
            Map.entry("md", "text/markdown"),
            Map.entry("csv", "text/csv"),
            Map.entry("java", "text/plain"),
            Map.entry("sql", "text/plain"),
            Map.entry("json", "application/json"),
            Map.entry("zip", "application/zip"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("mp4", "video/mp4"),
            Map.entry("mp3", "audio/mpeg"));

    /** Diese Typen darf der Browser direkt anzeigen. SVG und HTML nicht (könnten Skripte enthalten). */
    private static final Set<String> INLINE = Set.of(
            "application/pdf", "image/png", "image/jpeg", "image/gif", "image/webp", "text/plain", "video/mp4", "audio/mpeg");

    private ContentTypes() {
    }

    public static String forName(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0) return "application/octet-stream";
        return BY_EXTENSION.getOrDefault(filename.substring(dot + 1).toLowerCase(Locale.ROOT), "application/octet-stream");
    }

    public static boolean inline(String contentType) {
        return INLINE.contains(contentType);
    }

    /** Entfernt Pfadanteile und Steuerzeichen aus einem hochgeladenen Dateinamen. */
    public static String cleanName(String name) {
        if (name == null) return "datei";
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        n = n.replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (n.isEmpty() || n.equals(".") || n.equals("..")) return "datei";
        return n.length() > 200 ? n.substring(n.length() - 200) : n;
    }
}
