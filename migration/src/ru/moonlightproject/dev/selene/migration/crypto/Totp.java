package ru.moonlightproject.dev.selene.migration.crypto;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * RFC 6238 TOTP / RFC 4226 HOTP, SHA-1, 6 digits — identical to
 * backend/src/totp.rs (verify window and per-step replay guard live in the
 * caller/storage layer).
 */
public final class Totp {
    private Totp() {}

    public static byte[] generateSecret(SecureRandom random) {
        byte[] secret = new byte[20];
        random.nextBytes(secret);
        return secret;
    }

    /** The matched counter step, or -1 when the code does not verify. */
    public static long verify(byte[] secret, String code, long unixSeconds, int period, int window, long lastStep) {
        if (secret == null || secret.length == 0 || code == null || code.length() != 6 || !code.chars().allMatch(Character::isDigit)) {
            return -1;
        }
        long current = unixSeconds / period;
        for (long offset = -window; offset <= window; offset++) {
            long step = current + offset;
            if (step < 0 || (lastStep >= 0 && step <= lastStep)) continue;
            if (constantTimeEquals(hotp(secret, step), code)) return step;
        }
        return -1;
    }

    public static String hotp(byte[] secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] counter = new byte[8];
            for (int i = 7; i >= 0; i--) {
                counter[i] = (byte) step;
                step >>>= 8;
            }
            byte[] digest = mac.doFinal(counter);
            int offset = digest[19] & 0x0f;
            int binary = ((digest[offset] & 0x7f) << 24)
                    | ((digest[offset + 1] & 0xff) << 16)
                    | ((digest[offset + 2] & 0xff) << 8)
                    | (digest[offset + 3] & 0xff);
            return String.format(java.util.Locale.ROOT, "%06d", binary % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HOTP failed", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) diff |= a.charAt(i) ^ b.charAt(i);
        return diff == 0;
    }

    /** Base32 (RFC 4648) without padding — the format authenticator apps expect. */
    public static String base32(byte[] data) {
        StringBuilder out = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0, bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append("ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".charAt((buffer >>> (bits - 5)) & 31));
                bits -= 5;
            }
        }
        if (bits > 0) out.append("ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".charAt((buffer << (5 - bits)) & 31));
        return out.toString();
    }
}
