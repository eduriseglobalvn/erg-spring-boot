package com.erg.ergspringboot.platform.security;

/**
 * "Vào hộ tài khoản": a system administrator working inside someone else's account. The session belongs to that
 * account, and its device id names the administrator, so every request of it can be traced back to them.
 */
public final class EnteredSession {

    /** Device id of such a session: this prefix, then the administrator's user id. */
    public static final String DEVICE_PREFIX = "staff-enter:";
    /** Principal attribute: the administrator's user id. */
    public static final String BY = "enteredBy";
    /** Principal attribute: the administrator's name as it was when they entered. */
    public static final String BY_NAME = "enteredByName";

    private EnteredSession() {
    }

    /** The administrator's user id when {@code deviceId} is of an entered session, else null. */
    public static String administratorOf(String deviceId) {
        return deviceId != null && deviceId.startsWith(DEVICE_PREFIX) && deviceId.length() > DEVICE_PREFIX.length()
                ? deviceId.substring(DEVICE_PREFIX.length()) : null;
    }

    /** The administrator's user id when {@code principal} is working inside someone else's account, else null. */
    public static String by(ErgPrincipal principal) {
        Object value = principal == null || principal.attributes() == null ? null : principal.attributes().get(BY);
        return value instanceof String text && !text.isBlank() ? text : null;
    }

    public static String byName(ErgPrincipal principal) {
        Object value = principal == null || principal.attributes() == null ? null : principal.attributes().get(BY_NAME);
        return value instanceof String text && !text.isBlank() ? text : null;
    }
}
