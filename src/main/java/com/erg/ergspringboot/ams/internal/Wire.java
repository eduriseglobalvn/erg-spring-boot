package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import java.util.List;

/** Parsing of the lower-snake wire spellings the portal sends; anything else is a 400 with a stable code. */
final class Wire {

    private Wire() {}

    static String of(String value, String... allowed) {
        String v = value == null ? null : value.trim();
        if (v != null && List.of(allowed).contains(v)) return v;
        throw AmsException.invalid("Giá trị không hợp lệ: " + value);
    }
}
