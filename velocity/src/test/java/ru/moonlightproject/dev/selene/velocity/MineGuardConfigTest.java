package ru.moonlightproject.dev.selene.velocity;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class MineGuardConfigTest {
    @Test void disabledByDefaultWithoutKeepingAKey() {
        MineGuardConfig config = MineGuardConfig.parse(new Properties(), Map.of("MINEGUARD_API_KEY", "secret"));
        assertFalse(config.enabled());
        assertEquals("MINEGUARD_API_KEY", config.apiKeyEnvironment());
        assertFalse(config.toString().contains("secret"));
    }

    @Test void validatesHttpsAndPositiveDurations() {
        Properties p = enabled();
        p.setProperty("mineguard-api-base", "http://mineguard.pro/api/v1");
        assertThrows(IllegalArgumentException.class, () -> MineGuardConfig.parse(p, Map.of("MINEGUARD_API_KEY", "x")));
        p.setProperty("mineguard-api-base", "https://mineguard.pro/api/v1");
        p.setProperty("mineguard-timeout-millis", "0");
        assertThrows(IllegalArgumentException.class, () -> MineGuardConfig.parse(p, Map.of("MINEGUARD_API_KEY", "x")));
    }

    @Test void resolvesKeyFromEnvironmentOnly() {
        MineGuardConfig config = MineGuardConfig.parse(enabled(), Map.of("MINEGUARD_API_KEY", "token-value"));
        assertTrue(config.enabled());
        assertEquals("token-value", config.apiKey());
        assertEquals(Duration.ofSeconds(5), config.timeout());
        assertFalse(config.toString().contains("token-value"));
    }

    private static Properties enabled() {
        Properties p = new Properties();
        p.setProperty("mineguard-enabled", "true");
        p.setProperty("mineguard-api-base", "https://mineguard.pro/api/v1");
        p.setProperty("mineguard-network-id", "4766");
        p.setProperty("mineguard-api-key-env", "MINEGUARD_API_KEY");
        p.setProperty("mineguard-timeout-millis", "5000");
        p.setProperty("mineguard-poll-seconds", "15");
        p.setProperty("mineguard-recovery-seconds", "60");
        return p;
    }
}
