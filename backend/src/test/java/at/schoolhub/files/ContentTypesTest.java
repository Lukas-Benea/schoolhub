package at.schoolhub.files;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ContentTypesTest {

    @Test
    void detectsCommonTypes() {
        assertThat(ContentTypes.forName("Skript.PDF")).isEqualTo("application/pdf");
        assertThat(ContentTypes.forName("foto.jpeg")).isEqualTo("image/jpeg");
        assertThat(ContentTypes.forName("abgabe.zip")).isEqualTo("application/zip");
        assertThat(ContentTypes.forName("ohne-endung")).isEqualTo("application/octet-stream");
    }

    @Test
    void onlySafeTypesInline() {
        assertThat(ContentTypes.inline("application/pdf")).isTrue();
        assertThat(ContentTypes.inline("image/png")).isTrue();
        assertThat(ContentTypes.inline("image/svg+xml")).isFalse();
        assertThat(ContentTypes.inline("text/html")).isFalse();
        assertThat(ContentTypes.inline("application/zip")).isFalse();
    }

    @Test
    void cleansNames() {
        assertThat(ContentTypes.cleanName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(ContentTypes.cleanName("C:\\Users\\mia\\Übung 1.pdf")).isEqualTo("Übung 1.pdf");
        assertThat(ContentTypes.cleanName("..")).isEqualTo("datei");
        assertThat(ContentTypes.cleanName(null)).isEqualTo("datei");
        assertThat(ContentTypes.cleanName("a\u0000b\"c.txt")).isEqualTo("abc.txt");
    }
}
