package at.schoolhub.push;

import at.schoolhub.TestAuth;
import at.schoolhub.TestTime;
import at.schoolhub.untis.UntisCache;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.AuthSource;
import at.schoolhub.user.UserSettings;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

/** Ende-zu-Ende: Abo anlegen → Server verschlüsselt und sendet → "Browser" entschlüsselt. */
@QuarkusTest
class PushFlowTest {

    static WireMockServer pushService;

    @Inject
    ReminderJob job;
    @Inject
    UntisCache cache;

    /** Simuliertes Gerät mit eigenem Schlüsselpaar. */
    record Device(String endpoint, KeyPair keys, byte[] auth) {
        static Device create() {
            byte[] auth = new byte[16];
            new SecureRandom().nextBytes(auth);
            return new Device("http://localhost:" + pushService.port() + "/push/" + UUID.randomUUID(), EcKeys.generate(), auth);
        }

        String publicKey() {
            return EcKeys.b64(EcKeys.encodePublic((ECPublicKey) keys.getPublic()));
        }

        String json() {
            return "{\"endpoint\":\"" + endpoint + "\",\"keys\":{\"p256dh\":\"" + publicKey() + "\",\"auth\":\"" + EcKeys.b64(auth) + "\"}}";
        }

        String path() {
            return endpoint.substring(endpoint.indexOf("/push/"));
        }

        /** Entschlüsselt alle Nachrichten, die bei diesem Gerät angekommen sind. */
        List<JsonNode> received() {
            return pushService.findAll(postRequestedFor(urlEqualTo(path()))).stream()
                    .map(r -> decrypt(r.getBody())).toList();
        }

        JsonNode decrypt(byte[] body) {
            byte[] plain = WebPushCrypto.decrypt(body, (ECPrivateKey) keys.getPrivate(), EcKeys.encodePublic((ECPublicKey) keys.getPublic()), auth);
            try {
                return new ObjectMapper().readTree(plain).path("notification");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @BeforeAll
    static void startPushService() {
        pushService = new WireMockServer(options().dynamicPort());
        pushService.start();
    }

    @AfterAll
    static void stopPushService() {
        pushService.stop();
    }

    @BeforeEach
    void reset() {
        pushService.resetAll();
        pushService.stubFor(post(urlPathMatching("/push/.*")).willReturn(aResponse().withStatus(201)));
        QuarkusTransaction.requiringNew().run(() -> {
            PushSubscription.deleteAll();
            PushLog.deleteAll();
        });
    }

    private static Long userId(String username) {
        return QuarkusTransaction.requiringNew().call(() -> AppUser.find(AuthSource.UNTIS, "htl-demo", username).orElseThrow().id);
    }

    private static void subscribe(String token, Device d) {
        given().auth().oauth2(token).contentType(ContentType.JSON).body(d.json()).post("/api/push/subscriptions")
                .then().statusCode(204);
    }

    @Test
    void subscribeAndReceiveEncryptedTestMessage() {
        String token = TestAuth.demoToken("schueler");
        given().auth().oauth2(token).get("/api/push/config").then().body("enabled", is(true)).body("devices", is(0));
        Device phone = Device.create();
        subscribe(token, phone);
        given().auth().oauth2(token).get("/api/push/config").then().body("devices", is(1));

        given().auth().oauth2(token).post("/api/push/test").then().statusCode(200).body("sent", is(1));

        LoggedRequest req = pushService.findAll(postRequestedFor(urlEqualTo(phone.path()))).get(0);
        assertThat(req.getHeader("Content-Encoding")).isEqualTo("aes128gcm");
        assertThat(req.getHeader("Authorization")).startsWith("vapid t=");
        assertThat(req.getHeader("TTL")).isEqualTo("300");
        JsonNode n = phone.decrypt(req.getBody());
        assertThat(n.path("title").asText()).isEqualTo("SchoolHub");
        assertThat(n.at("/data/onActionClick/default/url").asText()).isEqualTo("/einstellungen");
    }

    @Test
    void rejectsForeignOrBrokenSubscriptions() {
        String token = TestAuth.demoToken("schueler");
        Device d = Device.create();
        String evil = d.json().replace(d.endpoint(), "https://evil.example/collect");
        given().auth().oauth2(token).contentType(ContentType.JSON).body(evil).post("/api/push/subscriptions")
                .then().statusCode(400).body("code", is("ENDPOINT"));
        String broken = d.json().replace(d.publicKey(), "abc");
        given().auth().oauth2(token).contentType(ContentType.JSON).body(broken).post("/api/push/subscriptions")
                .then().statusCode(400).body("code", is("SUBSCRIPTION"));
    }

    @Test
    void expiredSubscriptionsAreRemoved() {
        String token = TestAuth.demoToken("schueler");
        Device old = Device.create();
        subscribe(token, old);
        pushService.stubFor(post(urlEqualTo(old.path())).willReturn(aResponse().withStatus(410)));
        given().auth().oauth2(token).post("/api/push/test").then().body("removed", is(1));
        given().auth().oauth2(token).get("/api/push/config").then().body("devices", is(0));
    }

    @Test
    void unsubscribe() {
        String token = TestAuth.demoToken("schueler");
        Device d = Device.create();
        subscribe(token, d);
        given().auth().oauth2(token).contentType(ContentType.JSON).body("{\"endpoint\":\"" + d.endpoint() + "\"}")
                .post("/api/push/unsubscribe").then().statusCode(204);
        given().auth().oauth2(token).get("/api/push/config").then().body("devices", is(0));
    }

    @Test
    void dailyRemindersAreSentOnceAtChosenHour() {
        LocalDateTime sunday = LocalDateTime.of(2026, 11, 22, 17, 0);
        TestTime.install(sunday);
        String token = TestAuth.demoToken("schueler");
        cache.evictUser(userId("schueler"));
        Device phone = Device.create();
        subscribe(token, phone);

        assertThat(job.run(sunday.withHour(9))).isZero(); // falsche Uhrzeit
        int sent = job.run(sunday);
        assertThat(sent).isBetween(2, ReminderJob.MAX_PER_RUN);
        List<String> titles = phone.received().stream().map(n -> n.path("title").asText()).toList();
        // Arzttermin Mo 16.11. → Frist Mo 23.11. → am Sonntag "morgen letzter Tag"
        assertThat(titles).contains("Morgen letzter Tag: Entschuldigung abgeben");
        assertThat(titles).anyMatch(t -> t.startsWith("Morgen: ") && t.contains("im Stundenplan"));

        assertThat(job.run(sunday)).isZero(); // nichts doppelt
    }

    @Test
    void preferencesAreRespected() {
        LocalDateTime sunday = LocalDateTime.of(2026, 11, 22, 17, 0);
        TestTime.install(sunday);
        Long id = userId("schueler");
        AppUser user = QuarkusTransaction.requiringNew().call(() -> AppUser.findById(id));
        UserSettings off = new UserSettings();
        off.pushExcuses = false;
        off.pushTimetable = false;
        off.pushExams = false;
        off.pushMoodle = false;
        assertThat(job.collect(user, off, sunday.toLocalDate())).isEmpty();

        UserSettings onlyTimetable = new UserSettings();
        onlyTimetable.pushExcuses = false;
        onlyTimetable.pushExams = false;
        onlyTimetable.pushMoodle = false;
        assertThat(job.collect(user, onlyTimetable, sunday.toLocalDate()))
                .allMatch(i -> i.key().startsWith("timetable:"));
    }

    @Test
    void chatMessagesReachOfflineRecipients() throws InterruptedException {
        String mia = TestAuth.demoToken("schueler");
        String teacher = TestAuth.demoToken("lehrer");
        Device teacherPhone = Device.create();
        subscribe(teacher, teacherPhone);

        long huber = userId("lehrer");
        Number chatId = given().auth().oauth2(mia).contentType(ContentType.JSON).body("{\"userId\":" + huber + "}")
                .post("/api/chats/direct").then().statusCode(200).extract().path("id");
        given().auth().oauth2(mia)
                .multiPart(new io.restassured.builder.MultiPartSpecBuilder("Darf ich die Übung am Montag nachreichen?")
                        .controlName("body").charset("UTF-8").build())
                .post("/api/chats/" + chatId + "/messages").then().statusCode(201);

        for (int i = 0; i < 50 && teacherPhone.received().isEmpty(); i++) Thread.sleep(100); // Versand läuft im Hintergrund
        JsonNode n = teacherPhone.received().get(0);
        assertThat(n.path("title").asText()).isEqualTo("Mia Gruber");
        assertThat(n.path("body").asText()).isEqualTo("Darf ich die Übung am Montag nachreichen?");
        assertThat(n.at("/data/onActionClick/default/url").asText()).isEqualTo("/chats/" + chatId);
    }

    @Test
    void nextSchoolDaySkipsWeekend() {
        assertThat(ReminderJob.nextSchoolDay(LocalDate.of(2026, 11, 20))).isEqualTo(LocalDate.of(2026, 11, 23));
        assertThat(ReminderJob.nextSchoolDay(LocalDate.of(2026, 11, 22))).isEqualTo(LocalDate.of(2026, 11, 23));
    }
}
