package ru.moonlightproject.dev.selene.migration.crypto;

import java.util.Arrays;

/**
 * HChaCha20 (draft-irtf-cfrg-xchacha): derives the 32-byte subkey used by
 * XChaCha20/XChaCha20-Poly1305 from a 32-byte key and the first 16 bytes of a
 * 24-byte nonce. Matches the construction used by chacha20poly1305 in Rust.
 */
final class HChaCha20 {
    private static final int[] SIGMA = {0x61707865, 0x3320646e, 0x79622d32, 0x6b206574};

    private HChaCha20() {}

    static byte[] derive(byte[] key, byte[] nonce16) {
        if (key == null || key.length != 32) throw new IllegalArgumentException("HChaCha20 key must be 32 bytes");
        if (nonce16 == null || nonce16.length != 16) throw new IllegalArgumentException("HChaCha20 nonce must be 16 bytes");
        int[] state = new int[16];
        state[0] = SIGMA[0];
        state[1] = SIGMA[1];
        state[2] = SIGMA[2];
        state[3] = SIGMA[3];
        for (int i = 0; i < 8; i++) state[4 + i] = littleEndian(key, i * 4);
        for (int i = 0; i < 4; i++) state[12 + i] = littleEndian(nonce16, i * 4);
        for (int i = 0; i < 10; i++) {
            quarterRound(state, 0, 4, 8, 12);
            quarterRound(state, 1, 5, 9, 13);
            quarterRound(state, 2, 6, 10, 14);
            quarterRound(state, 3, 7, 11, 15);
            quarterRound(state, 0, 5, 10, 15);
            quarterRound(state, 1, 6, 11, 12);
            quarterRound(state, 2, 7, 8, 13);
            quarterRound(state, 3, 4, 9, 14);
        }
        byte[] out = new byte[32];
        int[] words = {state[0], state[1], state[2], state[3], state[12], state[13], state[14], state[15]};
        for (int i = 0; i < 8; i++) storeLittleEndian(out, i * 4, words[i]);
        Arrays.fill(state, 0);
        return out;
    }

    private static void quarterRound(int[] s, int a, int b, int c, int d) {
        s[a] += s[b]; s[d] ^= s[a]; s[d] = Integer.rotateLeft(s[d], 16);
        s[c] += s[d]; s[b] ^= s[c]; s[b] = Integer.rotateLeft(s[b], 12);
        s[a] += s[b]; s[d] ^= s[a]; s[d] = Integer.rotateLeft(s[d], 8);
        s[c] += s[d]; s[b] ^= s[c]; s[b] = Integer.rotateLeft(s[b], 7);
    }

    private static int littleEndian(byte[] in, int off) {
        return (in[off] & 0xff) | ((in[off + 1] & 0xff) << 8) | ((in[off + 2] & 0xff) << 16) | (in[off + 3] << 24);
    }

    private static void storeLittleEndian(byte[] out, int off, int value) {
        out[off] = (byte) value;
        out[off + 1] = (byte) (value >>> 8);
        out[off + 2] = (byte) (value >>> 16);
        out[off + 3] = (byte) (value >>> 24);
    }
}
