package at.schoolhub.untis.client;

import at.schoolhub.untis.Totp;
import at.schoolhub.untis.UntisException;
import at.schoolhub.untis.UntisModels.UntisPeriod;
import at.schoolhub.untis.UntisModels.UntisSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Prüft den JSON-RPC-Client gegen einen simulierten WebUntis-Server. */
class UntisJsonRpcClientTest {

    private static final String RPC = "/WebUntis/jsonrpc.do";
    private WireMockServer server;
    private UntisJsonRpcClient client;

    @BeforeEach
    void start() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
        client = new UntisJsonRpcClient(HttpClient.newHttpClient(), new ObjectMapper(),
                "http://localhost:" + server.port(), "htl-test", "SchoolHub");
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private void stubMethod(String method, String resultJson) {
        server.stubFor(post(urlPathEqualTo(RPC))
                .withRequestBody(matchingJsonPath("$.method", equalTo(method)))
                .willReturn(okJson("{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"result\":" + resultJson + "}")
                        .withHeader("Set-Cookie", "JSESSIONID=ABC123; Path=/WebUntis; HttpOnly")));
    }

    @Test
    void authenticateSendsCredentialsAndReturnsPerson() {
        stubMethod("authenticate", """
                {"sessionId":"ABC123","personType":5,"personId":4711,"klasseId":301}""");

        UntisSession session = client.authenticate("mia", "pw");

        assertThat(session.personId()).isEqualTo(4711);
        assertThat(session.personType()).isEqualTo(5);
        assertThat(session.klasseId()).isEqualTo(301);
        server.verify(postRequestedFor(urlEqualTo(RPC + "?school=htl-test"))
                .withRequestBody(matchingJsonPath("$.params.user", equalTo("mia")))
                .withRequestBody(matchingJsonPath("$.params.password", equalTo("pw")))
                .withRequestBody(matchingJsonPath("$.params.client", equalTo("SchoolHub")))
                .withRequestBody(matchingJsonPath("$.jsonrpc", equalTo("2.0"))));
    }

    @Test
    void wrongPasswordBecomesBadCredentials() {
        server.stubFor(post(urlPathEqualTo(RPC)).willReturn(okJson(
                "{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"error\":{\"code\":-8504,\"message\":\"bad credentials\"}}")));

        assertThatThrownBy(() -> client.authenticate("mia", "falsch"))
                .isInstanceOf(UntisException.class)
                .extracting(e -> ((UntisException) e).kind())
                .isEqualTo(UntisException.Kind.BAD_CREDENTIALS);
    }

    @Test
    void serverErrorBecomesUnavailable() {
        server.stubFor(post(urlPathEqualTo(RPC)).willReturn(serverError()));

        assertThatThrownBy(() -> client.authenticate("mia", "pw"))
                .extracting(e -> ((UntisException) e).kind())
                .isEqualTo(UntisException.Kind.UNAVAILABLE);
    }

    @Test
    void timetableUsesSessionCookieAndParsesPeriods() {
        stubMethod("authenticate", "{\"sessionId\":\"ABC123\",\"personType\":5,\"personId\":4711}");
        stubMethod("getTimetable", """
                [{"id":1,"date":20261123,"startTime":800,"endTime":850,
                  "kl":[{"id":301,"name":"4BHITM","longname":"4. Jahrgang"}],
                  "te":[{"id":102,"name":"WAG","longname":"Wagner","orgid":101,"orgname":"HUB"}],
                  "su":[{"id":4,"name":"POS","longname":"Programmieren"}],
                  "ro":[{"id":201,"name":"E58","longname":"Stammklasse"}],
                  "substText":"Vertretung"},
                 {"id":2,"date":20261123,"startTime":955,"endTime":1045,"code":"cancelled",
                  "kl":[],"te":[],"su":[{"id":2,"name":"D","longname":"Deutsch"}],"ro":[]}]""");

        client.authenticate("mia", "pw");
        List<UntisPeriod> periods = client.getTimetable(4711, 5, LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 27));

        assertThat(periods).hasSize(2);
        UntisPeriod first = periods.get(0);
        assertThat(first.date()).isEqualTo(LocalDate.of(2026, 11, 23));
        assertThat(first.start()).isEqualTo(LocalTime.of(8, 0));
        assertThat(first.teachers().get(0).orgName()).isEqualTo("HUB");
        assertThat(periods.get(1).start()).isEqualTo(LocalTime.of(9, 55));
        assertThat(periods.get(1).code()).isEqualTo("cancelled");

        server.verify(postRequestedFor(urlPathEqualTo(RPC))
                .withRequestBody(matchingJsonPath("$.method", equalTo("getTimetable")))
                .withRequestBody(matchingJsonPath("$.params.options.element.id", equalTo("4711")))
                .withRequestBody(matchingJsonPath("$.params.options.startDate", equalTo("20261123")))
                .withRequestBody(matchingJsonPath("$.params.options.endDate", equalTo("20261127")))
                .withHeader("Cookie", containing("JSESSIONID=ABC123")));
    }

    @Test
    void masterDataCallsAreParsed() {
        stubMethod("getSubjects", "[{\"id\":4,\"name\":\"POS\",\"longName\":\"Programmieren\",\"backColor\":\"30A46C\"}]");
        stubMethod("getTeachers", "[{\"id\":101,\"name\":\"HUB\",\"foreName\":\"Thomas\",\"longName\":\"Huber\"}]");
        stubMethod("getRooms", "[{\"id\":201,\"name\":\"E58\",\"longName\":\"Stammklasse\"}]");
        stubMethod("getTimegridUnits", "[{\"day\":2,\"timeUnits\":[{\"name\":\"1\",\"startTime\":800,\"endTime\":850}]}]");

        assertThat(client.getSubjects().get(0).backColor()).isEqualTo("#30A46C");
        assertThat(client.getTeachers().get(0).longName()).isEqualTo("Thomas Huber");
        assertThat(client.getRooms().get(0).name()).isEqualTo("E58");
        assertThat(client.getTimegrid().get(0).end()).isEqualTo(LocalTime.of(8, 50));
    }

    @Test
    void roomGridUsesSelectedWeekdayAndMissingTimetableIsAnError() {
        stubMethod("getTimegridUnits", """
                [{"day":2,"timeUnits":[{"name":"1","startTime":800,"endTime":850}]},
                 {"day":3,"timeUnits":[{"name":"1","startTime":900,"endTime":945}]}]""");
        LocalDate tuesday = LocalDate.of(2026, 11, 24);
        assertThat(client.getTimegrid(tuesday)).singleElement().satisfies(unit ->
                assertThat(unit.start()).isEqualTo(LocalTime.of(9, 0)));
        assertThat(client.getTimegrid(tuesday.plusDays(1))).isEmpty();
        stubMethod("getTimetable", "null");
        assertThatThrownBy(() -> client.getTimetable(1, 4, tuesday, tuesday)).isInstanceOf(UntisException.class);
    }

    @Test
    void schoolyearsAreParsed() {
        stubMethod("getSchoolyears", "[{\"id\":12,\"name\":\"2026/2027\",\"startDate\":20260914,\"endDate\":20270912}]");
        assertThat(client.getSchoolyears()).singleElement()
                .satisfies(y -> assertThat(y).containsExactly(LocalDate.of(2026, 9, 14), LocalDate.of(2027, 9, 12)));
    }

    @Test
    void missingRightIsReportedAsNoRight() {
        server.stubFor(post(urlPathEqualTo(RPC)).willReturn(okJson(
                "{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"error\":{\"code\":-8509,\"message\":\"no right\"}}")));
        assertThatThrownBy(() -> client.getTeachers())
                .extracting(e -> ((UntisException) e).kind())
                .isEqualTo(UntisException.Kind.NO_RIGHT);
    }

    @Test
    void logoutIsSentAndClearsSession() {
        stubMethod("authenticate", "{\"sessionId\":\"ABC123\",\"personType\":5,\"personId\":1}");
        stubMethod("logout", "null");
        client.authenticate("mia", "pw");
        client.close();
        server.verify(1, postRequestedFor(urlPathEqualTo(RPC)).withRequestBody(matchingJsonPath("$.method", equalTo("logout"))));
        client.close(); // zweites Schließen ohne Sitzung schickt nichts mehr
        server.verify(1, postRequestedFor(urlPathEqualTo(RPC)).withRequestBody(matchingJsonPath("$.method", equalTo("logout"))));
    }

    @Test
    void secretLoginSendsOtpAndReadsUserData() {
        String secret = "JBSWY3DPEHPK3PXP";
        Instant now = Instant.parse("2026-11-23T07:00:00Z");
        server.stubFor(post(urlPathEqualTo("/WebUntis/jsonrpc_intern.do"))
                .withQueryParam("m", equalTo("getUserData2017"))
                .willReturn(okJson("""
                        {"jsonrpc":"2.0","id":"1","result":{"userData":{"elemType":"STUDENT","elemId":4711,
                         "displayName":"Mia Gruber","klasseName":"4BHITM"}}}""")
                        .withHeader("Set-Cookie", "JSESSIONID=OTP999; Path=/WebUntis")));

        UntisSession session = client.authenticateWithSecret("mia", secret, now);

        assertThat(session.personId()).isEqualTo(4711);
        assertThat(session.personType()).isEqualTo(5);
        assertThat(session.displayName()).isEqualTo("Mia Gruber");
        server.verify(postRequestedFor(urlPathEqualTo("/WebUntis/jsonrpc_intern.do"))
                .withQueryParam("school", equalTo("htl-test"))
                .withRequestBody(matchingJsonPath("$.params[0].auth.user", equalTo("mia")))
                .withRequestBody(matchingJsonPath("$.params[0].auth.otp", equalTo(Totp.code(secret, now))))
                .withRequestBody(matchingJsonPath("$.params[0].auth.clientTime", equalTo(String.valueOf(now.toEpochMilli())))));
    }

    @Test
    void secretLoginFallsBackToConfigEndpoint() {
        server.stubFor(post(urlPathEqualTo("/WebUntis/jsonrpc_intern.do"))
                .willReturn(okJson("{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"result\":{}}")
                        .withHeader("Set-Cookie", "JSESSIONID=OTP999")));
        server.stubFor(get(urlPathEqualTo("/WebUntis/api/daytimetable/config"))
                .withHeader("Cookie", containing("JSESSIONID=OTP999"))
                .willReturn(okJson("""
                        {"data":{"loginServiceConfig":{"user":{"personId":101,
                         "persons":[{"id":101,"type":"TEACHER","displayName":"Thomas Huber"}]}}}}""")));

        UntisSession session = client.authenticateWithSecret("huber", "JBSWY3DPEHPK3PXP", Instant.now());

        assertThat(session.personId()).isEqualTo(101);
        assertThat(session.personType()).isEqualTo(2);
    }

    @Test
    void invalidSecretIsRejectedLocally() {
        assertThatThrownBy(() -> client.authenticateWithSecret("mia", "kein secret!", Instant.now()))
                .extracting(e -> ((UntisException) e).kind())
                .isEqualTo(UntisException.Kind.BAD_CREDENTIALS);
        assertThat(server.getAllServeEvents()).isEmpty();
    }

    @Test
    void normalizesServerAddress() {
        assertThat(UntisJsonRpcClient.normalizeServer("neilo.webuntis.com")).isEqualTo("https://neilo.webuntis.com");
        assertThat(UntisJsonRpcClient.normalizeServer("https://neilo.webuntis.com/WebUntis/?school=x#/basic/login"))
                .isEqualTo("https://neilo.webuntis.com");
        assertThatThrownBy(() -> UntisJsonRpcClient.normalizeServer(" "))
                .extracting(e -> ((UntisException) e).kind())
                .isEqualTo(UntisException.Kind.NOT_CONFIGURED);
    }

    @Test
    void absencesAreReadFromClassRegisterApi() {
        stubMethod("authenticate", "{\"sessionId\":\"ABC123\",\"personType\":5,\"personId\":4711}");
        server.stubFor(get(urlPathEqualTo("/WebUntis/api/classreg/absences/students"))
                .withQueryParam("studentId", equalTo("4711"))
                .withQueryParam("startDate", equalTo("20260901"))
                .withQueryParam("excuseStatusId", equalTo("-1"))
                .withHeader("Cookie", containing("JSESSIONID=ABC123"))
                .willReturn(okJson("""
                        {"data":{"absences":[
                          {"id":17,"startDate":20261118,"endDate":20261119,"startTime":800,"endTime":1655,
                           "reason":"Krankheit","text":"","isExcused":false,"excuseStatus":"offen"},
                          {"id":18,"startDate":20261002,"endDate":20261002,"startTime":800,"endTime":850,
                           "reason":"Verspätung","excuse":{"isExcused":true,"excuseStatus":"entschuldigt"}}]}}""")));

        client.authenticate("mia", "pw");
        var list = client.getAbsences(4711, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31));

        assertThat(list).hasSize(2);
        assertThat(list.get(0).startDate()).isEqualTo(LocalDate.of(2026, 11, 18));
        assertThat(list.get(0).endTime()).isEqualTo(LocalTime.of(16, 55));
        assertThat(list.get(0).excused()).isFalse();
        assertThat(list.get(0).text()).isNull();
        assertThat(list.get(1).excused()).isTrue();
        assertThat(list.get(1).excuseStatus()).isEqualTo("entschuldigt");
    }
}
