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
        MoodleClient c = client(login.baseUrl());
        List<Course> courses = c.courses(login.token(), userId);
        java.util.Map<Long, List<String>> contacts;
        try {
            contacts = c.contacts(login.token(), courses.stream().map(Course::id).toList());
        } catch (RuntimeException e) {
            contacts = java.util.Map.of(); // Lehrkräfte sind nur Zusatzinfo
        }
        java.util.Map<Long, List<String>> t = contacts;
        return courses.stream().map(x -> new Course(x.id(), x.shortName(), x.fullName(), x.startDate(), x.endDate(),
                x.summaryHtml(), t.getOrDefault(x.id(), List.of()))).toList();
    }

    @Override
    public List<at.schoolhub.moodle.MoodleModels.Section> contents(MoodleLogin login, long courseId) {
        return client(login.baseUrl()).contents(login.token(), courseId);
    }

    @Override
    public String pageContent(MoodleLogin login, long courseId, long cmid) {
        return client(login.baseUrl()).pageContent(login.token(), courseId, cmid);
    }

    @Override
    public List<at.schoolhub.moodle.MoodleModels.ForumDiscussion> discussions(MoodleLogin login, long forumId) {
        return client(login.baseUrl()).discussions(login.token(), forumId);
    }

    @Override
    public List<at.schoolhub.moodle.MoodleModels.ForumPost> posts(MoodleLogin login, long discussionId) {
        return client(login.baseUrl()).posts(login.token(), discussionId);
    }

    @Override
    public at.schoolhub.moodle.MoodleModels.Download download(MoodleLogin login, at.schoolhub.moodle.MoodleModels.ModuleFile file) {
        return client(login.baseUrl()).download(login.token(), file, 100L * 1024 * 1024);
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
