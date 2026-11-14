package ru.moonlightproject.dev.selene.migration;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

import ru.moonlightproject.dev.selene.migration.crypto.SecretCipher;

/**
 * SQLite storage written in the exact schema of the Selene backend
 * (backend/src/storage.rs): the export file is imported into the production
 * MariaDB as-is after the migration. All names are stored lowercase.
 */
final class MigrationStore implements AutoCloseable {
    private final Connection connection;

    MigrationStore(File file) throws SQLException {
        this.connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        execute("PRAGMA journal_mode = WAL");
        execute("PRAGMA busy_timeout = 5000");
        execute("CREATE TABLE IF NOT EXISTS selene_accounts (name VARCHAR(16) PRIMARY KEY, password_hash VARCHAR(255) NOT NULL, premium INTEGER NOT NULL, trusted_ip VARCHAR(45) NOT NULL, trusted_until BIGINT NOT NULL)");
        execute("CREATE TABLE IF NOT EXISTS selene_totp (name VARCHAR(16) PRIMARY KEY, encryption_version INTEGER NOT NULL, nonce VARCHAR(64) NOT NULL, ciphertext VARCHAR(512) NOT NULL, last_step BIGINT NOT NULL, created_at BIGINT NOT NULL)");
        execute("CREATE TABLE IF NOT EXISTS selene_recovery_codes (name VARCHAR(16) NOT NULL, code_hash VARCHAR(64) NOT NULL, created_at BIGINT NOT NULL, PRIMARY KEY (name, code_hash))");
        execute("CREATE TABLE IF NOT EXISTS selene_premium_trust (name VARCHAR(16) PRIMARY KEY, ip VARCHAR(45) NOT NULL, expires_at BIGINT NOT NULL)");
    }

    static String canonical(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private void execute(String sql) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement(sql)) {
            st.execute();
        }
    }

    /** Creates the account row if missing; returns true when it now has a password. */
    synchronized boolean hasPassword(String name) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("SELECT password_hash FROM selene_accounts WHERE name = ?")) {
            st.setString(1, canonical(name));
            try (ResultSet rs = st.executeQuery()) {
                return rs.next() && !rs.getString(1).isEmpty();
            }
        }
    }

    /** Creates the account row when absent, then replaces the password hash. */
    synchronized void putPassword(String name, String argon2Phc) throws SQLException {
        ensureAccount(name);
        try (PreparedStatement st = connection.prepareStatement("UPDATE selene_accounts SET password_hash = ? WHERE name = ?")) {
            st.setString(1, argon2Phc);
            st.setString(2, canonical(name));
            st.executeUpdate();
        }
    }

    synchronized boolean hasTotp(String name) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("SELECT 1 FROM selene_totp WHERE name = ?")) {
            st.setString(1, canonical(name));
            try (ResultSet rs = st.executeQuery()) {
                return rs.next();
            }
        }
    }

    record TotpRow(int version, String nonceB64, String ciphertextB64, long lastStep) {}

    synchronized TotpRow totp(String name) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("SELECT encryption_version,nonce,ciphertext,last_step FROM selene_totp WHERE name = ?")) {
            st.setString(1, canonical(name));
            try (ResultSet rs = st.executeQuery()) {
                if (!rs.next()) return null;
                return new TotpRow(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getLong(4));
            }
        }
    }

    /** Mirrors enable_totp_at_step: replaces TOTP state and recovery codes atomically. */
    synchronized void enableTotp(String name, SecretCipher.Encrypted secret, List<String> recoveryHashes, long createdAt, long verifiedStep) throws SQLException {
        String canonical = canonical(name);
        connection.setAutoCommit(false);
        try {
            ensureAccount(canonical);
            try (PreparedStatement st = connection.prepareStatement("DELETE FROM selene_recovery_codes WHERE name = ?")) {
                st.setString(1, canonical);
                st.executeUpdate();
            }
            try (PreparedStatement st = connection.prepareStatement("DELETE FROM selene_totp WHERE name = ?")) {
                st.setString(1, canonical);
                st.executeUpdate();
            }
            try (PreparedStatement st = connection.prepareStatement("INSERT INTO selene_totp (name,encryption_version,nonce,ciphertext,last_step,created_at) VALUES (?,?,?,?,?,?)")) {
                st.setString(1, canonical);
                st.setInt(2, secret.version());
                st.setString(3, java.util.Base64.getEncoder().encodeToString(secret.nonce()));
                st.setString(4, java.util.Base64.getEncoder().encodeToString(secret.ciphertext()));
                st.setLong(5, verifiedStep);
                st.setLong(6, createdAt);
                st.executeUpdate();
            }
            try (PreparedStatement st = connection.prepareStatement("INSERT INTO selene_recovery_codes (name,code_hash,created_at) VALUES (?,?,?)")) {
                for (String hash : recoveryHashes) {
                    st.setString(1, canonical);
                    st.setString(2, hash);
                    st.setLong(3, createdAt);
                    st.addBatch();
                }
                st.executeBatch();
            }
            connection.commit();
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    /** Atomic step consumption, same CAS guard as accept_totp_step. */
    synchronized boolean acceptTotpStep(String name, long step) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("UPDATE selene_totp SET last_step = ? WHERE name = ? AND (last_step < ? OR last_step = -1)")) {
            st.setLong(1, step);
            st.setString(2, canonical(name));
            st.setLong(3, step);
            return st.executeUpdate() == 1;
        }
    }

    synchronized boolean consumeRecovery(String name, String codeHash) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("DELETE FROM selene_recovery_codes WHERE name = ? AND code_hash = ?")) {
            st.setString(1, canonical(name));
            st.setString(2, codeHash);
            return st.executeUpdate() == 1;
        }
    }

    /** Mirrors disable_totp: TOTP row and its recovery codes go together. */
    synchronized boolean disableTotp(String name) throws SQLException {
        String canonical = canonical(name);
        connection.setAutoCommit(false);
        try {
            try (PreparedStatement st = connection.prepareStatement("DELETE FROM selene_recovery_codes WHERE name = ?")) {
                st.setString(1, canonical);
                st.executeUpdate();
            }
            int removed;
            try (PreparedStatement st = connection.prepareStatement("DELETE FROM selene_totp WHERE name = ?")) {
                st.setString(1, canonical);
                removed = st.executeUpdate();
            }
            connection.commit();
            return removed == 1;
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private void ensureAccount(String name) throws SQLException {
        try (PreparedStatement st = connection.prepareStatement("INSERT OR IGNORE INTO selene_accounts (name,password_hash,premium,trusted_ip,trusted_until) VALUES (?,'',0,'',0)")) {
            st.setString(1, canonical(name));
            st.executeUpdate();
        }
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {}
    }
}
