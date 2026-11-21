package at.schoolhub.untis;

import at.schoolhub.untis.UntisModels.MasterData;
import at.schoolhub.untis.UntisModels.UntisLogin;
import at.schoolhub.untis.UntisModels.UntisPeriod;
import at.schoolhub.untis.UntisModels.UntisSession;

import java.time.LocalDate;
import java.util.List;

/**
 * Zugriff auf Untis. Zwei Implementierungen: {@code RealUntisGateway} (JSON-RPC) und
 * {@code MockUntisGateway} (Testdaten). Welche aktiv ist, entscheidet {@code UNTIS_MODE}.
 * <p>Jeder Aufruf meldet sich an, holt die Daten und meldet sich wieder ab – der
 * {@link UntisCache} sorgt dafür, dass das höchstens alle 15 Minuten passiert.</p>
 */
public interface UntisGateway {

    /** Prüft die Zugangsdaten und liefert die Person dahinter. */
    UntisSession authenticate(UntisLogin login);

    List<UntisPeriod> timetable(UntisLogin login, LocalDate from, LocalDate to);

    MasterData masterData(UntisLogin login);

    /**
     * Raumbelegung eines Tages: Raumkürzel → belegte Zeitraster-Einheiten (Startzeiten).
     * Wirft {@code NO_RIGHT}, wenn das Konto fremde Raumpläne nicht sehen darf.
     */
    java.util.Map<String, java.util.List<java.time.LocalTime>> roomUsage(UntisLogin login, LocalDate date);

    /** Abwesenheiten der angemeldeten Schülerin bzw. des Schülers. */
    List<UntisModels.UntisAbsence> absences(UntisLogin login, LocalDate from, LocalDate to);

    String sourceName();
}
