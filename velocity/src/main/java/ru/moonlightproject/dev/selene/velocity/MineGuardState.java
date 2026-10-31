package ru.moonlightproject.dev.selene.velocity;

import java.time.Instant;
import java.util.regex.Pattern;
import ru.moonlightproject.dev.selene.core.AttackLevel;

final class MineGuardState {
    record Snapshot(AttackLevel level, Instant observedAt, boolean stale, String error) {}
    private static final Pattern SECRET = Pattern.compile("(?i)(Bearer\\s+)?mg_[A-Za-z0-9_-]+|Authorization:[^,;\\s]+(?:\\s+[^,;\\s]+)?");
    private Snapshot current = new Snapshot(AttackLevel.NORMAL, Instant.EPOCH, true, "not polled");

    synchronized Snapshot confirm(AttackLevel level, Instant now) {
        current = new Snapshot(level, now, false, "");
        return current;
    }

    synchronized Snapshot fail(String error, Instant now) {
        String safe = SECRET.matcher(error == null ? "unknown error" : error).replaceAll("[REDACTED]");
        if (safe.length() > 240) safe = safe.substring(0, 240);
        current = new Snapshot(current.level(), now, true, safe);
        return current;
    }

    synchronized Snapshot snapshot() { return current; }
}
