package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.CaptureResult;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decides what a machine reported by the room scan is, against the assets booked into that room. */
final class CaptureMatcher {

    /** {@code asset} is the booked asset the row resolved to (null when none); {@code fill} says to copy serial/UUID in. */
    record Outcome(CaptureResult result, AmsAsset asset, boolean fill) {}

    private static final Pattern TRAILING_NUMBER = Pattern.compile("(\\d+)\\D*$");

    private CaptureMatcher() {}

    /** Seat from the host name when the agent did not send it (PM1-22 is seat 22). */
    static Integer seatOf(String hostName, Integer sent) {
        if (sent != null) return sent;
        Matcher m = hostName == null ? null : TRAILING_NUMBER.matcher(hostName);
        return m != null && m.find() && m.group(1).length() <= 4 ? Integer.valueOf(m.group(1)) : null;
    }

    /**
     * Serial first, then board UUID, then the seat. {@code serialTakenElsewhere} is true when the reported serial is
     * already booked on an asset outside this room, which makes filling it in impossible.
     */
    static Outcome match(String serial, String boardUuid, Integer seat, List<AmsAsset> roomAssets, boolean serialTakenElsewhere) {
        boolean hasSerial = serial != null && !serial.isBlank();
        Optional<AmsAsset> byKey = find(roomAssets, a -> hasSerial && serial.equalsIgnoreCase(a.getSerial()));
        if (byKey.isEmpty()) {
            byKey = find(roomAssets, a -> boardUuid != null && boardUuid.equalsIgnoreCase(a.getBoardUuid()));
        }
        if (byKey.isPresent()) {
            AmsAsset asset = byKey.get();
            if (!hasSerial) return new Outcome(CaptureResult.NO_SERIAL, asset, false);
            if (asset.getSerial() == null) {
                return serialTakenElsewhere ? new Outcome(CaptureResult.MISMATCH, null, false)
                        : new Outcome(CaptureResult.FILLED, asset, true);
            }
            // a UUID hit whose booked serial differs is a swapped board or a wrong record, not a match
            if (!serial.equalsIgnoreCase(asset.getSerial())) return new Outcome(CaptureResult.MISMATCH, null, false);
            return new Outcome(CaptureResult.MATCH, asset, false);
        }
        Optional<AmsAsset> bySeat = seat == null ? Optional.empty() : find(roomAssets, a -> seat.equals(a.getSeatNo()));
        if (bySeat.isEmpty()) return new Outcome(CaptureResult.UNKNOWN, null, false);
        AmsAsset asset = bySeat.get();
        if (!hasSerial) return new Outcome(CaptureResult.NO_SERIAL, asset, false);
        if (asset.getSerial() != null) return new Outcome(CaptureResult.MISMATCH, null, false);
        return serialTakenElsewhere ? new Outcome(CaptureResult.MISMATCH, null, false)
                : new Outcome(CaptureResult.FILLED, asset, true);
    }

    private static Optional<AmsAsset> find(List<AmsAsset> list, Predicate<AmsAsset> test) {
        return list.stream().filter(test).findFirst();
    }
}
