package ru.moonlightproject.dev.selene.velocity;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import ru.moonlightproject.dev.selene.core.AttackLevel;

class MineGuardStateTest {
    @Test void failureRetainsLastConfirmedLevelAndRedactsSecrets() {
        MineGuardState state = new MineGuardState();
        state.confirm(AttackLevel.MEDIUM, Instant.ofEpochSecond(10));
        MineGuardState.Snapshot failed = state.fail("Authorization: Bearer mg_secret", Instant.ofEpochSecond(20));
        assertEquals(AttackLevel.MEDIUM, failed.level());
        assertTrue(failed.stale());
        assertFalse(failed.error().contains("mg_secret"));
    }

    @Test void newerSuccessCanLowerConfirmedLevel() {
        MineGuardState state = new MineGuardState();
        state.confirm(AttackLevel.MEDIUM, Instant.ofEpochSecond(10));
        assertEquals(AttackLevel.NORMAL, state.confirm(AttackLevel.NORMAL, Instant.ofEpochSecond(20)).level());
    }
}
