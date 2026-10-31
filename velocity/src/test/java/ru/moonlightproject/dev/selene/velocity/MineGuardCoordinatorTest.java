package ru.moonlightproject.dev.selene.velocity;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import ru.moonlightproject.dev.selene.core.AttackLevel;

class MineGuardCoordinatorTest {
    @Test void usesMaximumOfLocalAndRemoteImmediately() {
        MineGuardCoordinator coordinator = coordinator(Duration.ofSeconds(60));
        coordinator.acceptRemote(new MineGuardState.Snapshot(AttackLevel.MEDIUM, Instant.EPOCH, false, ""), 1_000);
        assertEquals(AttackLevel.MEDIUM, coordinator.observeLocal(AttackLevel.LOW, 1_001));
        assertEquals(AttackLevel.STRONG, coordinator.observeLocal(AttackLevel.STRONG, 1_002));
    }

    @Test void remoteRecoveryWaitsForHysteresis() {
        MineGuardCoordinator coordinator = coordinator(Duration.ofSeconds(60));
        coordinator.acceptRemote(new MineGuardState.Snapshot(AttackLevel.MEDIUM, Instant.EPOCH, false, ""), 1_000);
        coordinator.acceptRemote(new MineGuardState.Snapshot(AttackLevel.NORMAL, Instant.EPOCH, false, ""), 2_000);
        assertEquals(AttackLevel.MEDIUM, coordinator.observeLocal(AttackLevel.NORMAL, 61_999));
        assertEquals(AttackLevel.NORMAL, coordinator.observeLocal(AttackLevel.NORMAL, 62_000));
    }

    @Test void staleFailureNeverDowngrades() {
        MineGuardCoordinator coordinator = coordinator(Duration.ZERO);
        coordinator.acceptRemote(new MineGuardState.Snapshot(AttackLevel.MEDIUM, Instant.EPOCH, false, ""), 1_000);
        coordinator.acceptRemote(new MineGuardState.Snapshot(AttackLevel.NORMAL, Instant.EPOCH, true, "timeout"), 2_000);
        assertEquals(AttackLevel.MEDIUM, coordinator.observeLocal(AttackLevel.NORMAL, 50_000));
        assertEquals("timeout", coordinator.status().error());
    }

    @Test void pollIsSingleFlight() {
        AtomicInteger calls = new AtomicInteger();
        CompletableFuture<MineGuardState.Snapshot> pending = new CompletableFuture<>();
        MineGuardCoordinator coordinator = new MineGuardCoordinator(() -> { calls.incrementAndGet(); return pending; }, Duration.ZERO);
        assertSame(coordinator.poll(1_000), coordinator.poll(1_001));
        assertEquals(1, calls.get());
    }

    private static MineGuardCoordinator coordinator(Duration recovery) {
        return new MineGuardCoordinator(() -> CompletableFuture.completedFuture(
            new MineGuardState.Snapshot(AttackLevel.NORMAL, Instant.EPOCH, false, "")), recovery);
    }
}
