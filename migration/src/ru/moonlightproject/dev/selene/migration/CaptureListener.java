package ru.moonlightproject.dev.selene.migration;

import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;

import fr.xephi.authme.api.v3.AuthMeApi;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.Plugin;

/**
 * Re-hashes passwords for Selene: candidates typed into the authentication
 * commands are verified against AuthMe itself after it had a few ticks to
 * process the command, so only proven-correct passwords are ever hashed.
 */
final class CaptureListener implements Listener {
    private final Plugin plugin;
    private final MigrationStore store;
    private final SecureRandom random = new SecureRandom();
    private final Set<String> verbs;
    private final long verifyDelayTicks;
    private final boolean enabled;

    CaptureListener(Plugin plugin, MigrationStore store, Set<String> verbs, long verifyDelayTicks, boolean enabled) {
        this.plugin = plugin;
        this.store = store;
        this.verbs = verbs;
        this.verifyDelayTicks = verifyDelayTicks;
        this.enabled = enabled;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onCommand(PlayerCommandPreprocessEvent event) {
        if (!enabled) return;
        String[] parts = event.getMessage().split("\\s+");
        if (parts.length < 2) return;
        String verb = parts[0].substring(1).toLowerCase(Locale.ROOT);
        // Strip a plugin namespace prefix: /authme:login → login.
        int colon = verb.indexOf(':');
        if (colon >= 0) verb = verb.substring(colon + 1);
        if (!verbs.contains(verb)) return;
        Player player = event.getPlayer();
        // Every argument is a password candidate (login password, register
        // password+confirmation, changepassword old+new). A later checkPassword
        // accepts exactly the right ones.
        List<String> candidates = List.of(parts).subList(1, parts.length);
        plugin.getServer().getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            try {
                capture(player.getName(), candidates);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "password capture failed for " + player.getName(), t);
            }
        }, verifyDelayTicks);
    }

    private void capture(String name, List<String> candidates) throws SQLException {
        AuthMeApi authme;
        try {
            authme = AuthMeApi.getInstance();
        } catch (Throwable notReady) {
            return;
        }
        for (String candidate : candidates) {
            // Selene refuses login/register below 8 chars; migrating a shorter
            // AuthMe password would lock the player out instead of helping them.
            if (candidate.length() < 8 || candidate.length() > 256) continue;
            boolean correct;
            try {
                correct = authme.checkPassword(name, candidate);
            } catch (Throwable t) {
                continue;
            }
            if (!correct) continue;
            String phc;
            try {
                phc = ru.moonlightproject.dev.selene.migration.crypto.Argon2Phc.hash(candidate, random);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "argon2 hashing failed", t);
                continue;
            }
            store.putPassword(name, phc);
            plugin.getLogger().info("migrated password of " + name + " into the Selene export");
            return;
        }
    }
}
