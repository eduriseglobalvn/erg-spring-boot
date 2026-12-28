package com.erg.ergspringboot.timekeeping.web;

/** Route literals of the timekeeping API, spelled once (the photo file path lives on LocalPrivateObjectStorage). */
final class TimekeepingPaths {

    static final String ME = "/api/v1/timekeeping/me";
    static final String REQUESTS = "/api/v1/timekeeping/requests";
    static final String ADMIN = "/api/v1/timekeeping/admin";
    static final String APPROVALS = "/api/v1/timekeeping/approvals";
    static final String ME_TEACHING = ME + "/teaching";
    static final String ADMIN_TEACHING = ADMIN + "/teaching";

    /** Under {@link #ADMIN}. */
    static final String PERSON_DAY = "/people/{userId}/days/{date}";
    static final String PERSON_DAY_CORRECTION = PERSON_DAY + "/correct";
    static final String HOLIDAYS = "/holidays";
    static final String HOLIDAY_BY_ID = "/holidays/{id}";
    static final String HOLIDAY_IMPORT_PREVIEW = "/holidays/import-preview";
    static final String HOLIDAY_IMPORT = "/holidays/import";
    static final String SATURDAY_MODES = "/saturday-modes";
    static final String SATURDAY_MODE_BY_DATE = "/saturday-modes/{date}";

    private TimekeepingPaths() {}
}
