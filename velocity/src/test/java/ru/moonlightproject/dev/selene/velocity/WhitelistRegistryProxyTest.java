package ru.moonlightproject.dev.selene.velocity;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WhitelistRegistryProxyTest {
    @Test
    void proxyNamesAdmitOnEveryNodeAndCountOnce() {
        WhitelistRegistry registry = new WhitelistRegistry();
        registry.replace("lobby", 1, List.of(new ru.moonlightproject.dev.selene.core.MaintenanceMessage.Entry("Steve", java.util.UUID.randomUUID())));
        registry.replaceProxy(Set.of("Alex", "steve"));
        assertTrue(registry.contains("ALEX"));
        assertTrue(registry.contains("Steve"));
        assertFalse(registry.contains("Notch"));
        assertEquals(2, registry.unionSize());
        assertEquals(Set.of("alex", "steve"), registry.union());
    }
}
