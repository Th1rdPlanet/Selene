<?php

namespace Azuriom\Plugin\Selene\Selene;

use RuntimeException;

/**
 * Selene TOTP verification: XChaCha20-Poly1305 secret unseal, SHA-1 HOTP/TOTP
 * and recovery codes hashed with the same master key (see backend/src/totp.rs).
 */
class TotpService
{
    private string $key;

    public function __construct()
    {
        $key = base64_decode((string) config('selene.totp_key'), true);
        if ($key === false || strlen($key) !== 32) {
            throw new RuntimeException('SELENE_TOTP_MASTER_KEY is missing or invalid');
        }
        $this->key = $key;
    }

    public function unseal(string $nonceB64, string $ciphertextB64): string
    {
        $nonce = base64_decode($nonceB64, true);
        $ct = base64_decode($ciphertextB64, true);
        if ($nonce === false || strlen($nonce) !== 24 || $ct === false) {
            throw new RuntimeException('invalid selene totp encoding');
        }

        $secret = sodium_crypto_aead_xchacha20poly1305_ietf_decrypt($ct, '', $nonce, $this->key);
        if ($secret === false) {
            throw new RuntimeException('selene totp secret cannot be unsealed');
        }

        return $secret;
    }

    /**
     * Returns the accepted time step, or -1 when the code does not match.
     * Skips the caller-supplied last_step so replays never verify, mirroring
     * the Rust window scan + CAS update pair.
     */
    public function verifyCode(string $secret, string $code, int $lastStep): int
    {
        if (! preg_match('/^\d{6}$/', $code)) {
            return -1;
        }

        $step = intdiv(time(), (int) config('selene.totp.period', 30));
        $window = (int) config('selene.totp.window', 1);

        for ($offset = -$window; $offset <= $window; $offset++) {
            $s = $step + $offset;
            if ($s <= $lastStep) {
                continue;
            }
            if (hash_equals($this->hotp($secret, $s), $code)) {
                return $s;
            }
        }

        return -1;
    }

    public function recoveryHash(string $code): string
    {
        return hash_hmac('sha256', strtoupper(trim($code)), $this->key);
    }

    private function hotp(string $secret, int $counter): string
    {
        $bin = pack('J', $counter);
        $hmac = hash_hmac('sha1', $bin, $secret, true);
        $offset = ord($hmac[19]) & 0x0f;
        $value = ((ord($hmac[$offset]) & 0x7f) << 24)
            | (ord($hmac[$offset + 1]) << 16)
            | (ord($hmac[$offset + 2]) << 8)
            | ord($hmac[$offset + 3]);

        return str_pad((string) ($value % 1000000), 6, '0', STR_PAD_LEFT);
    }
}
