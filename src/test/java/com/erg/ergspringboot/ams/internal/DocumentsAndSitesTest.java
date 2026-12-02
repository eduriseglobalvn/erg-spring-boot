package com.erg.ergspringboot.ams.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentsAndSitesTest {

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) out[i] = (byte) values[i];
        return out;
    }

    @Test
    void documentTypeComesFromTheBytes() {
        assertThat(Documents.check("%PDF-1.7".getBytes()).extension()).isEqualTo("pdf");
        assertThat(Documents.check(bytes(0xFF, 0xD8, 0xFF, 0xE0)).mime()).isEqualTo("image/jpeg");
        assertThat(Documents.check(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)).extension()).isEqualTo("png");
        assertThatThrownBy(() -> Documents.check("<html>".getBytes())).isInstanceOf(AmsException.class);
        assertThatThrownBy(() -> Documents.check(new byte[0])).isInstanceOf(AmsException.class);
        assertThatThrownBy(() -> Documents.check(new byte[Documents.MAX_BYTES + 1])).isInstanceOf(AmsException.class);
        assertThatThrownBy(() -> Documents.requirePdf(bytes(0xFF, 0xD8, 0xFF))).isInstanceOf(AmsException.class);
    }

    private static AmsAsset asset(String label) {
        AmsAsset a = new AmsAsset();
        a.setLabelState(label);
        return a;
    }

    @Test
    void onboardStateFollowsLabelProgress() {
        assertThat(SiteService.onboardState(List.of())).isEqualTo("not_started");
        assertThat(SiteService.onboardState(List.of(asset("none"), asset("none")))).isEqualTo("in_book");
        assertThat(SiteService.onboardState(List.of(asset("paired"), asset("none")))).isEqualTo("labelling");
        assertThat(SiteService.onboardState(List.of(asset("printed")))).isEqualTo("labelling");
        assertThat(SiteService.onboardState(List.of(asset("paired"), asset("paired")))).isEqualTo("reconciled");
    }

    @Test
    void wireParsingRejectsUnknownSpellings() {
        assertThat(Wire.of(" low ", "low", "high")).isEqualTo("low");
        assertThatThrownBy(() -> Wire.of("LOW", "low", "high")).isInstanceOf(AmsException.class);
        assertThatThrownBy(() -> Wire.of(null, "low")).isInstanceOf(AmsException.class);
    }
}
