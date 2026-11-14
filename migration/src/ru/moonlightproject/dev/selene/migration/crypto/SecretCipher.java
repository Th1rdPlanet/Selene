package ru.moonlightproject.dev.selene.migration.crypto;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import org.bouncycastle.crypto.modes.ChaCha20Poly1305;
import org.bouncycastle.crypto.params.AEADParameters;
import org.bouncycastle.crypto.params.KeyParameter;

/**
 * XChaCha20-Poly1305 with the exact wire format of the Selene backend
 * (chacha20poly1305::XChaCha20Poly1305): a random 24-byte nonce, ciphertext plus
 * a 16-byte Poly1305 tag appended, no associated data.
 */
public final class SecretCipher {
    private static final int NONCE_LEN = 24;
    private static final int TAG_BITS = 128;

    private final byte[] key;
    private final SecureRandom random = new SecureRandom();

    public SecretCipher(byte[] key) {
        if (key == null || key.length != 32) throw new IllegalArgumentException("TOTP master key must be 32 bytes");
        this.key = key;
    }

    /** Returns {version, nonce[24], ciphertext+tag}. */
    public Encrypted encrypt(byte[] plaintext) {
        if (plaintext == null || plaintext.length == 0 || plaintext.length > 128) {
            throw new IllegalArgumentException("invalid TOTP secret size");
        }
        byte[] nonce = new byte[NONCE_LEN];
        random.nextBytes(nonce);
        return new Encrypted((byte) 1, nonce, sealForTest(plaintext, nonce));
    }

    public byte[] decrypt(byte version, byte[] nonce, byte[] ciphertext) throws GeneralSecurityException {
        if (version != 1) throw new GeneralSecurityException("unsupported encryption version");
        if (nonce == null || nonce.length != NONCE_LEN || ciphertext == null || ciphertext.length < 16) {
            throw new GeneralSecurityException("invalid encrypted payload");
        }
        ChaCha20Poly1305 engine = engine(nonce);
        engine.init(false, params(nonce));
        byte[] out = new byte[engine.getOutputSize(ciphertext.length)];
        int len = engine.processBytes(ciphertext, 0, ciphertext.length, out, 0);
        try {
            len += engine.doFinal(out, len);
        } catch (Exception e) {
            throw new GeneralSecurityException("TOTP secret decryption failed", e);
        }
        return Arrays.copyOf(out, len);
    }

    /** Seals with a caller-chosen nonce — used for deterministic vector tests. */
    public byte[] sealForTest(byte[] plaintext, byte[] nonce) {
        ChaCha20Poly1305 engine = engine(nonce);
        try {
            engine.init(true, params(nonce));
            byte[] out = new byte[engine.getOutputSize(plaintext.length)];
            int len = engine.processBytes(plaintext, 0, plaintext.length, out, 0);
            len += engine.doFinal(out, len);
            return Arrays.copyOf(out, len);
        } catch (Exception e) {
            throw new IllegalStateException("TOTP secret encryption failed", e);
        }
    }

    private ChaCha20Poly1305 engine(byte[] nonce) {
        return new ChaCha20Poly1305();
    }

    private AEADParameters params(byte[] nonce) {
        byte[] subkey = HChaCha20.derive(key, Arrays.copyOf(nonce, 16));
        try {
            // XChaCha: IETF ChaCha20-Poly1305 nonce = 4 zero bytes || nonce[16..24].
            byte[] ietfNonce = new byte[12];
            System.arraycopy(nonce, 16, ietfNonce, 4, 8);
            return new AEADParameters(new KeyParameter(subkey), TAG_BITS, ietfNonce);
        } finally {
            Arrays.fill(subkey, (byte) 0);
        }
    }

    public record Encrypted(byte version, byte[] nonce, byte[] ciphertext) {}
}
