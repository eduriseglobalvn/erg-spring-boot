package com.erg.ergspringboot.ams;

/** Stored and sent as the lower-case {@link #wire()} form the portal uses. */
public enum AssetOwnership {
    UNASSIGNED, PARTNERSHIP, RENTAL, SOLD;

    public String wire() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Parses the wire form; anything else is a 400 with a stable code. */
    public static AssetOwnership parse(String value) {
        if (value != null) {
            for (AssetOwnership candidate : values()) {
                if (candidate.wire().equals(value.trim())) return candidate;
            }
        }
        throw AmsException.invalid("Giá trị không hợp lệ: " + value);
    }
}
