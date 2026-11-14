package ru.moonlightproject.dev.selene.migration;

import java.util.Base64;
import java.util.List;
import java.util.Set;

import org.bukkit.configuration.file.FileConfiguration;

import ru.moonlightproject.dev.selene.migration.crypto.SecretCipher;

/** Plugin configuration: the TOTP master key must equal the backend's SELENE_TOTP_MASTER_KEY. */
final class Settings {
    private final byte[] masterKey;
    private final SecretCipher cipher;
    private final String issuer;
    private final String accountLabel;
    private final int period;
    private final int window;
    private final long setupSeconds;
    private final int recoveryCodeCount;
    private final FileConfiguration config;

    Settings(FileConfiguration config) {
        this.config = config;
        String encoded = config.getString("totp.master-key", "");
        try {
            this.masterKey = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("totp.master-key must be valid Base64", e);
        }
        if (this.masterKey.length != 32) {
            throw new IllegalStateException("totp.master-key must decode to exactly 32 bytes");
        }
        this.cipher = new SecretCipher(this.masterKey);
        this.issuer = config.getString("totp.issuer", "Selene");
        this.accountLabel = config.getString("totp.account-label", "Minecraft • {username}");
        this.period = config.getInt("totp.period-seconds", 30);
        this.window = config.getInt("totp.accepted-window", 1);
        this.setupSeconds = config.getLong("totp.setup-seconds", 300);
        this.recoveryCodeCount = config.getInt("totp.recovery-codes", 10);
        if (period < 15 || period > 120 || window < 0 || window > 5 || setupSeconds <= 0
                || recoveryCodeCount < 1 || recoveryCodeCount > 32) {
            throw new IllegalStateException("invalid totp.* limits in config.yml");
        }
    }

    byte[] masterKey() { return masterKey; }
    SecretCipher cipher() { return cipher; }
    String issuer() { return issuer; }
    String accountLabel() { return accountLabel; }
    int period() { return period; }
    int window() { return window; }
    long setupSeconds() { return setupSeconds; }
    int recoveryCodeCount() { return recoveryCodeCount; }

    String msg(String key) {
        return color(config.getString("messages." + key, key));
    }

    List<String> msgList(String key) {
        return config.getStringList("messages." + key).stream().map(Settings::color).toList();
    }

    private static String color(String text) {
        return text == null ? "" : text.replace('&', '§');
    }

    Set<String> captureCommands() {
        return config.getStringList("capture.commands").stream()
                .map(s -> s.startsWith("/") ? s.substring(1) : s)
                .map(s -> s.toLowerCase(java.util.Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
    }
}
