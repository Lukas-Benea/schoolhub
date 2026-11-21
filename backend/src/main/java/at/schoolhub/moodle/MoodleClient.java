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
            out.add(new Course(c.path("id").asLong(), c.path("shortname").asText(""), c.path("fullname").asText("")));
        }
        return out;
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
