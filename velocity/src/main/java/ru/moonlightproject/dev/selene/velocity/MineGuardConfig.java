package ru.moonlightproject.dev.selene.velocity;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;

record MineGuardConfig(
    boolean enabled,
    String apiBase,
    long networkId,
    String apiKeyEnvironment,
    String apiKey,
    Duration timeout,
    Duration pollInterval,
    Duration recovery,
    boolean logNodes
) {
    static MineGuardConfig parse(Properties properties, Map<String, String> environment) {
        boolean enabled = Boolean.parseBoolean(properties.getProperty("mineguard-enabled", "false"));
        String base = properties.getProperty("mineguard-api-base", "https://mineguard.pro/api/v1").strip();
        URI uri = URI.create(base);
        if (!"https".equalsIgnoreCase(uri.getScheme())) throw new IllegalArgumentException("mineguard-api-base must use https");
        long network = positiveLong(properties.getProperty("mineguard-network-id", "4766"), "mineguard-network-id");
        String keyEnvironment = properties.getProperty("mineguard-api-key-env", "MINEGUARD_API_KEY").strip();
        if (keyEnvironment.isEmpty()) throw new IllegalArgumentException("mineguard-api-key-env must not be empty");
        String key = environment.getOrDefault(keyEnvironment, "");
        if (enabled && key.isBlank()) throw new IllegalArgumentException("MineGuard API key environment is not set: " + keyEnvironment);
        return new MineGuardConfig(enabled, trimSlash(base), network, keyEnvironment, key,
            Duration.ofMillis(positiveLong(properties.getProperty("mineguard-timeout-millis", "5000"), "mineguard-timeout-millis")),
            Duration.ofSeconds(positiveLong(properties.getProperty("mineguard-poll-seconds", "15"), "mineguard-poll-seconds")),
            Duration.ofSeconds(positiveLong(properties.getProperty("mineguard-recovery-seconds", "60"), "mineguard-recovery-seconds")),
            Boolean.parseBoolean(properties.getProperty("mineguard-log-nodes", "true")));
    }

    @Override public String toString() {
        return "MineGuardConfig[enabled=" + enabled + ", apiBase=" + apiBase + ", networkId=" + networkId
            + ", apiKeyEnvironment=" + apiKeyEnvironment + ", apiKey=[REDACTED], timeout=" + timeout
            + ", pollInterval=" + pollInterval + ", recovery=" + recovery + ", logNodes=" + logNodes + "]";
    }

    private static String trimSlash(String value) { return value.endsWith("/") ? value.substring(0, value.length() - 1) : value; }
    private static long positiveLong(String value, String key) {
        long parsed = Long.parseLong(value);
        if (parsed < 1) throw new IllegalArgumentException(key + " must be positive");
        return parsed;
    }
}
