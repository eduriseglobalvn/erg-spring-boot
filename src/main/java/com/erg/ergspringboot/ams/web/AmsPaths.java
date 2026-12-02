package com.erg.ergspringboot.ams.web;

/** Route literals of the AMS API, spelled once. */
final class AmsPaths {

    static final String ROOT = "/api/v1/ams";
    /** Public, unauthenticated: SecurityConfig and OpenApiConfig list it as permitAll. */
    static final String PUBLIC_QR = "/api/v1/ams/public/qr";

    private AmsPaths() {}
}
