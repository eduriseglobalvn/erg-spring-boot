package com.erg.ergspringboot.ams.internal.drive;

import java.time.YearMonth;

/** Where AMS documents (minutes, contract scans) go: Google Drive, under {@code AMS/<yyyy>/<MM>}. */
public interface DriveFiles {

    /** Throws AMS_DRIVE_NOT_CONFIGURED (503) when no service account or root folder is set. */
    DriveFile upload(String name, String mimeType, byte[] bytes, YearMonth folder);

    /** True when uploads can be attempted; callers check before changing anything else. */
    boolean configured();

    record DriveFile(String id, String webViewLink) {}
}
