package ru.moonlightproject.dev.selene.velocity;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import ru.moonlightproject.dev.selene.core.AttackLevel;

final class MineGuardClient {
    private static final int MAX_BODY = 1_048_576;
    private final MineGuardConfig config;
    private final MineGuardState state;
    private final HttpClient http;

    private MineGuardClient(MineGuardConfig config, MineGuardState state, HttpClient http) {
        this.config = config; this.state = state; this.http = http;
    }

    static MineGuardClient create(MineGuardConfig config, MineGuardState state) {
        return new MineGuardClient(config, state, HttpClient.newBuilder().connectTimeout(config.timeout()).build());
    }

    CompletableFuture<MineGuardState.Snapshot> poll() {
        HttpRequest request = HttpRequest.newBuilder(URI.create(config.apiBase() + "/networks/" + config.networkId() + "/attacks"))
            .timeout(config.timeout()).header("Accept", "application/json")
            .header("Authorization", "Bearer " + config.apiKey()).GET().build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
            .thenApply(reply -> {
                if (reply.statusCode() == 401 || reply.statusCode() == 403)
                    throw new IllegalStateException("MineGuard authorization rejected");
                if (reply.statusCode() == 429) throw new IllegalStateException("MineGuard rate limited");
                if (reply.statusCode() != 200) throw new IllegalStateException("MineGuard HTTP " + reply.statusCode());
                if (reply.body().length() > MAX_BODY) throw new IllegalStateException("MineGuard response too large");
                return state.confirm(parseLevel(reply.body()), Instant.now());
            });
    }

    CompletableFuture<MineGuardState.Snapshot> apply(AttackLevel desired) {
        // The public API has no documented mutation contract for mitigation/CAPTCHA.
        // MineGuard remains automatic; Selene consumes the read-only attack signal.
        return CompletableFuture.completedFuture(state.snapshot());
    }

    static AttackLevel parseLevel(String body) {
        JsonObject root = JsonParser.parseString(body).getAsJsonObject();
        var data = root.getAsJsonArray("data");
        if (data == null || data.isEmpty()) return AttackLevel.NORMAL;
        AttackLevel strongest = AttackLevel.NORMAL;
        for (JsonElement element : data) {
            JsonObject attack = element.getAsJsonObject();
            String status = string(attack, "status");
            if (!status.isEmpty() && !status.equalsIgnoreCase("active") && !status.equalsIgnoreCase("ongoing")) continue;
            String level = string(attack, "level");
            AttackLevel mapped = level.isEmpty() ? AttackLevel.MEDIUM : switch (level.toUpperCase(Locale.ROOT)) {
                case "LOW" -> AttackLevel.LOW;
                case "MEDIUM" -> AttackLevel.MEDIUM;
                case "HIGH", "STRONG", "CRITICAL" -> AttackLevel.STRONG;
                default -> throw new IllegalStateException("unknown MineGuard attack level");
            };
            if (mapped.ordinal() > strongest.ordinal()) strongest = mapped;
        }
        return strongest;
    }

    private static String string(JsonObject value, String key) {
        JsonElement element = value.get(key);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }
}
