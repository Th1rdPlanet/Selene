package ru.moonlightproject.dev.selene.migration;

import java.io.File;
import java.sql.SQLException;
import java.util.logging.Level;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Selene migration helper for the legacy AuthMe server. Re-hashes proven
 * passwords into Argon2id and enrolls TOTP secrets — both written into a SQLite
 * file with the exact Selene backend schema, merged into MariaDB at migration.
 */
public final class SeleneMigrationPlugin extends JavaPlugin {
    private MigrationStore store;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Settings settings;
        try {
            settings = new Settings(getConfig());
        } catch (IllegalStateException e) {
            getLogger().severe("disabled: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        File db = new File(getDataFolder(), getConfig().getString("storage.file", "selene-export.db"));
        try {
            store = new MigrationStore(db);
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "cannot open " + db, e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        CaptureListener capture = new CaptureListener(
                this,
                store,
                settings.captureCommands(),
                getConfig().getLong("capture.verify-delay-ticks", 10),
                getConfig().getBoolean("capture.enabled", true));
        getServer().getPluginManager().registerEvents(capture, this);
        TwoFactorCommand twoFactor = new TwoFactorCommand(this, store, settings);
        PluginCommand command = getCommand("selene2fa");
        if (command != null) {
            command.setExecutor(twoFactor);
            command.setTabCompleter(twoFactor);
        }
        getLogger().info("ready: capturing passwords and 2FA enrollments into " + db.getName());
    }

    @Override
    public void onDisable() {
        if (store != null) store.close();
    }
}
