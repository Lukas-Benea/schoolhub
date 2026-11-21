package at.schoolhub.moodle;

import at.schoolhub.moodle.MoodleModels.Assignment;
import at.schoolhub.moodle.MoodleModels.Course;
import at.schoolhub.moodle.MoodleModels.MoodleLogin;
import at.schoolhub.moodle.MoodleModels.SiteInfo;
import at.schoolhub.moodle.MoodleModels.Submission;
import at.schoolhub.moodle.MoodleModels.UploadFile;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

@ApplicationScoped
public class RealMoodleGateway implements MoodleGateway {

    @Inject
    ObjectMapper json;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private MoodleClient client(String baseUrl) {
        return new MoodleClient(http, json, baseUrl);
    }

    @Override
    public String login(String baseUrl, String username, String password) {
        return client(baseUrl).token(username, password);
    }

    @Override
    public SiteInfo siteInfo(MoodleLogin login) {
        return client(login.baseUrl()).siteInfo(login.token());
    }

    @Override
    public List<Course> courses(MoodleLogin login, long userId) {
        return client(login.baseUrl()).courses(login.token(), userId);
    }

    @Override
    public List<Assignment> assignments(MoodleLogin login, List<Long> courseIds) {
        return client(login.baseUrl()).assignments(login.token(), courseIds);
    }

    @Override
    public Submission submission(MoodleLogin login, long assignmentId) {
        return client(login.baseUrl()).submission(login.token(), assignmentId);
    }

    @Override
    public void saveDraft(MoodleLogin login, long assignmentId, List<UploadFile> files) {
        client(login.baseUrl()).saveDraft(login.token(), assignmentId, files);
    }

    @Override
    public void submit(MoodleLogin login, long assignmentId, boolean acceptStatement) {
        client(login.baseUrl()).submit(login.token(), assignmentId, acceptStatement);
    }
}
