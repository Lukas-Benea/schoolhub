package at.schoolhub.course;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Echte Kursnamen aus dem Moodle der HTL Leonding (4BHITM, Schuljahr 2026/27). */
class SchoolYearTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "4BHITM 26/27 MedT-FI Baar/Riepler | 2026",
            "AM 1BHITM Reichinger/Rumetshofer 2324 | 2023",
            "AM 2BHITM Rumetshofer 2425 | 2024",
            "AM 3BHITM Rumetshofer 2025/26 | 2025",
            "AM 4BHITM Rumetshofer 2026/27 | 2026",
            "CPRRAS 2BHITM Frey 2425 | 2024",
            "D 4. Klasse Kaufmann | 2026",
            "Englisch 4BHITM 26/27 | 2026",
            "GW 4BHITM Nitsch 2627 | 2026",
            "INSY 3BHITM Aistleitner 2526 | 2025",
            "MEDPR_1BHITM_Fotografie_Engleitner_23/24 | 2023",
            "MEDT_Print u. Design_4BHITM_Engleitner_26/27 | 2026",
            "NWT 2BHITM Baumann/Brückner 2425 | 2024",
            "SEW 1BHITM Aistleitner 2324 | 2023",
            "SYT_Praxis_Keck_1BHITM_2023/24 | 2023",
            "SYTEL 3BHITM Rumetshofer 2025/26 | 2025",
            "AUDIOX_2BHITM_24/25 MedPr-AUDIOBAAR | 2024",
            "Programmieren 3BHITM | 2025",
    })
    void readsSchoolYearFromCourseName(String name, int expected) {
        assertThat(SchoolYear.fromCourseName(name, 2026, 4)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"Lernplattform Hilfe", "Bibliothek 2026", "Schulprojekt 5AHITM"})
    void unknownStaysNull(String name) {
        assertThat(SchoolYear.fromCourseName(name, 2026, 4)).isNull();
    }
}
