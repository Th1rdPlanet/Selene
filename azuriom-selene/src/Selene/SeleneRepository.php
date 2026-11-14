<?php

namespace Azuriom\Plugin\Selene\Selene;

use PDO;
use RuntimeException;
use Throwable;

/**
 * Access to the Selene backend database (selene_* tables). Reads and writes use
 * the same conventions as backend/src/storage.rs: names are lowercase ASCII.
 */
class SeleneRepository
{
    private ?PDO $pdo = null;

    private function pdo(): PDO
    {
        if ($this->pdo === null) {
            $db = config('selene.db');
            $dsn = "mysql:host={$db['host']};port={$db['port']};dbname={$db['name']};charset=utf8mb4";
            $this->pdo = new PDO($dsn, $db['user'], $db['password'], [
                PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
                PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
            ]);
        }

        return $this->pdo;
    }

    private static function canonical(string $name): string
    {
        return strtolower($name);
    }

    public function account(string $name): ?array
    {
        $st = $this->pdo()->prepare('SELECT password_hash, premium FROM selene_accounts WHERE name = ?');
        $st->execute([self::canonical($name)]);

        return $st->fetch() ?: null;
    }

    /**
     * Create the account with the given hash only when no row exists.
     * Returns false when the name is already taken (never overwrites).
     */
    public function insertPasswordIfAbsent(string $name, string $phc): bool
    {
        try {
            $st = $this->pdo()->prepare(
                'INSERT INTO selene_accounts (name,password_hash,premium,trusted_ip,trusted_until) VALUES (?,?,0,\'\',0)'
            );

            return $st->execute([self::canonical($name), $phc]) && $st->rowCount() === 1;
        } catch (Throwable) {
            return false; // concurrent insert / existing row
        }
    }

    /** Set the Argon2id PHC hash on an existing account (ownership proven). */
    public function updatePassword(string $name, string $phc): void
    {
        $this->pdo()->prepare('UPDATE selene_accounts SET password_hash = ? WHERE name = ?')
            ->execute([$phc, self::canonical($name)]);
    }

    public function totp(string $name): ?array
    {
        $st = $this->pdo()->prepare('SELECT encryption_version, nonce, ciphertext, last_step FROM selene_totp WHERE name = ?');
        $st->execute([self::canonical($name)]);

        return $st->fetch() ?: null;
    }

    /** Same CAS guard as storage.accept_totp_step — blocks code replay. */
    public function acceptTotpStep(string $name, int $step): bool
    {
        $st = $this->pdo()->prepare('UPDATE selene_totp SET last_step = ? WHERE name = ? AND (last_step < ? OR last_step = -1)');
        $st->execute([$step, self::canonical($name), $step]);

        return $st->rowCount() === 1;
    }

    /** Recovery codes are single-use on every consumer. */
    public function consumeRecovery(string $name, string $codeHash): bool
    {
        $st = $this->pdo()->prepare('DELETE FROM selene_recovery_codes WHERE name = ? AND code_hash = ?');
        $st->execute([self::canonical($name), $codeHash]);

        return $st->rowCount() === 1;
    }

    public function hashIsArgon2(string $hash): bool
    {
        return str_starts_with($hash, '$argon2id$');
    }

    public function ping(): bool
    {
        try {
            $this->pdo()->query('SELECT 1');

            return true;
        } catch (Throwable) {
            return false;
        }
    }
}
