package com.erg.ergspringboot.ams.internal.drive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.internal.drive.DriveFiles.DriveFile;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Drive client against a stub HTTP server standing in for Google (token endpoint and Drive v3). No real calls. */
class GoogleDriveClientTest {

    @TempDir Path dir;

    private HttpServer server;
    private String base;
    private Path account;
    private final List<String> calls = new ArrayList<>();
    private final AtomicInteger tokenCalls = new AtomicInteger();
    private volatile String assertionScope;
    private volatile String uploadQuery;
    private volatile String uploadBody;
    private volatile boolean folderExists;
    private volatile int uploadStatus = 200;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/token", ex -> {
            tokenCalls.incrementAndGet();
            String form = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String jwt = form.substring(form.indexOf("assertion=") + 10);
            String claims = new String(Base64.getUrlDecoder().decode(jwt.split("\\.")[1]), StandardCharsets.UTF_8);
            assertionScope = claims;
            reply(ex, 200, "{\"access_token\":\"stub-token\",\"expires_in\":3600}");
        });
        server.createContext("/drive/v3/files", ex -> {
            assertThat(ex.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer stub-token");
            if ("GET".equals(ex.getRequestMethod())) {
                calls.add("find");
                reply(ex, 200, folderExists ? "{\"files\":[{\"id\":\"existing\"}]}" : "{\"files\":[]}");
            } else {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                calls.add("create " + body.replaceAll(".*\"name\":\"([^\"]+)\".*", "$1") + " " + ex.getRequestURI().getQuery());
                reply(ex, 200, "{\"id\":\"folder-" + calls.size() + "\"}");
            }
        });
        server.createContext("/upload/drive/v3/files", ex -> {
            uploadQuery = ex.getRequestURI().getQuery();
            uploadBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
            reply(ex, uploadStatus, uploadStatus == 200 ? "{\"id\":\"file-1\",\"webViewLink\":\"https://drive.example/file-1\"}" : "{}");
        });
        server.start();

        var pair = KeyPairGenerator.getInstance("RSA");
        pair.initialize(2048);
        String label = "PRIVATE KEY"; // split so secret scanners do not read the PEM frame as a leaked key
        String pem = "-----BEGIN " + label + "-----\n" + Base64.getMimeEncoder(64, "\n".getBytes())
                .encodeToString(pair.generateKeyPair().getPrivate().getEncoded()) + "\n-----END " + label + "-----\n";
        account = dir.resolve("sa.json");
        Files.writeString(account, "{\"client_email\":\"ams@test.iam\",\"token_uri\":\"" + base + "/token\",\"private_key\":\""
                + pem.replace("\n", "\\n") + "\"}");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private GoogleDriveClient client() {
        return new GoogleDriveClient(account.toString(), "root-folder", base, HttpClient.newHttpClient());
    }

    @Test
    void createsTheMonthFoldersThenUploadsWithSharedDriveSupportAndReusesThem() {
        GoogleDriveClient drive = client();
        byte[] pdf = "%PDF-1.4 body".getBytes(StandardCharsets.UTF_8);

        DriveFile file = drive.upload("BB-2026-001.pdf", "application/pdf", pdf, YearMonth.of(2026, 11));

        assertThat(file.id()).isEqualTo("file-1");
        assertThat(file.webViewLink()).isEqualTo("https://drive.example/file-1");
        assertThat(calls).containsExactly("find", "create AMS supportsAllDrives=true&fields=id", "find",
                "create 2026 supportsAllDrives=true&fields=id", "find", "create 11 supportsAllDrives=true&fields=id");
        assertThat(uploadQuery).contains("uploadType=multipart").contains("supportsAllDrives=true");
        assertThat(uploadBody).contains("\"name\":\"BB-2026-001.pdf\"").contains("\"parents\":[\"folder-6\"]")
                .contains("Content-Type: application/pdf").contains("%PDF-1.4 body");
        assertThat(assertionScope).contains("https://www.googleapis.com/auth/drive").contains("ams@test.iam");

        calls.clear();
        drive.upload("BB-2026-002.pdf", "application/pdf", pdf, YearMonth.of(2026, 11));
        assertThat(calls).as("folder ids are cached").isEmpty();
        assertThat(tokenCalls).as("the access token is cached").hasValue(1);
    }

    @Test
    void anExistingFolderIsFoundNotCreatedAgain() {
        folderExists = true;
        client().upload("x.pdf", "application/pdf", "%PDF-".getBytes(StandardCharsets.UTF_8), YearMonth.of(2027, 1));
        assertThat(calls).containsOnly("find");
        assertThat(uploadBody).contains("\"parents\":[\"existing\"]");
    }

    @Test
    void notConfiguredIsA503WithAStableCodeAndNoNetworkCall() {
        GoogleDriveClient drive = new GoogleDriveClient("", "", base, HttpClient.newHttpClient());
        assertThat(drive.configured()).isFalse();
        assertThatThrownBy(() -> drive.upload("x.pdf", "application/pdf", new byte[] {1}, YearMonth.of(2026, 11)))
                .isInstanceOfSatisfying(AmsException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(503);
                    assertThat(e.getCode()).isEqualTo("AMS_DRIVE_NOT_CONFIGURED");
                });
        assertThat(tokenCalls).hasValue(0);
    }

    @Test
    void anUpstreamFailureIsA502WithoutLeakingDetail() {
        uploadStatus = 500;
        assertThatThrownBy(() -> client().upload("x.pdf", "application/pdf", new byte[] {1}, YearMonth.of(2026, 11)))
                .isInstanceOfSatisfying(AmsException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(502);
                    assertThat(e.getCode()).isEqualTo("AMS_DRIVE_FAILED");
                    assertThat(e.getMessage()).doesNotContain("stub-token").doesNotContain("500");
                });
    }

    private static void reply(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }
}
