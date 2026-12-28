package com.erg.ergspringboot.common.dto.auth;

/** What the client says about itself. Free text from the browser, so it is cut to the varchar(255) columns that store it. */
public record AuthClientContext(
        String ipAddress,
        String userAgent,
        String deviceId,
        String deviceName,
        String deviceFingerprint
) {
    private static final int MAX_LENGTH = 255;

    public AuthClientContext {
        userAgent = fit(userAgent);
        deviceId = fit(deviceId);
        deviceName = fit(deviceName);
        deviceFingerprint = fit(deviceFingerprint);
    }

    /** In-app browsers (Facebook on an iPad) send agents past 255 characters, which refused the login with a 409. */
    public static String fit(String value) {
        return value == null || value.length() <= MAX_LENGTH ? value : value.substring(0, MAX_LENGTH);
    }
}
