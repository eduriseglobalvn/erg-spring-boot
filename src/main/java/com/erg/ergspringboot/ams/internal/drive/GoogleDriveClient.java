package com.erg.ergspringboot.ams.internal.drive;

import com.erg.ergspringboot.ams.AmsException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Drive REST v3 over {@link HttpClient}, no Google library. Files land in a Shared Drive folder
 * {@code <root>/AMS/<yyyy>/<MM>} (created on demand, ids cached). Logs carry status codes only, never file names or tokens.
 */
@Component
public class GoogleDriveClient implements DriveFiles {

    private static final Logger log = LoggerFactory.getLogger(GoogleDriveClient.class);
    private static final String FOLDER = "application/vnd.google-apps.folder";

    private final String rootFolderId;
    private final String serviceAccountPath;
    private final String apiBase;
    private final HttpClient http;
    private final ObjectMapper json;
    private final DriveTokenProvider tokens;
    private final Map<String, String> folderIds = new ConcurrentHashMap<>();

    @Autowired
    GoogleDriveClient(@Value("${erg.ams.drive.service-account-path:}") String serviceAccountPath,
            @Value("${erg.ams.drive.root-folder-id:}") String rootFolderId,
            @Value("${erg.ams.drive.api-base:https://www.googleapis.com}") String apiBase) {
        this(serviceAccountPath, rootFolderId, apiBase,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    }

    GoogleDriveClient(String serviceAccountPath, String rootFolderId, String apiBase, HttpClient http) {
        this.serviceAccountPath = serviceAccountPath == null ? "" : serviceAccountPath.trim();
        this.rootFolderId = rootFolderId == null ? "" : rootFolderId.trim();
        this.apiBase = apiBase.endsWith("/") ? apiBase.substring(0, apiBase.length() - 1) : apiBase;
        this.http = http;
        this.json = JsonMapper.builder().build();
        this.tokens = new DriveTokenProvider(this.serviceAccountPath, http, json);
    }

    @Override
    public boolean configured() {
        return !serviceAccountPath.isEmpty() && !rootFolderId.isEmpty();
    }

    @Override
    public DriveFile upload(String name, String mimeType, byte[] bytes, YearMonth month) {
        if (!configured()) {
            throw new AmsException(HttpStatus.SERVICE_UNAVAILABLE, "AMS_DRIVE_NOT_CONFIGURED",
                    "Chưa cấu hình Google Drive để lưu tài liệu");
        }
        try {
            String bearer = tokens.token();
            String parent = folder(bearer, month);
            String metadata = json.writeValueAsString(Map.of("name", name, "parents", List.of(parent)));
            String boundary = "ams" + UUID.randomUUID().toString().replace("-", "");
            ByteArrayOutputStream body = new ByteArrayOutputStream(bytes.length + 512);
            body.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + metadata
                    + "\r\n--" + boundary + "\r\nContent-Type: " + mimeType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(bytes);
            body.write(("\r\n--" + boundary + "--").getBytes(StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiBase
                            + "/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true&fields=id,webViewLink"))
                    .timeout(Duration.ofSeconds(60)).header("Authorization", "Bearer " + bearer)
                    .header("Content-Type", "multipart/related; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
            JsonNode created = send(request);
            String id = created.path("id").asText(null);
            if (id == null) throw new IOException("Drive upload answered without an id");
            return new DriveFile(id, created.path("webViewLink").asText(null));
        } catch (IOException | GeneralSecurityException failure) {
            throw failed(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw failed(interrupted);
        }
    }

    private String folder(String bearer, YearMonth month) throws IOException, InterruptedException {
        String parent = rootFolderId;
        for (String name : new String[] {"AMS", "%04d".formatted(month.getYear()), "%02d".formatted(month.getMonthValue())}) {
            String key = parent + "/" + name;
            String known = folderIds.get(key);
            if (known == null) {
                known = findFolder(bearer, parent, name);
                if (known == null) known = createFolder(bearer, parent, name);
                folderIds.put(key, known);
            }
            parent = known;
        }
        return parent;
    }

    private String findFolder(String bearer, String parent, String name) throws IOException, InterruptedException {
        String q = "name='" + name + "' and '" + parent.replace("'", "") + "' in parents and mimeType='" + FOLDER
                + "' and trashed=false";
        URI uri = URI.create(apiBase + "/drive/v3/files?supportsAllDrives=true&includeItemsFromAllDrives=true"
                + "&fields=files(id)&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8));
        JsonNode files = send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + bearer).GET().build()).path("files");
        return files.isArray() && !files.isEmpty() ? files.get(0).path("id").asText(null) : null;
    }

    private String createFolder(String bearer, String parent, String name) throws IOException, InterruptedException {
        String body = json.writeValueAsString(Map.of("name", name, "mimeType", FOLDER, "parents", List.of(parent)));
        JsonNode created = send(HttpRequest.newBuilder(URI.create(apiBase + "/drive/v3/files?supportsAllDrives=true&fields=id"))
                .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + bearer)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build());
        String id = created.path("id").asText(null);
        if (id == null) throw new IOException("Drive folder answered without an id");
        return id;
    }

    private JsonNode send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() / 100 != 2) throw new IOException("Drive answered HTTP " + response.statusCode());
        return json.readTree(response.body());
    }

    private static AmsException failed(Exception cause) {
        log.warn("AMS Drive call failed: {}", cause.getMessage());
        return new AmsException(HttpStatus.BAD_GATEWAY, "AMS_DRIVE_FAILED", "Không lưu được tài liệu lên Google Drive");
    }
}
