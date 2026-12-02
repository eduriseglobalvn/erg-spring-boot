package com.erg.ergspringboot.ams.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.ams.CaptureResult;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaptureMatcherTest {

    private static AmsAsset asset(String code, String serial, String uuid, Integer seat) {
        AmsAsset a = new AmsAsset();
        a.setId(code);
        a.setCode(code);
        a.setSerial(serial);
        a.setBoardUuid(uuid);
        a.setSeatNo(seat);
        return a;
    }

    private final List<AmsAsset> room = List.of(
            asset("A1", "SN1", "U1", 1), asset("A2", null, "U2", 2), asset("A3", "SN3", null, 3), asset("A4", null, null, 4));

    @Test
    void sameSerialIsAMatch() {
        var out = CaptureMatcher.match("sn1", null, 1, room, false);
        assertThat(out.result()).isEqualTo(CaptureResult.MATCH);
        assertThat(out.asset().getCode()).isEqualTo("A1");
        assertThat(out.fill()).isFalse();
    }

    @Test
    void boardUuidFindsTheAssetAndAMissingSerialIsFilledIn() {
        var out = CaptureMatcher.match("SN2", "u2", 9, room, false);
        assertThat(out.result()).isEqualTo(CaptureResult.FILLED);
        assertThat(out.asset().getCode()).isEqualTo("A2");
        assertThat(out.fill()).isTrue();
    }

    @Test
    void aMachineWithoutASerialIsFlagged() {
        var out = CaptureMatcher.match(null, "U1", 1, room, false);
        assertThat(out.result()).isEqualTo(CaptureResult.NO_SERIAL);
        assertThat(out.asset().getCode()).isEqualTo("A1");
    }

    @Test
    void theSeatFillsABlankAssetButADifferentSerialIsAMismatch() {
        assertThat(CaptureMatcher.match("SN4", null, 4, room, false).result()).isEqualTo(CaptureResult.FILLED);
        var clash = CaptureMatcher.match("OTHER", null, 3, room, false);
        assertThat(clash.result()).isEqualTo(CaptureResult.MISMATCH);
        assertThat(clash.asset()).isNull();
    }

    @Test
    void aBoardUuidHitWithADifferentBookedSerialIsAMismatch() {
        var out = CaptureMatcher.match("OTHER", "U1", 1, room, false);
        assertThat(out.result()).isEqualTo(CaptureResult.MISMATCH);
        assertThat(out.asset()).isNull();
    }

    @Test
    void aSerialBookedOutsideTheRoomIsNeverFilledIn() {
        assertThat(CaptureMatcher.match("SN4", null, 4, room, true).result()).isEqualTo(CaptureResult.MISMATCH);
    }

    @Test
    void nothingKnownIsUnknown() {
        assertThat(CaptureMatcher.match("ZZZ", "NOPE", 30, room, false).result()).isEqualTo(CaptureResult.UNKNOWN);
    }

    @Test
    void seatComesFromTheHostNameUnlessSent() {
        assertThat(CaptureMatcher.seatOf("PM1-22", null)).isEqualTo(22);
        assertThat(CaptureMatcher.seatOf("PM1-22", 5)).isEqualTo(5);
        assertThat(CaptureMatcher.seatOf("laptop", null)).isNull();
    }

    @Test
    void sessionCodeUsesRoomInitials() {
        assertThat(CaptureService.initials("Phòng máy 1")).isEqualTo("PM1");
        assertThat(CaptureService.initials("Đa năng")).isEqualTo("DN");
        assertThat(CaptureService.initials(null)).isEqualTo("PM");
    }
}
