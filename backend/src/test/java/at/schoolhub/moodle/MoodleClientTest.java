package at.schoolhub.moodle;

import at.schoolhub.moodle.MoodleModels.Assignment;
import at.schoolhub.moodle.MoodleModels.Submission;
import at.schoolhub.moodle.MoodleModels.UploadFile;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Moodle-Web-Services gegen einen simulierten Server. */
class MoodleClientTest {

    private static final String REST = "/webservice/rest/server.php";
    private WireMockServer server;
    private MoodleClient client;

    @BeforeEach
    void start() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
        client = new MoodleClient(HttpClient.newHttpClient(), new ObjectMapper(), "http://localhost:" + server.port() + "/my/");
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private void stubFunction(String fn, String json) {
        server.stubFor(post(urlPathEqualTo(REST)).withRequestBody(containing("wsfunction=" + fn)).willReturn(okJson(json)));
    }

    @Test
    void tokenLogin() {
        server.stubFor(post(urlPathEqualTo("/login/token.php"))
                .withRequestBody(containing("username=mia"))
                .withRequestBody(containing("service=moodle_mobile_app"))
                .willReturn(okJson("{\"token\":\"abc123\",\"privatetoken\":null}")));
        assertThat(client.token("mia", "pw")).isEqualTo("abc123");
    }

    @Test
    void wrongPasswordIsBadCredentials() {
        server.stubFor(post(urlPathEqualTo("/login/token.php"))
                .willReturn(okJson("{\"error\":\"Invalid login\",\"errorcode\":\"invalidlogin\"}")));
        assertThatThrownBy(() -> client.token("mia", "x"))
                .extracting(e -> ((MoodleException) e).kind()).isEqualTo(MoodleException.Kind.BAD_CREDENTIALS);
    }

    @Test
    void invalidTokenIsReported() {
        server.stubFor(post(urlPathEqualTo(REST)).willReturn(okJson(
                "{\"exception\":\"moodle_exception\",\"errorcode\":\"invalidtoken\",\"message\":\"Invalid token\"}")));
        assertThatThrownBy(() -> client.siteInfo("bad"))
                .extracting(e -> ((MoodleException) e).kind()).isEqualTo(MoodleException.Kind.INVALID_TOKEN);
    }

    @Test
    void htmlInsteadOfJsonMeansWrongAddress() {
        server.stubFor(post(urlPathEqualTo(REST)).willReturn(ok("<html>Login</html>")));
        assertThatThrownBy(() -> client.siteInfo("t"))
                .extracting(e -> ((MoodleException) e).kind()).isEqualTo(MoodleException.Kind.PROTOCOL);
    }

    @Test
    void siteInfoAndCourses() {
        stubFunction("core_webservice_get_site_info", "{\"userid\":42,\"fullname\":\"Mia Gruber\",\"sitename\":\"Moodle HTL\",\"username\":\"mia\"}");
        stubFunction("core_enrol_get_users_courses", "[{\"id\":7,\"shortname\":\"POS\",\"fullname\":\"Programmieren\"}]");
        assertThat(client.siteInfo("t").userId()).isEqualTo(42);
        assertThat(client.courses("t", 42).get(0).shortName()).isEqualTo("POS");
        server.verify(postRequestedFor(urlPathEqualTo(REST))
                .withRequestBody(containing("wstoken=t"))
                .withRequestBody(containing("moodlewsrestformat=json"))
                .withRequestBody(containing("userid=42")));
    }

    @Test
    void assignmentsWithFileSettings() {
        stubFunction("mod_assign_get_assignments", """
                {"courses":[{"id":7,"assignments":[{"id":5,"cmid":55,"name":"Übung","intro":"<p>Hallo</p>",
                  "duedate":1795000000,"cutoffdate":0,"allowsubmissionsfromdate":0,"requiresubmissionstatement":1,
                  "configs":[
                    {"plugin":"file","subtype":"assignsubmission","name":"enabled","value":"1"},
                    {"plugin":"file","subtype":"assignsubmission","name":"maxfilesubmissions","value":"3"},
                    {"plugin":"file","subtype":"assignsubmission","name":"maxsubmissionsizebytes","value":"1048576"},
                    {"plugin":"comments","subtype":"assignsubmission","name":"enabled","value":"1"}]}]}],"warnings":[]}""");
        List<Assignment> list = client.assignments("t", List.of(7L, 8L));
        Assignment a = list.get(0);
        assertThat(a.cmid()).isEqualTo(55);
        assertThat(a.courseId()).isEqualTo(7);
        assertThat(a.dueDate()).isEqualTo(Instant.ofEpochSecond(1795000000));
        assertThat(a.cutoffDate()).isNull();
        assertThat(a.maxFiles()).isEqualTo(3);
        assertThat(a.maxBytes()).isEqualTo(1048576);
        assertThat(a.fileSubmissions()).isTrue();
        assertThat(a.requireStatement()).isTrue();
        server.verify(postRequestedFor(urlPathEqualTo(REST))
                .withRequestBody(containing("courseids%5B0%5D=7"))
                .withRequestBody(containing("courseids%5B1%5D=8")));
    }

    @Test
    void submissionStatus() {
        stubFunction("mod_assign_get_submission_status", """
                {"lastattempt":{"submission":{"status":"draft","timemodified":1795000000,"plugins":[
                   {"type":"file","fileareas":[{"area":"submission_files","files":[
                     {"filename":"loesung.zip","filesize":2048,"timemodified":1795000000}]}]},
                   {"type":"comments"}]},
                 "canedit":true,"cansubmit":true,"gradingstatus":"notgraded"},"warnings":[]}""");
        Submission s = client.submission("t", 5);
        assertThat(s.status()).isEqualTo("draft");
        assertThat(s.files()).extracting(MoodleModels.SubmittedFile::name).containsExactly("loesung.zip");
        assertThat(s.canSubmit()).isTrue();
        assertThat(s.graded()).isFalse();
    }

    @Test
    void draftUploadsAllFilesIntoOneAreaThenSaves() {
        server.stubFor(post(urlPathEqualTo("/webservice/upload.php"))
                .withRequestBody(containing("name=\"itemid\"\r\n\r\n0"))
                .willReturn(okJson("[{\"itemid\":991,\"filename\":\"a.txt\"}]")));
        server.stubFor(post(urlPathEqualTo("/webservice/upload.php"))
                .withRequestBody(containing("name=\"itemid\"\r\n\r\n991"))
                .willReturn(okJson("[{\"itemid\":991,\"filename\":\"b.txt\"}]")));
        stubFunction("mod_assign_save_submission", "[]");

        client.saveDraft("t", 5, List.of(
                new UploadFile("a.txt", "text/plain", "A".getBytes(StandardCharsets.UTF_8)),
                new UploadFile("b.txt", "text/plain", "B".getBytes(StandardCharsets.UTF_8))));

        server.verify(2, postRequestedFor(urlPathEqualTo("/webservice/upload.php")).withRequestBody(containing("name=\"token\"")));
        server.verify(postRequestedFor(urlPathEqualTo(REST))
                .withRequestBody(containing("wsfunction=mod_assign_save_submission"))
                .withRequestBody(containing("plugindata%5Bfiles_filemanager%5D=991")));
    }

    @Test
    void submitForGradingAndWarnings() {
        stubFunction("mod_assign_submit_for_grading", "[]");
        client.submit("t", 5, true);
        server.verify(postRequestedFor(urlPathEqualTo(REST)).withRequestBody(containing("acceptsubmissionstatement=1")));

        server.resetAll();
        stubFunction("mod_assign_submit_for_grading", "[{\"item\":\"Aufgabe\",\"warningcode\":\"couldnotsubmitforgrading\",\"message\":\"Nicht erlaubt\"}]");
        assertThatThrownBy(() -> client.submit("t", 5, false))
                .extracting(e -> ((MoodleException) e).kind()).isEqualTo(MoodleException.Kind.NOT_ALLOWED);
    }

    @Test
    void normalizesAddresses() {
        assertThat(MoodleClient.normalize("moodle.schule.at")).isEqualTo("https://moodle.schule.at");
        assertThat(MoodleClient.normalize("https://moodle.schule.at/login/index.php")).isEqualTo("https://moodle.schule.at");
        assertThatThrownBy(() -> MoodleClient.normalize(""))
                .extracting(e -> ((MoodleException) e).kind()).isEqualTo(MoodleException.Kind.NOT_CONFIGURED);
    }
}
