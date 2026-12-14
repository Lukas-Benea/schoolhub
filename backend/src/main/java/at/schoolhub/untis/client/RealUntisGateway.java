package at.schoolhub.untis.client;

import at.schoolhub.common.AppConfig;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.untis.UntisException;
import at.schoolhub.untis.UntisGateway;
import at.schoolhub.untis.UntisModels.RoomPlan;
import at.schoolhub.untis.UntisModels.RoomInterval;
import at.schoolhub.untis.UntisModels.RoomSchedule;
import at.schoolhub.untis.UntisModels.Element;
import at.schoolhub.untis.UntisModels.LoginType;
import at.schoolhub.untis.UntisModels.MasterData;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.untis.UntisModels.UntisPeriod;
import at.schoolhub.untis.UntisModels.UntisSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

/** Echte WebUntis-Anbindung über JSON-RPC. Jede Abfrage: anmelden → abfragen → abmelden. */
@ApplicationScoped
public class RealUntisGateway implements UntisGateway {

    private static final Logger LOG = Logger.getLogger(RealUntisGateway.class);

    @Inject
    AppConfig config;
    @Inject
    ObjectMapper json;
    @Inject
    TimeProvider time;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Override
    public UntisSession authenticate(UntisLogin login) {
        return withSession(login, (client, session) -> {
            if (session.klasseId() == null || session.klasseName() != null) return session;
            // Klassenname auflösen (für Schülerkonten meist erlaubt)
            String klasse = optional(client::getKlassen, "getKlassen").stream()
                    .filter(k -> k.id() == session.klasseId()).map(Element::name).findFirst().orElse(null);
            return new UntisSession(session.sessionId(), session.personId(), session.personType(),
                    session.klasseId(), session.displayName(), klasse);
        });
    }

    @Override
    public List<UntisPeriod> timetable(UntisLogin login, LocalDate from, LocalDate to) {
        return withSession(login, (client, session) -> {
            List<UntisPeriod> out = new java.util.ArrayList<>();
            for (LocalDate[] r : ranges(client, from, to)) {
                out.addAll(client.getTimetable(session.personId(), session.personType(), r[0], r[1]));
            }
            return out;
        });
    }

    @Override
    public MasterData masterData(UntisLogin login) {
        return withSession(login, (client, session) -> new MasterData(
                client.getSubjects(),
                optional(client::getTeachers, "getTeachers"),
                optional(client::getRooms, "getRooms"),
                optional(client::getKlassen, "getKlassen"),
                optional(client::getTimegrid, "getTimegridUnits")));
    }

    @Override
    public List<at.schoolhub.untis.UntisModels.UntisAbsence> absences(UntisLogin login, LocalDate from, LocalDate to) {
        return withSession(login, (client, session) -> {
            if (session.personType() != at.schoolhub.untis.UntisModels.PERSON_STUDENT) return List.of();
            List<at.schoolhub.untis.UntisModels.UntisAbsence> out = new java.util.ArrayList<>();
            for (LocalDate[] r : ranges(client, from, to)) out.addAll(client.getAbsences(session.personId(), r[0], r[1]));
            return out;
        });
    }

    @Override
    public List<UntisPeriod> elementTimetable(UntisLogin login, int elementType, String name, LocalDate from, LocalDate to) {
        return withSession(login, (client, session) -> {
            List<Element> candidates = switch (elementType) {
                case ELEMENT_KLASSE -> client.getKlassen();
                case ELEMENT_TEACHER -> client.getTeachers();
                case ELEMENT_ROOM -> client.getRooms();
                default -> throw new IllegalArgumentException("Unbekannter Elementtyp " + elementType);
            };
            Element el = candidates.stream().filter(e -> e.name().equalsIgnoreCase(name)).findFirst()
                    .orElseThrow(() -> new at.schoolhub.untis.UntisException(at.schoolhub.untis.UntisException.Kind.PROTOCOL, null,
                            "„" + name + "“ gibt es in Untis nicht."));
            List<UntisPeriod> out = new java.util.ArrayList<>();
            for (LocalDate[] r : ranges(client, from, to)) out.addAll(client.getTimetable(el.id(), elementType, r[0], r[1]));
            return out;
        });
    }

    /** Raumpläne aller Räume eines Tages (eine Sitzung). Braucht in Untis das Recht, Raumpläne zu sehen. */
    @Override
    public RoomSchedule roomUsage(UntisLogin login, LocalDate date) {
        return withSession(login, (client, session) -> {
            var grid = optional(() -> client.getTimegrid(date), "getTimegridUnits");
            var plans = new java.util.ArrayList<RoomPlan>();
            for (Element room : client.getRooms()) {
                var intervals = new java.util.ArrayList<RoomInterval>();
                boolean known = plans.size() < 200;
                if (known) {
                    try {
                        for (UntisPeriod period : client.getTimetable(room.id(), ELEMENT_ROOM, date, date)) {
                            if ("cancelled".equalsIgnoreCase(period.code())) continue;
                            if (!date.equals(period.date()) || !period.start().isBefore(period.end())) {
                                known = false;
                                break;
                            }
                            // Ein umgelegter Termin kann im Plan des ursprünglichen Raums erscheinen.
                            if (period.rooms().stream().anyMatch(r -> java.util.Objects.equals(r.orgId(), room.id()))
                                    && period.rooms().stream().noneMatch(r -> r.id() == room.id())) continue;
                            intervals.add(new RoomInterval(period.start(), period.end()));
                        }
                    } catch (UntisException e) {
                        if (e.kind() != UntisException.Kind.NO_RIGHT && e.kind() != UntisException.Kind.PROTOCOL) throw e;
                        known = false;
                    } catch (java.time.DateTimeException e) {
                        known = false;
                    }
                }
                plans.add(new RoomPlan(room.name(), room.longName(), known, known ? intervals : List.of()));
            }
            return new RoomSchedule(grid, plans);
        });
    }

    @Override
    public String sourceName() {
        return "untis";
    }

    private <T> T withSession(UntisLogin login, SessionWork<T> work) {
        try (UntisJsonRpcClient client = new UntisJsonRpcClient(http, json, login.server(), login.school(),
                config.untis().clientName())) {
            UntisSession session = login.type() == LoginType.SECRET
                    ? client.authenticateWithSecret(login.username(), login.secret(), time.now())
                    : client.authenticate(login.username(), login.secret());
            return work.apply(client, session);
        }
    }

    /** Zeitraum an den Untis-Schuljahresgrenzen teilen; geht die Abfrage der Schuljahre nicht, unverändert. */
    private static List<LocalDate[]> ranges(UntisJsonRpcClient client, LocalDate from, LocalDate to) {
        try {
            return SchoolYearRanges.split(from, to, client.getSchoolyears());
        } catch (RuntimeException e) {
            LOG.debugf("getSchoolyears nicht verfügbar: %s", e.getMessage());
            return List.<LocalDate[]>of(new LocalDate[]{from, to});
        }
    }

    /** Schülerkonten dürfen manche Stammdaten nicht abrufen (-8509) – dann bleibt die Liste leer. */
    private static <T> List<T> optional(Supplier<List<T>> call, String method) {
        try {
            return call.get();
        } catch (UntisException e) {
            if (e.kind() == UntisException.Kind.NO_RIGHT) {
                LOG.debugf("%s nicht erlaubt – wird aus dem Stundenplan abgeleitet", method);
                return List.of();
            }
            throw e;
        }
    }

    @FunctionalInterface
    interface SessionWork<T> {
        T apply(UntisJsonRpcClient client, UntisSession session);
    }
}
