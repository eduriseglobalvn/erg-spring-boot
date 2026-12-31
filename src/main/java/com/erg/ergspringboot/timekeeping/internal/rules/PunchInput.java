package com.erg.ergspringboot.timekeeping.internal.rules;

/** What the device reported for one punch; {@code reason} is the free-text note for an outside-zone punch. */
public record PunchInput(Double lat, Double lng, Double accuracyM, boolean mockReported, boolean remote, String reason) {

    /** What is out of range in a reading, in Vietnamese; null when nothing is. A value not sent is not judged here. */
    public static String outOfRange(Double lat, Double lng, Double accuracyM) {
        if (lat != null && !(Double.isFinite(lat) && Math.abs(lat) <= 90)) return "Vĩ độ không hợp lệ";
        if (lng != null && !(Double.isFinite(lng) && Math.abs(lng) <= 180)) return "Kinh độ không hợp lệ";
        if (accuracyM != null && !(Double.isFinite(accuracyM) && accuracyM >= 0)) return "Độ chính xác GPS không hợp lệ";
        return null;
    }
}
