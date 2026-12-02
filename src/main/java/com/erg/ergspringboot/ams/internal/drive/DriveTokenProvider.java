package com.erg.ergspringboot.ams.internal.drive;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Service-account JWT bearer flow for the Drive scope; the token is cached until a minute before it expires. */
final class DriveTokenProvider {

    static final String SCOPE = "https://www.googleapis.com/auth/drive";
    private static final String DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token";

    private final String serviceAccountPath;
    private final HttpClient http;
    private final ObjectMapper json;
    private volatile Cached cached;

    DriveTokenProvider(String serviceAccountPath, HttpClient http, ObjectMapper json) {
        this.serviceAccountPath = serviceAccountPath;
        this.http = http;
        this.json = json;
    }

    String token() throws IOException, InterruptedException, GeneralSecurityException {
        Cached current = cached;
        if (current != null && current.expiresAt.isAfter(Instant.now().plusSeconds(60))) return current.value;
        JsonNode account = json.readTree(Files.readAllBytes(Path.of(serviceAccountPath)));
        String email = text(account, "client_email");
        String key = text(account, "private_key");
        String tokenUri = text(account, "token_uri") == null ? DEFAULT_TOKEN_URI : text(account, "token_uri");
        if (email == null || key == null) throw new IOException("Service account file lacks client_email or private_key");
        Instant now = Instant.now();
        String form = "grant_type=" + enc("urn:ietf:params:oauth:grant-type:jwt-bearer") + "&assertion="
                + enc(jwt(email, key, tokenUri, now));
        HttpRequest request = HttpRequest.newBuilder(URI.create(tokenUri)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() / 100 != 2) throw new IOException("Drive token request failed: HTTP " + response.statusCode());
        JsonNode body = json.readTree(response.body());
        String value = text(body, "access_token");
        if (value == null) throw new IOException("Drive token response has no access_token");
        long ttl = body.path("expires_in").asLong(3600);
        cached = new Cached(value, now.plusSeconds(Math.max(60, ttl)));
        return value;
    }

    private static String jwt(String email, String privateKeyPem, String audience, Instant now)
            throws GeneralSecurityException {
        String header = b64("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String claims = "{\"iss\":\"" + esc(email) + "\",\"scope\":\"" + SCOPE + "\",\"aud\":\"" + esc(audience)
                + "\",\"iat\":" + now.getEpochSecond() + ",\"exp\":" + now.plusSeconds(3600).getEpochSecond() + "}";
        String input = header + "." + b64(claims.getBytes(StandardCharsets.UTF_8));
        byte[] der = Base64.getDecoder().decode(privateKeyPem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "").replaceAll("\\s", ""));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der)));
        signature.update(input.getBytes(StandardCharsets.UTF_8));
        return input + "." + b64(signature.sign());
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || value.asText().isBlank() ? null : value.asText();
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String b64(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static String esc(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private record Cached(String value, Instant expiresAt) {}
}
