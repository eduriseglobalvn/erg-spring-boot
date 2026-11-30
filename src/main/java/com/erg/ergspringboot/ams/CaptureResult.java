package com.erg.ergspringboot.ams;

/** Stored and sent as the lower-case {@link #wire()} form the portal uses. */
public enum CaptureResult {
    MATCH, FILLED, NO_SERIAL, MISMATCH, UNKNOWN, PENDING;

    public String wire() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Parses the wire form; anything else is a 400 with a stable code. */
    public static CaptureResult parse(String value) {
        if (value != null) {
            for (CaptureResult candidate : values()) {
                if (candidate.wire().equals(value.trim())) return candidate;
            }
        }
        throw AmsException.invalid("Giá trị không hợp lệ: " + value);
    }
}
