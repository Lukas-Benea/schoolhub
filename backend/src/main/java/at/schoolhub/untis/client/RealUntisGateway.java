package at.schoolhub.untis.client;

import at.schoolhub.common.AppConfig;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.untis.UntisException;
import at.schoolhub.untis.UntisGateway;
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
        return withSession(login, (client, session) ->
                client.getTimetable(session.personId(), session.personType(), from, to));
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
            return client.getAbsences(session.personId(), from, to);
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
            return client.getTimetable(el.id(), elementType, from, to);
        });
    }

    /** Raumpläne aller Räume eines Tages (eine Sitzung). Braucht in Untis das Recht, Raumpläne zu sehen. */
    @Override
    public java.util.Map<String, List<java.time.LocalTime>> roomUsage(UntisLogin login, LocalDate date) {
        return withSession(login, (client, session) -> {
            java.util.Map<String, List<java.time.LocalTime>> out = new java.util.TreeMap<>();
            List<Element> rooms = client.getRooms();
            if (rooms.size() > 200) rooms = rooms.subList(0, 200);
            for (Element r : rooms) {
                List<java.time.LocalTime> used = new java.util.ArrayList<>();
                for (UntisPeriod p : client.getTimetable(r.id(), 4, date, date)) {
                    if (!"cancelled".equalsIgnoreCase(p.code())) used.add(p.start());
                }
                out.put(r.name(), used);
            }
            return out;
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
