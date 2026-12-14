package at.schoolhub.moodle;

import at.schoolhub.moodle.MoodleException.Kind;
import at.schoolhub.moodle.MoodleModels.Assignment;
import at.schoolhub.moodle.MoodleModels.Course;
import at.schoolhub.moodle.MoodleModels.SiteInfo;
import at.schoolhub.moodle.MoodleModels.Submission;
import at.schoolhub.moodle.MoodleModels.SubmittedFile;
import at.schoolhub.moodle.MoodleModels.UploadFile;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client für die Moodle-Web-Services (REST, JSON).
 * <ul>
 *   <li>Token: {@code /login/token.php?service=moodle_mobile_app}</li>
 *   <li>Funktionen: {@code /webservice/rest/server.php?wsfunction=…&moodlewsrestformat=json}</li>
 *   <li>Upload: {@code /webservice/upload.php} in den Entwurfsbereich ({@code filearea=draft})</li>
 * </ul>
 */
public class MoodleClient {

    private final HttpClient http;
    private final ObjectMapper json;
    private final String baseUrl;

    public MoodleClient(HttpClient http, ObjectMapper json, String baseUrl) {
        this.http = http;
        this.json = json;
        this.baseUrl = normalize(baseUrl);
    }

    /** Erlaubt "moodle.schule.at", "https://moodle.schule.at/" und "https://moodle.schule.at/my/". */
    public static String normalize(String url) {
        if (url == null || url.isBlank()) {
            throw new MoodleException(Kind.NOT_CONFIGURED, "Keine Moodle-Adresse angegeben.");
        }
        String s = url.strip();
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://" + s;
        for (String suffix : List.of("/my/", "/my", "/login/index.php", "/login/", "/index.php")) {
            if (s.endsWith(suffix)) s = s.substring(0, s.length() - suffix.length());
        }
        return s.replaceAll("/+$", "");
    }

    public String baseUrl() {
        return baseUrl;
    }

    // ── Anmeldung ─────────────────────────────────────────────

    public String token(String username, String password) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("username", username);
        form.put("password", password);
        form.put("service", "moodle_mobile_app");
        JsonNode r = post(baseUrl + "/login/token.php", form);
        if (r.hasNonNull("token")) return r.get("token").asText();
        throw MoodleException.fromError(r.path("errorcode").asText(null), r.path("error").asText(null));
    }

    public SiteInfo siteInfo(String token) {
        JsonNode r = call(token, "core_webservice_get_site_info", Map.of());
        return new SiteInfo(r.path("userid").asLong(), r.path("fullname").asText(""), r.path("sitename").asText(""),
                r.path("username").asText(""));
    }

    // ── Lesen ─────────────────────────────────────────────────

    public List<Course> courses(String token, long userId) {
        JsonNode r = call(token, "core_enrol_get_users_courses", Map.of("userid", String.valueOf(userId)));
        List<Course> out = new ArrayList<>();
        for (JsonNode c : r) {
            out.add(new Course(c.path("id").asLong(), c.path("shortname").asText(""), c.path("fullname").asText(""),
                    epoch(c.path("startdate").asLong()), epoch(c.path("enddate").asLong()), c.path("summary").asText(null),
                    List.of()));
        }
        return out;
    }

    /** Lehrkräfte ("Kontakte") je Kurs. Fehlt das Recht, bleibt die Liste leer. */
    public Map<Long, List<String>> contacts(String token, List<Long> courseIds) {
        Map<Long, List<String>> out = new java.util.HashMap<>();
        if (courseIds.isEmpty()) return out;
        JsonNode r = call(token, "core_course_get_courses_by_field", Map.of("field", "ids",
                "value", courseIds.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","))));
        for (JsonNode c : r.path("courses")) {
            List<String> names = new ArrayList<>();
            for (JsonNode t : c.path("contacts")) names.add(t.path("fullname").asText(""));
            out.put(c.path("id").asLong(), names);
        }
        return out;
    }

    /** Abschnitte und Inhalte eines Kurses. */
    public List<MoodleModels.Section> contents(String token, long courseId) {
        JsonNode r = call(token, "core_course_get_contents", Map.of("courseid", String.valueOf(courseId)));
        List<MoodleModels.Section> out = new ArrayList<>();
        for (JsonNode sec : r) {
            List<MoodleModels.Module> modules = new ArrayList<>();
            for (JsonNode m : sec.path("modules")) {
                List<MoodleModels.ModuleFile> files = new ArrayList<>();
                String external = null;
                for (JsonNode f : m.path("contents")) {
                    String type = f.path("type").asText("");
                    if ("url".equals(type)) {
                        external = f.path("fileurl").asText(null);
                    } else if ("file".equals(type)) {
                        files.add(new MoodleModels.ModuleFile(f.path("filename").asText(""), f.path("filepath").asText("/"),
                                f.path("fileurl").asText(""), f.path("filesize").asLong(), f.path("mimetype").asText(null),
                                epoch(f.path("timemodified").asLong())));
                    }
                }
                modules.add(new MoodleModels.Module(m.path("id").asLong(), m.path("instance").asLong(), m.path("modname").asText(""),
                        m.path("name").asText(""), m.path("url").asText(null), m.path("description").asText(null),
                        m.path("uservisible").asBoolean(true) && m.path("visible").asInt(1) == 1, files, external,
                        m.path("completion").asInt() > 0 && m.path("completiondata").hasNonNull("state")
                                ? m.path("completiondata").path("state").asInt() : null));
            }
            out.add(new MoodleModels.Section(sec.path("id").asLong(), sec.path("section").asInt(), sec.path("name").asText(""),
                    sec.path("visible").asInt(1) == 1, sec.path("summary").asText(null), modules));
        }
        return out;
    }

    public String pageContent(String token, long courseId, long cmid) {
        JsonNode r = call(token, "mod_page_get_pages_by_courses", Map.of("courseids[0]", String.valueOf(courseId)));
        for (JsonNode p : r.path("pages")) {
            if (p.path("coursemodule").asLong() == cmid) return p.path("content").asText(null);
        }
        return null;
    }

    public List<MoodleModels.ForumDiscussion> discussions(String token, long forumId) {
        JsonNode r = call(token, "mod_forum_get_forum_discussions", Map.of("forumid", String.valueOf(forumId),
                "perpage", "50", "page", "0"));
        List<MoodleModels.ForumDiscussion> out = new ArrayList<>();
        for (JsonNode d : r.path("discussions")) {
            out.add(new MoodleModels.ForumDiscussion(d.path("discussion").asLong(d.path("id").asLong()), d.path("name").asText(d.path("subject").asText("")),
                    d.path("userfullname").asText(""), epoch(d.path("created").asLong()), epoch(d.path("timemodified").asLong()),
                    d.path("numreplies").asInt(), d.path("message").asText(null), d.path("pinned").asBoolean(false)));
        }
        return out;
    }

    public List<MoodleModels.ForumPost> posts(String token, long discussionId) {
        JsonNode r = call(token, "mod_forum_get_discussion_posts", Map.of("discussionid", String.valueOf(discussionId)));
        List<MoodleModels.ForumPost> out = new ArrayList<>();
        for (JsonNode p : r.path("posts")) {
            out.add(new MoodleModels.ForumPost(p.path("id").asLong(), p.path("parentid").asLong(), p.path("subject").asText(""),
                    p.path("author").path("fullname").asText(""), epoch(p.path("timecreated").asLong()), p.path("message").asText(null)));
        }
        out.sort(java.util.Comparator.comparing(MoodleModels.ForumPost::created, java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())));
        return out;
    }

    /**
     * Lädt eine Datei mit dem Token. Nur Adressen auf derselben Moodle-Seite – sonst würde der Token an fremde Server gehen.
     */
    public MoodleModels.Download download(String token, MoodleModels.ModuleFile file, long maxBytes) {
        URI uri;
        try {
            uri = URI.create(file.fileUrl());
        } catch (IllegalArgumentException e) {
            throw new MoodleException(Kind.PROTOCOL, "Ungültige Dateiadresse.");
        }
        URI base = URI.create(baseUrl);
        if (!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())
                || !java.util.Objects.equals(uri.getHost(), base.getHost()) || uri.getPort() != base.getPort()
                || !uri.getPath().contains("pluginfile.php")) {
            throw new MoodleException(Kind.PROTOCOL, "Diese Datei liegt nicht auf deiner Moodle-Seite.");
        }
        String path = uri.getRawPath().replace("/webservice/pluginfile.php", "/pluginfile.php").replace("/pluginfile.php", "/webservice/pluginfile.php");
        String query = (uri.getRawQuery() == null ? "" : uri.getRawQuery().replaceAll("(^|&)token=[^&]*", "") + "&")
                + "token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        URI target = URI.create(uri.getScheme() + "://" + uri.getRawAuthority() + path + "?" + query.replaceFirst("^&", ""));
        HttpRequest req = HttpRequest.newBuilder(target).timeout(Duration.ofSeconds(60)).GET().build();
        try {
            HttpResponse<java.io.InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            try (java.io.InputStream in = res.body()) {
                if (res.statusCode() >= 400) throw new MoodleException(Kind.UNAVAILABLE, "Moodle antwortet mit HTTP " + res.statusCode());
                String type = res.headers().firstValue("Content-Type").orElse("application/octet-stream");
                if (type.startsWith("application/json")) {
                    JsonNode err = json.readTree(in);
                    throw MoodleException.fromError(err.path("errorcode").asText(null), err.path("error").asText(null));
                }
                byte[] content = in.readNBytes((int) Math.min(maxBytes + 1, Integer.MAX_VALUE - 8));
                if (content.length > maxBytes) throw new MoodleException(Kind.PROTOCOL, "Die Datei ist zu groß zum Weiterleiten.");
                return new MoodleModels.Download(file.name(), file.mimeType() != null ? file.mimeType() : type.split(";")[0], content);
            }
        } catch (IOException e) {
            throw new MoodleException(Kind.UNAVAILABLE, "Moodle ist nicht erreichbar.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MoodleException(Kind.UNAVAILABLE, "Abfrage unterbrochen", e);
        }
    }

    public List<Assignment> assignments(String token, List<Long> courseIds) {
        if (courseIds.isEmpty()) return List.of();
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 0; i < courseIds.size(); i++) params.put("courseids[" + i + "]", String.valueOf(courseIds.get(i)));
        JsonNode r = call(token, "mod_assign_get_assignments", params);
        List<Assignment> out = new ArrayList<>();
        for (JsonNode course : r.path("courses")) {
            for (JsonNode a : course.path("assignments")) {
                int maxFiles = 0;
                long maxBytes = 0;
                String types = "";
                boolean files = false;
                for (JsonNode cfg : a.path("configs")) {
                    if (!"assignsubmission".equals(cfg.path("subtype").asText()) || !"file".equals(cfg.path("plugin").asText())) continue;
                    String value = cfg.path("value").asText("");
                    switch (cfg.path("name").asText()) {
                        case "enabled" -> files = "1".equals(value);
                        case "maxfilesubmissions" -> maxFiles = parseInt(value);
                        case "maxsubmissionsizebytes" -> maxBytes = parseLong(value);
                        case "filetypeslist" -> types = value;
                        default -> {
                        }
                    }
                }
                out.add(new Assignment(a.path("id").asLong(), a.path("cmid").asLong(), course.path("id").asLong(),
                        a.path("name").asText(""), a.path("intro").asText(""),
                        epoch(a.path("duedate").asLong()), epoch(a.path("cutoffdate").asLong()),
                        epoch(a.path("allowsubmissionsfromdate").asLong()),
                        maxFiles, maxBytes, types, files, a.path("requiresubmissionstatement").asInt() == 1));
            }
        }
        return out;
    }

    public Submission submission(String token, long assignmentId) {
        JsonNode r = call(token, "mod_assign_get_submission_status", Map.of("assignid", String.valueOf(assignmentId)));
        JsonNode attempt = r.path("lastattempt");
        JsonNode sub = attempt.path("submission");
        if (sub.isMissingNode() || sub.isNull()) sub = attempt.path("teamsubmission");
        List<SubmittedFile> files = new ArrayList<>();
        for (JsonNode plugin : sub.path("plugins")) {
            if (!"file".equals(plugin.path("type").asText())) continue;
            for (JsonNode area : plugin.path("fileareas")) {
                for (JsonNode f : area.path("files")) {
                    files.add(new SubmittedFile(f.path("filename").asText(""), f.path("filesize").asLong(),
                            epoch(f.path("timemodified").asLong())));
                }
            }
        }
        JsonNode feedback = r.path("feedback");
        boolean graded = "graded".equals(attempt.path("gradingstatus").asText()) || feedback.has("gradefordisplay");
        String grade = feedback.hasNonNull("gradefordisplay") ? stripHtml(feedback.get("gradefordisplay").asText()) : null;
        return new Submission(sub.path("status").asText("new"), epoch(sub.path("timemodified").asLong()), files,
                attempt.path("canedit").asBoolean(false), attempt.path("cansubmit").asBoolean(false), graded, grade,
                null);
    }

    // ── Schreiben ─────────────────────────────────────────────

    /** Lädt alle Dateien in denselben Entwurfsbereich und speichert sie als Abgabe-Entwurf. */
    public void saveDraft(String token, long assignmentId, List<UploadFile> files) {
        long itemId = 0;
        for (UploadFile f : files) {
            itemId = upload(token, f, itemId);
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("assignmentid", String.valueOf(assignmentId));
        params.put("plugindata[files_filemanager]", String.valueOf(itemId));
        JsonNode r = call(token, "mod_assign_save_submission", params);
        throwOnWarnings(r);
    }

    public void submit(String token, long assignmentId, boolean acceptStatement) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("assignmentid", String.valueOf(assignmentId));
        params.put("acceptsubmissionstatement", acceptStatement ? "1" : "0");
        JsonNode r = call(token, "mod_assign_submit_for_grading", params);
        throwOnWarnings(r);
    }

    /** Lädt eine Datei in den Entwurfsbereich. {@code itemId} 0 = neuer Bereich. Gibt die Bereichs-ID zurück. */
    long upload(String token, UploadFile file, long itemId) {
        String boundary = "----schoolhub" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try {
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("token", token);
            fields.put("filearea", "draft");
            fields.put("itemid", String.valueOf(itemId));
            for (var e : fields.entrySet()) {
                body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + e.getKey() + "\"\r\n\r\n"
                        + e.getValue() + "\r\n").getBytes(StandardCharsets.UTF_8));
            }
            String safeName = file.name().replace("\"", "");
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file_1\"; filename=\"" + safeName
                    + "\"\r\nContent-Type: " + file.contentType() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(file.content());
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/webservice/upload.php"))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        JsonNode r = send(req);
        if (r.isArray() && !r.isEmpty() && r.get(0).hasNonNull("itemid")) return r.get(0).get("itemid").asLong();
        if (r.hasNonNull("errorcode") || r.hasNonNull("error")) {
            throw MoodleException.fromError(r.path("errorcode").asText(null), r.path("error").asText(null));
        }
        throw new MoodleException(Kind.PROTOCOL, "Moodle hat den Upload nicht bestätigt.");
    }

    // ── HTTP ──────────────────────────────────────────────────

    JsonNode call(String token, String function, Map<String, String> params) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("wstoken", token);
        form.put("wsfunction", function);
        form.put("moodlewsrestformat", "json");
        form.putAll(params);
        JsonNode r = post(baseUrl + "/webservice/rest/server.php", form);
        if (r.isObject() && r.hasNonNull("exception")) {
            throw MoodleException.fromError(r.path("errorcode").asText(null), r.path("message").asText(null));
        }
        return r;
    }

    private JsonNode post(String url, Map<String, String> form) {
        StringBuilder body = new StringBuilder();
        for (var e : form.entrySet()) {
            if (!body.isEmpty()) body.append('&');
            body.append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)).append('=')
                    .append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        return send(req);
    }

    private JsonNode send(HttpRequest req) {
        try {
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() >= 400) {
                throw new MoodleException(Kind.UNAVAILABLE, "Moodle antwortet mit HTTP " + res.statusCode());
            }
            String body = res.body().strip();
            if (body.startsWith("<")) {
                throw new MoodleException(Kind.PROTOCOL, "Unter dieser Adresse antwortet keine Moodle-Schnittstelle.");
            }
            return json.readTree(body.isEmpty() ? "null" : body);
        } catch (IOException e) {
            throw new MoodleException(Kind.UNAVAILABLE, "Moodle ist nicht erreichbar.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MoodleException(Kind.UNAVAILABLE, "Abfrage unterbrochen", e);
        }
    }

    private static void throwOnWarnings(JsonNode r) {
        JsonNode warnings = r.isArray() ? r : r.path("warnings");
        if (warnings.isArray() && !warnings.isEmpty()) {
            JsonNode w = warnings.get(0);
            throw new MoodleException(Kind.NOT_ALLOWED, "Moodle meldet: " + w.path("item").asText("")
                    + " " + w.path("message").asText("").strip());
        }
    }

    static Instant epoch(long seconds) {
        return seconds <= 0 ? null : Instant.ofEpochSecond(seconds);
    }

    static String stripHtml(String html) {
        return html.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").strip();
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
