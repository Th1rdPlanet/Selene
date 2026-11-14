package ru.moonlightproject.dev.selene.migration.crypto;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/**
 * Argon2id password hashing in the PHC string format the Selene backend stores
 * and verifies ($argon2id$v=19$m=19456,t=2,p=4$...), OWASP baseline identical to
 * backend/src/service.rs.
 */
public final class Argon2Phc {
    public static final int MEMORY_KIB = 19456;
    public static final int ITERATIONS = 2;
    public static final int LANES = 4;
    private static final int SALT_LEN = 16;
    private static final int HASH_LEN = 32;

    private Argon2Phc() {}

    public static String hash(String password, SecureRandom random) {
        byte[] salt = new byte[SALT_LEN];
        random.nextBytes(salt);
        return hash(password, salt);
    }

    static String hash(String password, byte[] salt) {
        if (salt == null || salt.length == 0 || salt.length > 1024) {
            throw new IllegalArgumentException("invalid salt");
        }
        Argon2Parameters params = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(MEMORY_KIB)
                .withIterations(ITERATIONS)
                .withParallelism(LANES)
                .withSalt(salt)
                .build();
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(params);
        byte[] out = new byte[HASH_LEN];
        byte[] passwordBytes = password.getBytes(StandardCharsets.UTF_8);
        try {
            generator.generateBytes(passwordBytes, out);
        } finally {
            Arrays.fill(passwordBytes, (byte) 0);
        }
        Base64.Encoder b64 = Base64.getEncoder().withoutPadding();
        return "$argon2id$v=19$m=" + MEMORY_KIB + ",t=" + ITERATIONS + ",p=" + LANES
                + "$" + b64.encodeToString(salt) + "$" + b64.encodeToString(out);
    }
}
