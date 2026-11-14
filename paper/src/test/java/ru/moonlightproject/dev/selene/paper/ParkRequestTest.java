package ru.moonlightproject.dev.selene.paper;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ParkRequestTest {
    @Test
    void matchesOnlyTheExactProxyNotice() {
        assertTrue(ParkRequest.matches(new byte[] {'S', 'P', 'A', 'R', 'K'}));
        assertFalse(ParkRequest.matches(new byte[] {'S', 'P', 'A', 'R'}));
        assertFalse(ParkRequest.matches(new byte[17]));
        assertFalse(ParkRequest.matches(null));
    }
}
