package at.schoolhub.untis;

import at.schoolhub.common.AppConfig;
import at.schoolhub.common.TimeProvider;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Zwischenspeicher für Untis-Antworten in PostgreSQL.
 * <ul>
 *   <li>Ist ein Eintrag jünger als {@code UNTIS_CACHE_MINUTES} (mind. 15), wird Untis nicht gefragt.</li>
 *   <li>Ist Untis nicht erreichbar, wird der letzte bekannte Stand geliefert ({@code stale = true}).</li>
 *   <li>Gleichzeitige Anfragen desselben Benutzers für denselben Schlüssel lösen nur einen Abruf aus.</li>
 * </ul>
 */
@ApplicationScoped
public class UntisCache {

    private static final Logger LOG = Logger.getLogger(UntisCache.class);
    public static final int MIN_MINUTES = 15;

    public record Cached<T>(T value, Instant fetchedAt, boolean fromCache, boolean stale) {
    }

    @Inject
    EntityManager em;
    @Inject
    ObjectMapper json;
    @Inject
    TimeProvider time;
    @Inject
    AppConfig config;

    private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();

    /** Mindestabstand zwischen zwei Untis-Abfragen. */
    public Duration timetableTtl() {
        return Duration.ofMinutes(Math.max(MIN_MINUTES, config.untis().cacheMinutes()));
    }

    public Duration masterDataTtl() {
        return Duration.ofHours(Math.max(1, config.untis().masterDataHours()));
    }

    public <T> Cached<T> get(Long userId, String key, Duration ttl, TypeReference<T> type, Supplier<T> loader) {
        Object lock = locks.computeIfAbsent(userId + ":" + key, k -> new Object());
        synchronized (lock) {
            Optional<UntisCacheEntry> existing = read(userId, key);
            Instant now = time.now();
            if (existing.isPresent() && existing.get().fetchedAt.plus(ttl).isAfter(now)) {
                return new Cached<>(deserialize(existing.get().payload, type), existing.get().fetchedAt, true, false);
            }
            try {
                T fresh = loader.get();
                write(userId, key, serialize(fresh), now);
                return new Cached<>(fresh, now, false, false);
            } catch (UntisException e) {
                if (existing.isPresent() && e.kind() == UntisException.Kind.UNAVAILABLE) {
                    LOG.warnf("Untis nicht erreichbar – liefere zwischengespeicherte Daten für %s", key);
                    return new Cached<>(deserialize(existing.get().payload, type), existing.get().fetchedAt, true, true);
                }
                throw e;
            }
        }
    }

    /** Zeitpunkt des letzten Abrufs für einen Schlüssel (für "Aktualisieren"-Logik). */
    public Optional<Instant> fetchedAt(Long userId, String key) {
        return read(userId, key).map(e -> e.fetchedAt);
    }

    /** Einen Eintrag verwerfen (z. B. nach einer Abgabe in Moodle). */
    public void evict(Long userId, String key) {
        QuarkusTransaction.requiringNew().run(() ->
                em.createQuery("delete from UntisCacheEntry e where e.userId = :u and e.cacheKey = :k")
                        .setParameter("u", userId).setParameter("k", key).executeUpdate());
    }

    public void evictMoodle(Long userId) {
        QuarkusTransaction.requiringNew().run(() ->
                em.createQuery("delete from UntisCacheEntry e where e.userId = :u and e.cacheKey like 'moodle:%'")
                        .setParameter("u", userId).executeUpdate());
    }

    public void evictUser(Long userId) {
        QuarkusTransaction.requiringNew().run(() ->
                em.createQuery("delete from UntisCacheEntry e where e.userId = :u").setParameter("u", userId).executeUpdate());
    }

    private Optional<UntisCacheEntry> read(Long userId, String key) {
        return QuarkusTransaction.requiringNew().call(() ->
                UntisCacheEntry.<UntisCacheEntry>find("userId = ?1 and cacheKey = ?2", userId, key).firstResultOptional()
                        .map(e -> {
                            em.detach(e);
                            return e;
                        }));
    }

    private void write(Long userId, String key, String payload, Instant fetchedAt) {
        QuarkusTransaction.requiringNew().run(() ->
                em.createNativeQuery("""
                                insert into untis_cache (user_id, cache_key, payload, fetched_at)
                                values (:u, :k, cast(:p as jsonb), :t)
                                on conflict (user_id, cache_key) do update
                                set payload = excluded.payload, fetched_at = excluded.fetched_at
                                """)
                        .setParameter("u", userId)
                        .setParameter("k", key)
                        .setParameter("p", payload)
                        .setParameter("t", fetchedAt)
                        .executeUpdate());
    }

    private String serialize(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private <T> T deserialize(String payload, TypeReference<T> type) {
        try {
            return json.readValue(payload, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cache-Eintrag unlesbar", e);
        }
    }
}
