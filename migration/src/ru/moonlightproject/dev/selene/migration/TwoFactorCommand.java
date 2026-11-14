package ru.moonlightproject.dev.selene.migration;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import fr.xephi.authme.api.v3.AuthMeApi;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import ru.moonlightproject.dev.selene.migration.crypto.RecoveryCodes;
import ru.moonlightproject.dev.selene.migration.crypto.SecretCipher;
import ru.moonlightproject.dev.selene.migration.crypto.Totp;

/**
 * /s2fa — opt-in TOTP enrollment. Writes rows in the Selene format, so the new
 * backend can verify the codes after the database is imported.
 */
final class TwoFactorCommand implements CommandExecutor, TabCompleter {
    private final Plugin plugin;
    private final MigrationStore store;
    private final Settings settings;
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    private record Pending(byte[] secret, long expiresAtMillis) {}

    TwoFactorCommand(Plugin plugin, MigrationStore store, Settings settings) {
        this.plugin = plugin;
        this.store = store;
        this.settings = settings;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(settings.msg("players-only"));
            return true;
        }
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "setup", "start", "enable", "add" -> beginSetup(player);
            case "confirm", "verify" -> confirmSetup(player, args);
            case "remove", "disable", "off" -> removeTotp(player, args);
            case "status" -> status(player);
            default -> help(player);
        }
        return true;
    }

    private void help(Player player) {
        player.sendMessage(settings.msg("help"));
    }

    private boolean requireAuth(Player player) {
        try {
            AuthMeApi api = AuthMeApi.getInstance();
            if (api != null && !api.isAuthenticated(player)) {
                player.sendMessage(settings.msg("authme-login-first"));
                return false;
            }
        } catch (Throwable ignored) {
            // AuthMe absent or too early: an online player is proof enough.
        }
        return true;
    }

    private void status(Player player) {
        async(() -> {
            try {
                boolean enabled = store.hasTotp(player.getName());
                sync(() -> player.sendMessage(settings.msg(enabled ? "status-enabled" : "status-disabled")));
            } catch (SQLException e) {
                fail(player, e);
            }
        });
    }

    private void beginSetup(Player player) {
        if (!requireAuth(player)) return;
        async(() -> {
            try {
                if (store.hasTotp(player.getName())) {
                    sync(() -> player.sendMessage(settings.msg("already-enabled")));
                    return;
                }
            } catch (SQLException e) {
                fail(player, e);
                return;
            }
            byte[] secret = Totp.generateSecret(random);
            pending.put(player.getUniqueId(), new Pending(secret, System.currentTimeMillis() + settings.setupSeconds() * 1000));
            String base32 = Totp.base32(secret);
            String label = settings.accountLabel().replace("{username}", player.getName());
            String uri = "otpauth://totp/" + percentEncode(settings.issuer() + ":" + label)
                    + "?secret=" + base32 + "&issuer=" + percentEncode(settings.issuer())
                    + "&algorithm=SHA1&digits=6&period=" + settings.period();
            sync(() -> {
                for (String line : settings.msgList("setup-instructions")) {
                    player.sendMessage(line.replace("{secret}", base32));
                }
                try {
                    ItemStack map = QrMap.create(player, uri);
                    player.getInventory().addItem(map);
                    player.sendMessage(settings.msg("qr-given"));
                } catch (Throwable t) {
                    player.sendMessage(settings.msg("qr-failed"));
                }
            });
        });
    }

    private void confirmSetup(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(settings.msg("confirm-usage"));
            return;
        }
        Pending p = pending.get(player.getUniqueId());
        if (p == null) {
            player.sendMessage(settings.msg("no-pending"));
            return;
        }
        if (System.currentTimeMillis() > p.expiresAtMillis()) {
            pending.remove(player.getUniqueId());
            player.sendMessage(settings.msg("setup-expired"));
            return;
        }
        String code = args[1].trim();
        long nowSeconds = System.currentTimeMillis() / 1000;
        long step = Totp.verify(p.secret(), code, nowSeconds, settings.period(), settings.window(), -1);
        if (step < 0) {
            player.sendMessage(settings.msg("code-invalid"));
            return;
        }
        pending.remove(player.getUniqueId());
        async(() -> {
            try {
                SecretCipher.Encrypted encrypted = settings.cipher().encrypt(p.secret());
                List<String> codes = RecoveryCodes.generate(settings.recoveryCodeCount(), random);
                List<String> hashes = codes.stream().map(c -> RecoveryCodes.hash(settings.masterKey(), c)).toList();
                store.enableTotp(player.getName(), encrypted, hashes, nowSeconds, step);
                sync(() -> {
                    player.sendMessage(settings.msg("enabled"));
                    for (String line : settings.msgList("recovery-header")) player.sendMessage(line);
                    for (String c : codes) player.sendMessage(settings.msg("recovery-code").replace("{code}", c));
                });
            } catch (SQLException | RuntimeException e) {
                fail(player, e);
            } finally {
                java.util.Arrays.fill(p.secret(), (byte) 0);
            }
        });
    }

    private void removeTotp(Player player, String[] args) {
        if (!requireAuth(player)) return;
        if (args.length < 2) {
            player.sendMessage(settings.msg("remove-usage"));
            return;
        }
        String input = args[1].trim();
        async(() -> {
            try {
                String name = player.getName();
                MigrationStore.TotpRow row = store.totp(name);
                if (row == null) {
                    sync(() -> player.sendMessage(settings.msg("not-enabled")));
                    return;
                }
                boolean ok;
                if (input.chars().allMatch(Character::isDigit)) {
                    byte[] secret = settings.cipher().decrypt((byte) row.version(), Base64.getDecoder().decode(row.nonceB64()), Base64.getDecoder().decode(row.ciphertextB64()));
                    try {
                        long step = Totp.verify(secret, input, System.currentTimeMillis() / 1000, settings.period(), settings.window(), row.lastStep());
                        ok = step >= 0 && store.acceptTotpStep(name, step);
                    } finally {
                        java.util.Arrays.fill(secret, (byte) 0);
                    }
                } else {
                    ok = store.consumeRecovery(name, RecoveryCodes.hash(settings.masterKey(), input));
                }
                boolean removed = ok && store.disableTotp(name);
                boolean result = removed;
                sync(() -> player.sendMessage(settings.msg(result ? "disabled" : "code-invalid")));
            } catch (SQLException | GeneralSecurityException | RuntimeException e) {
                fail(player, e);
            }
        });
    }

    private void async(Runnable task) {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, task);
    }

    private void sync(Runnable task) {
        plugin.getServer().getScheduler().runTask(plugin, task);
    }

    private void fail(Player player, Throwable e) {
        plugin.getLogger().log(Level.WARNING, "2FA operation failed for " + player.getName(), e);
        sync(() -> player.sendMessage(settings.msg("error")));
    }

    private static String percentEncode(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (byte b : value.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%').append(Character.toUpperCase(Character.forDigit((c >> 4) & 0xf, 16)))
                        .append(Character.toUpperCase(Character.forDigit(c & 0xf, 16)));
            }
        }
        return out.toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1) {
            return List.of("setup", "confirm", "status", "remove").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}
