package at.schoolhub;

import at.schoolhub.common.TimeProvider;
import io.quarkus.test.junit.QuarkusMock;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Steuerbare Uhr für Tests. */
public class TestTime extends TimeProvider {

    public static final ZoneId VIENNA = ZoneId.of("Europe/Vienna");
    private Instant now;

    public TestTime(LocalDateTime localNow) {
        this.now = localNow.atZone(VIENNA).toInstant();
    }

    public static TestTime install(LocalDateTime localNow) {
        TestTime t = new TestTime(localNow);
        QuarkusMock.installMockForType(t, TimeProvider.class);
        return t;
    }

    public void advanceMinutes(long minutes) {
        now = now.plusSeconds(minutes * 60);
    }

    @Override
    public Instant now() {
        return now;
    }

    @Override
    public ZoneId zone() {
        return VIENNA;
    }
}
