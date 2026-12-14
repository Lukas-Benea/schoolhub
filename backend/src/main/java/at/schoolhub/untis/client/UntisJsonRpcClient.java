package at.schoolhub.untis.client;

import at.schoolhub.untis.Totp;
import at.schoolhub.untis.UntisException;
import at.schoolhub.untis.UntisException.Kind;
import at.schoolhub.untis.UntisModels.Element;
import at.schoolhub.untis.UntisModels.Ref;
import at.schoolhub.untis.UntisModels.Subject;
import at.schoolhub.untis.UntisModels.TimeUnit;
import at.schoolhub.untis.UntisModels.UntisPeriod;
import at.schoolhub.untis.UntisModels.UntisSession;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Schlanker Client für die WebUntis-JSON-RPC-API.
 * <p>Nicht thread-safe: pro Abruf wird ein eigener Client erzeugt (anmelden → abfragen → abmelden).</p>
 */
public class UntisJsonRpcClient implements AutoCloseable {

    private static final DateTimeFormatter UNTIS_DATE = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd
    private static final Pattern SESSION_COOKIE = Pattern.compile("JSESSIONID=([^;]+)");

    private final HttpClient http;
    private final ObjectMapper json;
    private final String baseUrl;
    private final String school;
    private final String clientName;
    private String sessionId;

    public UntisJsonRpcClient(HttpClient http, ObjectMapper json, String server, String school, String clientName) {
        this.http = http;
        this.json = json;
        this.baseUrl = normalizeServer(server);
        this.school = school;
        this.clientName = clientName;
    }

    /** Erlaubt {@code neilo.webuntis.com}, {@code https://neilo.webuntis.com/WebUntis/...} und {@code http://localhost:1234} (Tests). */
    public static String normalizeServer(String server) {
        if (server == null || server.isBlank()) {
            throw new UntisException(Kind.NOT_CONFIGURED, null, "UNTIS_SERVER ist nicht gesetzt.");
        }
        String s = server.trim();
        if (!s.startsWith("http://") && !s.startsWith("https://")) {
            s = "https://" + s;
        }
        int webuntis = s.indexOf("/WebUntis");
        if (webuntis > 0) {
            s = s.substring(0, webuntis);
        }
        return s.replaceAll("/+$", "");
    }

    // ── Anmeldung ─────────────────────────────────────────────

    public UntisSession authenticate(String user, String password) {
        ObjectNode params = json.createObjectNode()
                .put("user", user)
                .put("password", password)
                .put("client", clientName);
        JsonNode result = call("authenticate", params);
        sessionId = text(result, "sessionId");
        return new UntisSession(sessionId,
                result.path("personId").asInt(),
                result.path("personType").asInt(),
                result.hasNonNull("klasseId") ? result.get("klasseId").asInt() : null,
                null, null);
    }

    /**
     * Anmeldung per Untis-Secret (für Schulen mit Microsoft-/SSO-Login). Aus dem Secret wird ein
     * TOTP-Code berechnet und über die interne Schnittstelle der Untis-App angemeldet.
     */
    public UntisSession authenticateWithSecret(String user, String secret, Instant now) {
        if (!Totp.isValidSecret(secret)) {
            throw new UntisException(Kind.BAD_CREDENTIALS, null, "Das Untis-Secret hat ein ungültiges Format.");
        }
        ObjectNode auth = json.createObjectNode()
                .put("clientTime", now.toEpochMilli())
                .put("user", user)
                .put("otp", Totp.code(secret, now));
        ArrayNode params = json.createArrayNode().add(json.createObjectNode().set("auth", auth));
        String url = baseUrl + "/WebUntis/jsonrpc_intern.do?m=getUserData2017&school=" + enc(school) + "&v=i2.2";
        JsonNode result = post(url, rpcBody("getUserData2017", params));
        if (sessionId == null) {
            throw new UntisException(Kind.BAD_CREDENTIALS, null, "Untis hat keine Sitzung zurückgegeben – Secret prüfen.");
        }

        JsonNode userData = result.path("userData");
        Integer personId = userData.hasNonNull("elemId") ? userData.get("elemId").asInt() : null;
        Integer personType = personTypeOf(userData.path("elemType"));
        String displayName = userData.hasNonNull("displayName") ? userData.get("displayName").asText() : null;
        String klasseName = userData.hasNonNull("klasseName") ? userData.get("klasseName").asText() : null;

        if (personId == null || personType == null) {
            // Fallback: Person aus der Web-Konfiguration lesen
            JsonNode config = get(baseUrl + "/WebUntis/api/daytimetable/config").path("data").path("loginServiceConfig").path("user");
            personId = config.path("personId").asInt();
            for (JsonNode p : config.path("persons")) {
                if (p.path("id").asInt() == personId) {
                    personType = personTypeOf(p.path("type"));
                    displayName = displayName != null ? displayName : p.path("displayName").asText(null);
                }
            }
        }
        if (personId == null || personType == null || personId == 0) {
            throw new UntisException(Kind.PROTOCOL, null, "Untis-Person konnte nach dem Secret-Login nicht ermittelt werden.");
        }
        return new UntisSession(sessionId, personId, personType, null, displayName, klasseName);
    }

    public void logout() {
        if (sessionId == null) return;
        try {
            call("logout", json.createObjectNode());
        } catch (UntisException ignored) {
            // Abmelden ist "best effort" – die Sitzung läuft serverseitig ohnehin ab.
        } finally {
            sessionId = null;
        }
    }

    @Override
    public void close() {
        logout();
    }

    // ── Daten ─────────────────────────────────────────────────

    public List<UntisPeriod> getTimetable(int elementId, int elementType, LocalDate from, LocalDate to) {
        ObjectNode element = json.createObjectNode().put("id", elementId).put("type", elementType);
        ObjectNode options = json.createObjectNode();
        options.set("element", element);
        options.put("startDate", Integer.parseInt(from.format(UNTIS_DATE)));
        options.put("endDate", Integer.parseInt(to.format(UNTIS_DATE)));
        options.put("showInfo", true);
        options.put("showSubstText", true);
        options.put("showLsText", true);
        options.put("showStudentgroup", true);
        for (String f : List.of("klasseFields", "roomFields", "subjectFields", "teacherFields")) {
            options.set(f, json.createArrayNode().add("id").add("name").add("longname"));
        }
        JsonNode result = call("getTimetable", json.createObjectNode().set("options", options));
        List<UntisPeriod> periods = new ArrayList<>();
        if (!result.isArray()) throw new UntisException(Kind.PROTOCOL, null, "Stundenplan fehlt in der Untis-Antwort.");
        for (JsonNode p : result) {
            if (!p.hasNonNull("startTime") || !p.hasNonNull("endTime") || !p.hasNonNull("date"))
                throw new UntisException(Kind.PROTOCOL, null, "Unvollständiger Unterrichtszeitraum.");
            periods.add(new UntisPeriod(
                    p.path("id").asLong(),
                    LocalDate.parse(p.path("date").asText(), UNTIS_DATE),
                    untisTime(p.path("startTime").asInt()),
                    untisTime(p.path("endTime").asInt()),
                    refs(p.path("kl")), refs(p.path("te")), refs(p.path("su")), refs(p.path("ro")),
                    p.path("code").asText(null),
                    p.path("lstype").asText("ls"),
                    p.path("lstext").asText(null),
                    p.path("substText").asText(null),
                    p.path("info").asText(null),
                    p.path("activityType").asText(null)));
        }
        return periods;
    }

    /** Schuljahre der Schule als [Start, Ende]. */
    public List<LocalDate[]> getSchoolyears() {
        List<LocalDate[]> out = new ArrayList<>();
        for (JsonNode y : call("getSchoolyears", json.createObjectNode())) {
            out.add(new LocalDate[]{LocalDate.parse(y.path("startDate").asText(), UNTIS_DATE),
                    LocalDate.parse(y.path("endDate").asText(), UNTIS_DATE)});
        }
        return out;
    }

    public List<Subject> getSubjects() {
        List<Subject> list = new ArrayList<>();
        for (JsonNode s : call("getSubjects", json.createObjectNode())) {
            list.add(new Subject(s.path("id").asInt(), s.path("name").asText(), s.path("longName").asText(),
                    s.hasNonNull("backColor") ? "#" + s.get("backColor").asText() : null));
        }
        return list;
    }

    public List<Element> getTeachers() {
        List<Element> list = new ArrayList<>();
        for (JsonNode t : call("getTeachers", json.createObjectNode())) {
            String fore = t.path("foreName").asText("");
            String longName = t.path("longName").asText("");
            list.add(new Element(t.path("id").asInt(), t.path("name").asText(), (fore + " " + longName).trim()));
        }
        return list;
    }

    public List<Element> getRooms() {
        return elements("getRooms");
    }

    public List<Element> getKlassen() {
        return elements("getKlassen");
    }

    /** Zeitraster der Schule (Montag als Referenz). */
    public List<TimeUnit> getTimegrid() {
        return getTimegrid(null);
    }

    public List<TimeUnit> getTimegrid(LocalDate date) {
        List<TimeUnit> units = new ArrayList<>();
        JsonNode days = call("getTimegridUnits", json.createObjectNode());
        for (JsonNode day : days) {
            if (date != null && day.path("day").asInt() != date.getDayOfWeek().getValue() % 7 + 1) continue;
            for (JsonNode u : day.path("timeUnits")) {
                if (!u.hasNonNull("startTime") || !u.hasNonNull("endTime")) continue;
                LocalTime start = untisTime(u.path("startTime").asInt());
                LocalTime end = untisTime(u.path("endTime").asInt());
                if (start.isBefore(end)) units.add(new TimeUnit(u.path("name").asText(), start, end));
            }
            break;
        }
        return units;
    }

    /**
     * Abwesenheiten über die REST-Schnittstelle des Web-Klassenbuchs
     * ({@code /WebUntis/api/classreg/absences/students}). Nicht Teil der offiziellen JSON-RPC-API,
     * funktioniert aber mit derselben Sitzung.
     */
    public List<at.schoolhub.untis.UntisModels.UntisAbsence> getAbsences(int studentId, LocalDate from, LocalDate to) {
        String url = baseUrl + "/WebUntis/api/classreg/absences/students?startDate=" + from.format(UNTIS_DATE)
                + "&endDate=" + to.format(UNTIS_DATE) + "&studentId=" + studentId + "&excuseStatusId=-1";
        JsonNode root = get(url);
        JsonNode list = root.path("data").path("absences");
        List<at.schoolhub.untis.UntisModels.UntisAbsence> out = new ArrayList<>();
        for (JsonNode a : list) {
            JsonNode excuse = a.path("excuse");
            boolean excused = a.path("isExcused").asBoolean(false) || excuse.path("isExcused").asBoolean(false);
            String status = a.hasNonNull("excuseStatus") ? a.get("excuseStatus").asText()
                    : excuse.hasNonNull("excuseStatus") ? excuse.get("excuseStatus").asText() : null;
            out.add(new at.schoolhub.untis.UntisModels.UntisAbsence(
                    a.path("id").asLong(),
                    LocalDate.parse(a.path("startDate").asText(), UNTIS_DATE),
                    LocalDate.parse(a.path("endDate").asText(), UNTIS_DATE),
                    untisTime(a.path("startTime").asInt()),
                    untisTime(a.path("endTime").asInt()),
                    blank(a.path("reason").asText(null)),
                    blank(a.path("text").asText(null)),
                    excused,
                    blank(status)));
        }
        return out;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    // ── HTTP / JSON-RPC ───────────────────────────────────────

    private List<Element> elements(String method) {
        List<Element> list = new ArrayList<>();
        for (JsonNode e : call(method, json.createObjectNode())) {
            list.add(new Element(e.path("id").asInt(), e.path("name").asText(), e.path("longName").asText()));
        }
        return list;
    }

    JsonNode call(String method, JsonNode params) {
        return post(baseUrl + "/WebUntis/jsonrpc.do?school=" + enc(school), rpcBody(method, params));
    }

    private ObjectNode rpcBody(String method, JsonNode params) {
        ObjectNode body = json.createObjectNode();
        body.put("id", UUID.randomUUID().toString());
        body.put("method", method);
        body.set("params", params);
        body.put("jsonrpc", "2.0");
        return body;
    }

    private JsonNode post(String url, ObjectNode body) {
        try {
            HttpRequest request = request(url)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            captureSession(response);
            if (response.statusCode() >= 400) {
                throw new UntisException(Kind.UNAVAILABLE, response.statusCode(), "WebUntis antwortet mit HTTP " + response.statusCode());
            }
            JsonNode root = json.readTree(response.body());
            if (root.hasNonNull("error")) {
                JsonNode err = root.get("error");
                throw UntisException.fromRpcError(err.path("code").asInt(), err.path("message").asText());
            }
            return root.path("result");
        } catch (IOException e) {
            throw new UntisException(Kind.UNAVAILABLE, "WebUntis ist nicht erreichbar", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UntisException(Kind.UNAVAILABLE, "Abfrage unterbrochen", e);
        }
    }

    private JsonNode get(String url) {
        try {
            HttpResponse<String> response = http.send(request(url).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                throw new UntisException(Kind.UNAVAILABLE, response.statusCode(), "WebUntis antwortet mit HTTP " + response.statusCode());
            }
            return json.readTree(response.body());
        } catch (IOException e) {
            throw new UntisException(Kind.UNAVAILABLE, "WebUntis ist nicht erreichbar", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UntisException(Kind.UNAVAILABLE, "Abfrage unterbrochen", e);
        }
    }

    private HttpRequest.Builder request(String url) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json")
                .header("User-Agent", clientName);
        String schoolCookie = "schoolname=\"_" + Base64.getEncoder().encodeToString(school.getBytes(StandardCharsets.UTF_8)) + "\"";
        b.header("Cookie", sessionId != null ? "JSESSIONID=" + sessionId + "; " + schoolCookie : schoolCookie);
        return b;
    }

    private void captureSession(HttpResponse<?> response) {
        for (String cookie : response.headers().allValues("set-cookie")) {
            Matcher m = SESSION_COOKIE.matcher(cookie);
            if (m.find()) {
                sessionId = m.group(1);
            }
        }
    }

    // ── Hilfen ────────────────────────────────────────────────

    private static List<Ref> refs(JsonNode array) {
        List<Ref> list = new ArrayList<>();
        for (JsonNode r : array) {
            list.add(new Ref(r.path("id").asInt(), r.path("name").asText(""), r.path("longname").asText(""),
                    r.hasNonNull("orgid") ? r.get("orgid").asInt() : null,
                    r.hasNonNull("orgname") ? r.get("orgname").asText() : null));
        }
        return list;
    }

    static LocalTime untisTime(int hhmm) {
        return LocalTime.of(hhmm / 100, hhmm % 100);
    }

    private static Integer personTypeOf(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        if (node.isNumber()) return node.asInt();
        return switch (node.asText()) {
            case "STUDENT" -> 5;
            case "TEACHER" -> 2;
            default -> Optional.of(node.asText()).filter(s -> s.matches("\\d+")).map(Integer::parseInt).orElse(null);
        };
    }

    private static String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
