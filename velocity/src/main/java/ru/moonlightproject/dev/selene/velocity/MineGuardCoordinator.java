package ru.moonlightproject.dev.selene.velocity;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import ru.moonlightproject.dev.selene.core.AttackLevel;

final class MineGuardCoordinator {
    record Status(AttackLevel level, Instant observedAt, boolean stale, String error) {}

    private final Supplier<CompletableFuture<MineGuardState.Snapshot>> poller;
    private final long recoveryMillis;
    private AttackLevel remoteLevel = AttackLevel.NORMAL;
    private AttackLevel pendingLowerLevel;
    private long pendingLowerSince;
    private Status status = new Status(AttackLevel.NORMAL, Instant.EPOCH, true, "not polled");
    private CompletableFuture<MineGuardState.Snapshot> inFlight;

    MineGuardCoordinator(Supplier<CompletableFuture<MineGuardState.Snapshot>> poller, Duration recovery) {
        this.poller = Objects.requireNonNull(poller, "poller");
        this.recoveryMillis = Math.max(0, Objects.requireNonNull(recovery, "recovery").toMillis());
    }

    synchronized CompletableFuture<MineGuardState.Snapshot> poll(long nowMillis) {
        if (inFlight != null && !inFlight.isDone()) return inFlight;
        try {
            inFlight = Objects.requireNonNull(poller.get(), "poller returned null");
        } catch (RuntimeException error) {
            acceptFailure(error);
            return CompletableFuture.failedFuture(error);
        }
        CompletableFuture<MineGuardState.Snapshot> current = inFlight;
        current.whenComplete((snapshot, error) -> {
            if (error != null) acceptFailure(error);
            else acceptRemote(snapshot, nowMillis);
        });
        return current;
    }

    synchronized void acceptRemote(MineGuardState.Snapshot snapshot, long nowMillis) {
        Objects.requireNonNull(snapshot, "snapshot");
        status = new Status(snapshot.level(), snapshot.observedAt(), snapshot.stale(), snapshot.error());
        if (snapshot.stale()) return;
        if (snapshot.level().ordinal() >= remoteLevel.ordinal()) {
            remoteLevel = snapshot.level();
            pendingLowerLevel = null;
            return;
        }
        if (pendingLowerLevel != snapshot.level()) {
            pendingLowerLevel = snapshot.level();
            pendingLowerSince = nowMillis;
        }
    }

    synchronized AttackLevel observeLocal(AttackLevel local, long nowMillis) {
        if (pendingLowerLevel != null && nowMillis - pendingLowerSince >= recoveryMillis) {
            remoteLevel = pendingLowerLevel;
            pendingLowerLevel = null;
        }
        return local.ordinal() >= remoteLevel.ordinal() ? local : remoteLevel;
    }

    synchronized Status status() {
        return status;
    }

    private synchronized void acceptFailure(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) message = error.getClass().getSimpleName();
        status = new Status(remoteLevel, Instant.now(), true, message);
    }
}
