package ru.moonlightproject.dev.selene.paper;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * For captcha.resource-pack.sha1: auto. Polls the pack URL (conditional GET by ETag) and hashes
 * the file when it changed, so the auth server always sends the current SHA-1 of a pack that
 * another server keeps re-uploading under the same link.
 */
final class PackHashWatcher {
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(10)).build();
    private final String url;
    private String etag = "";
    private String hex = "";

    PackHashWatcher(String url) { this.url = url; }

    /** Returns the new hash when the pack changed since the last call. Blocking; run off the main thread. */
    Optional<byte[]> poll() throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(2)).GET();
        if (!etag.isEmpty()) request.header("If-None-Match", etag);
        HttpResponse<InputStream> response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() == 304) return Optional.empty();
            if (response.statusCode() / 100 != 2) throw new IllegalStateException("HTTP " + response.statusCode());
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = body.read(buffer)) > 0) digest.update(buffer, 0, read);
            byte[] hash = digest.digest();
            etag = response.headers().firstValue("ETag").orElse("");
            String next = HexFormat.of().formatHex(hash);
            if (next.equals(hex)) return Optional.empty();
            hex = next;
            return Optional.of(hash);
        }
    }

    String hex() { return hex; }

    static void logChange(Consumer<String> logger, String hex) {
        logger.accept("[*] pack     » sha1 updated: " + hex);
    }
}
