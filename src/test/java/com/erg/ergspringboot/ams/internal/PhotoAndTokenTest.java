package com.erg.ergspringboot.ams.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.persistence.AmsAssetRepository;
import com.erg.ergspringboot.ams.persistence.AmsPhotoRepository;
import com.erg.ergspringboot.platform.storage.PrivateObjectStorage;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PhotoAndTokenTest {

    private final PhotoService photos = new PhotoService(mock(PrivateObjectStorage.class), mock(AmsPhotoRepository.class),
            mock(AmsAssetRepository.class), mock(ActivityLog.class), Clock.fixed(Instant.parse("2026-11-30T01:00:00Z"), ZoneOffset.UTC));

    private static byte[] padded(int... head) {
        byte[] bytes = new byte[32];
        for (int i = 0; i < head.length; i++) bytes[i] = (byte) head[i];
        return bytes;
    }

    @Test
    void keyFollowsTheTenantYearMonthUuidLayoutAndTheMagicBytes() {
        assertThat(photos.keyFor("erg", padded(0xFF, 0xD8, 0xFF, 0xE0))).matches("ams/erg/2026/11/[0-9a-f-]{36}\\.jpg");
        assertThat(photos.keyFor("erg", padded(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A))).endsWith(".png");
        byte[] webp = padded('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P');
        assertThat(photos.keyFor("erg", webp)).endsWith(".webp");
    }

    @Test
    void refusesOtherTypesEmptyAndOversizedFiles() {
        assertThatThrownBy(() -> photos.keyFor("erg", padded('G', 'I', 'F', '8'))).isInstanceOf(AmsException.class);
        assertThatThrownBy(() -> photos.keyFor("erg", new byte[0])).isInstanceOf(AmsException.class);
        byte[] big = new byte[PhotoService.MAX_BYTES + 1];
        big[0] = (byte) 0xFF;
        big[1] = (byte) 0xD8;
        big[2] = (byte) 0xFF;
        assertThatThrownBy(() -> photos.keyFor("erg", big)).isInstanceOf(AmsException.class);
    }

    @Test
    void tenantMustBeSafeInAKey() {
        assertThatThrownBy(() -> photos.keyFor("../x", padded(0xFF, 0xD8, 0xFF))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void qrTokensAreLongUrlSafeAndUnique() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            String token = QrTokens.next();
            assertThat(QrTokens.looksLikeToken(token)).isTrue();
            assertThat(seen.add(token)).isTrue();
        }
        assertThat(QrTokens.looksLikeToken("ERG-PC-0301")).isFalse();
        assertThat(QrTokens.looksLikeToken(null)).isFalse();
    }
}
