package at.schoolhub.moodle;

import at.schoolhub.common.AppConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Wählt anhand von {@code MOODLE_MODE} zwischen echter Moodle-Instanz und Demo. */
@ApplicationScoped
public class MoodleGatewaySelector {

    @Inject
    AppConfig config;
    @Inject
    RealMoodleGateway real;
    @Inject
    MockMoodleGateway mock;

    public MoodleGateway get() {
        return isMock() ? mock : real;
    }

    public boolean isMock() {
        return config.moodle().isMock();
    }

    public String defaultUrl() {
        return isMock() ? "https://moodle.demo.schoolhub" : config.moodle().url().orElse("");
    }
}
