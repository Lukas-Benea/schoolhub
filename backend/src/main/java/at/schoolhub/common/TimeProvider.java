package at.schoolhub.common;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Zentrale Zeitquelle – in Tests austauschbar, damit "jetzt" reproduzierbar ist. */
@ApplicationScoped
public class TimeProvider {

    @Inject
    AppConfig config;

    public Instant now() {
        return Instant.now();
    }

    public ZoneId zone() {
        return ZoneId.of(config.timezone());
    }

    public LocalDateTime localNow() {
        return LocalDateTime.ofInstant(now(), zone());
    }

    public LocalDate today() {
        return localNow().toLocalDate();
    }
}
