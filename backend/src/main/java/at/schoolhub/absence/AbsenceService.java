package at.schoolhub.absence;

import at.schoolhub.absence.AbsenceDtos.AbsenceDto;
import at.schoolhub.absence.AbsenceDtos.AbsenceResponse;
import at.schoolhub.absence.AbsenceDtos.Summary;
import at.schoolhub.common.TimeProvider;
import at.schoolhub.untis.UntisCache;
import at.schoolhub.untis.UntisCredentialService;
import at.schoolhub.untis.UntisGatewaySelector;
import at.schoolhub.untis.UntisModels.UntisAbsence;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.user.AppUser;
import at.schoolhub.user.Role;
import at.schoolhub.user.UserSettings;
import com.fasterxml.jackson.core.type.TypeReference;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Abwesenheiten aus Untis (über den 15-Minuten-Cache) plus Entschuldigungsfristen. */
@ApplicationScoped
public class AbsenceService {

    private static final TypeReference<List<UntisAbsence>> LIST = new TypeReference<>() {
    };

    @Inject
    UntisGatewaySelector untis;
    @Inject
    UntisCache cache;
    @Inject
    UntisCredentialService credentials;
    @Inject
    TimeProvider time;

    /** Beginn des Schuljahres (1. September) zum angegebenen Tag. */
    public static LocalDate schoolYearStart(LocalDate day) {
        int year = day.getMonthValue() >= Month.SEPTEMBER.getValue() ? day.getYear() : day.getYear() - 1;
        return LocalDate.of(year, Month.SEPTEMBER, 1);
    }

    public AbsenceResponse list(AppUser me) {
        LocalDate today = time.today();
        LocalDate from = schoolYearStart(today);
        int deadlineDays = QuarkusTransaction.requiringNew().call(() -> UserSettings.forUser(me.id).excuseDeadlineDays);
        if (me.role != Role.SCHUELER) {
            return new AbsenceResponse(false, "Abwesenheiten gibt es für Schülerkonten.", from, today, deadlineDays,
                    List.of(), new Summary(0, 0, 0, 0, 0, 0), null, false);
        }
        if (!QuarkusTransaction.requiringNew().call(() -> credentials.exists(me.id))) {
            return new AbsenceResponse(false, "Dieses Konto ist nicht mit Untis verbunden.", from, today, deadlineDays,
                    List.of(), new Summary(0, 0, 0, 0, 0, 0), null, false);
        }
        UntisLogin login = credentials.load(me.id);
        UntisCache.Cached<List<UntisAbsence>> raw = cache.get(me.id, "absences:" + from, cache.timetableTtl(), LIST,
                () -> untis.get().absences(login, from, today.plusDays(30)));
        Map<Long, Instant> handedIn = QuarkusTransaction.requiringNew().call(() -> HandedIn.of(me.id));

        List<AbsenceDto> list = raw.value().stream()
                .map(a -> toDto(a, handedIn.get(a.id()), deadlineDays, today))
                .sorted(Comparator.comparing(AbsenceDto::startDate).reversed())
                .toList();
        Summary summary = new Summary(list.size(),
                count(list, ExcuseRules.State.OPEN), count(list, ExcuseRules.State.OVERDUE),
                count(list, ExcuseRules.State.EXCUSED), count(list, ExcuseRules.State.HANDED_IN),
                list.stream().mapToInt(AbsenceDto::schoolDays).sum());
        return new AbsenceResponse(true, null, from, today, deadlineDays, list, summary, raw.fetchedAt(), raw.stale());
    }

    /** Nur offene und überfällige – für die Startseite. */
    public List<AbsenceDto> reminders(AppUser me) {
        if (me.role != Role.SCHUELER) return List.of();
        return list(me).absences().stream()
                .filter(a -> a.state().equals("OPEN") || a.state().equals("OVERDUE"))
                .sorted(Comparator.comparing(AbsenceDto::deadline))
                .toList();
    }

    static AbsenceDto toDto(UntisAbsence a, Instant handedInAt, int deadlineDays, LocalDate today) {
        LocalDate ret = ExcuseRules.returnDate(a.startDate(), a.endDate(), a.endTime());
        LocalDate deadline = ExcuseRules.deadline(ret, deadlineDays);
        ExcuseRules.State state = ExcuseRules.state(a.excused(), handedInAt != null, ret, deadline, today);
        boolean fullDays = !(a.startDate().equals(a.endDate()) && a.endTime() != null
                && a.startTime() != null && a.endTime().isBefore(LocalTime.of(13, 0)));
        return new AbsenceDto(a.id(), a.startDate(), a.endDate(), a.startTime(), a.endTime(), fullDays,
                schoolDays(a.startDate(), a.endDate()), a.reason(), a.text(), a.excused(), a.excuseStatus(), ret, deadline,
                ExcuseRules.daysLeft(deadline, today), state.name(), handedInAt);
    }

    static int schoolDays(LocalDate from, LocalDate to) {
        int n = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) n++;
        }
        return n;
    }

    private static int count(List<AbsenceDto> list, ExcuseRules.State s) {
        return (int) list.stream().filter(a -> a.state().equals(s.name())).count();
    }
}
