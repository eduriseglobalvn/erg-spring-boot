package com.erg.ergspringboot.platform.realtime;

/** Refuses a subscription; {@code code} reaches the client as {@code data.code}. */
public class RealtimeRejection extends RuntimeException {

    private final String code;

    public RealtimeRejection(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
