package ru.moonlightproject.dev.selene.migration;

import java.io.File;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

import ru.moonlightproject.dev.selene.migration.crypto.Argon2Phc;
import ru.moonlightproject.dev.selene.migration.crypto.RecoveryCodes;
import ru.moonlightproject.dev.selene.migration.crypto.SecretCipher;
import ru.moonlightproject.dev.selene.migration.crypto.Totp;

/**
 * Offline crypto/storage self-check, run by selftest.sh:
 *   java -cp build SeleneMigration selftest
 * Exits non-zero on the first failure. The XChaCha20-Poly1305 and Argon2id
 * outputs are additionally verified against PHP sodium/password_verify by
 * selftest.sh, which proves compatibility with the production verifiers.
 */
public final class SelfTest {
    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            hchacha();
            xchachaRoundTrip();
            totpRfc6238();
            argon2PhcFormat();
            recoveryFormat();
            storeRoundTrip();
            System.out.println("SELFTEST OK");
            return;
        }
        switch (args[0]) {
            case "xchacha-seal" -> xchachaSeal(args[1], args[2], args[3]);
            case "xchacha-open" -> xchachaOpen(args[1], args[2], args[3], args[4]);
            case "argon2" -> System.out.println(Argon2Phc.hash(args[1], new SecureRandom()));
            case "totp-code" -> System.out.println(Totp.hotp(hex(args[1]), Long.parseLong(args[2])));
            default -> {
                System.err.println("unknown mode " + args[0]);
                System.exit(2);
            }
        }
    }

    /** draft-irtf-cfrg-xchacha A.3.1 HChaCha20 test vector. */
    private static void hchacha() throws Exception {
        Class<?> clazz = Class.forName("ru.moonlightproject.dev.selene.migration.crypto.HChaCha20");
        var derive = clazz.getDeclaredMethod("derive", byte[].class, byte[].class);
        derive.setAccessible(true);
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) key[i] = (byte) i;
        byte[] nonce = hex("000000090000004a0000000031415927");
        byte[] out = (byte[]) derive.invoke(null, key, nonce);
        check(hex(out).equals("82413b4227b27bfed30e42508a877d73a0f9e4d58a74a853c12ec41326d3ecdc"),
                "HChaCha20 vector mismatch: " + hex(out));
        System.out.println("hchacha ok");
    }

    private static void xchachaRoundTrip() throws Exception {
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) key[i] = (byte) (0xa0 + i);
        SecretCipher cipher = new SecretCipher(key);
        byte[] secret = Totp.generateSecret(new SecureRandom());
        SecretCipher.Encrypted enc = cipher.encrypt(secret);
        byte[] back = cipher.decrypt(enc.version(), enc.nonce(), enc.ciphertext());
        check(java.util.Arrays.equals(secret, back), "XChaCha20-Poly1305 round trip mismatch");
        SecretCipher other = new SecretCipher(new byte[32]);
        boolean failed = false;
        try {
            other.decrypt(enc.version(), enc.nonce(), enc.ciphertext());
        } catch (GeneralSecurityException expected) {
            failed = true;
        }
        check(failed, "decryption with a wrong key must fail");
        check(enc.ciphertext().length == secret.length + 16, "ciphertext must be plaintext+tag");
        System.out.println("xchacha roundtrip ok");
    }

    /** RFC 6238 Appendix B, SHA-1 secret "12345678901234567890". */
    private static void totpRfc6238() {
        byte[] secret = "12345678901234567890".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        // RFC values are 8 digits; the last six must equal our 6-digit codes.
        check(Totp.hotp(secret, 59 / 30).equals("287082"), "TOTP t=59");
        check(Totp.hotp(secret, 1111111109L / 30).equals("081804"), "TOTP t=1111111109");
        check(Totp.hotp(secret, 1111111111L / 30).equals("050471"), "TOTP t=1111111111");
        check(Totp.hotp(secret, 1234567890L / 30).equals("005924"), "TOTP t=1234567890");
        check(Totp.verify(secret, "287082", 59, 30, 1, -1) == 1, "TOTP verify step");
        check(Totp.verify(secret, "287082", 59, 30, 1, 1) == -1, "TOTP replay must be rejected");
        check(Totp.verify(secret, "287082", 89, 30, 1, -1) == 1, "TOTP window -1");
        System.out.println("totp ok");
    }

    private static void argon2PhcFormat() {
        String phc = Argon2Phc.hash("correct horse battery staple", new SecureRandom());
        check(phc.startsWith("$argon2id$v=19$m=19456,t=2,p=4$"), "unexpected PHC: " + phc);
        String[] parts = phc.split("\\$");
        check(parts.length == 6 && parts[4].length() == 22 && parts[5].length() == 43, "PHC parts malformed");
        System.out.println("argon2 phc ok");
    }

    private static void recoveryFormat() {
        List<String> codes = RecoveryCodes.generate(10, new SecureRandom());
        check(codes.size() == 10, "recovery count");
        for (String c : codes) {
            check(c.matches("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{5}(-[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{5}){3}"),
                    "recovery code format: " + c);
            check(RecoveryCodes.normalize(c).length() == 20, "recovery normalize");
        }
        String h = RecoveryCodes.hash(new byte[32], codes.get(0));
        check(h.matches("[0-9a-f]{64}"), "recovery hash: " + h);
        System.out.println("recovery ok");
    }

    private static void storeRoundTrip() throws Exception {
        File tmp = File.createTempFile("selene-selftest", ".db");
        tmp.delete();
        try (MigrationStore store = new MigrationStore(tmp)) {
            check(!store.hasPassword("Alice"), "fresh db must have no account");
            store.putPassword("Alice", "$argon2id$v=19$m=19456,t=2,p=4$c2FsdHNhbHRzYWx0c2FsdA$dGFndGFndGFndGFndGFndGFndGFndGFndGFndGFndGFndGE");
            check(store.hasPassword("alice"), "putPassword/hasPassword");
            SecretCipher cipher = new SecretCipher(new byte[32]);
            byte[] secret = Totp.generateSecret(new SecureRandom());
            SecretCipher.Encrypted enc = cipher.encrypt(secret);
            List<String> codes = RecoveryCodes.generate(3, new SecureRandom());
            List<String> hashes = codes.stream().map(c -> RecoveryCodes.hash(new byte[32], c)).toList();
            store.enableTotp("Alice", enc, hashes, 1000, 42);
            check(store.hasTotp("alice"), "enableTotp");
            MigrationStore.TotpRow row = store.totp("Alice");
            check(row != null && row.version() == 1 && row.lastStep() == 42, "totp row");
            byte[] back = cipher.decrypt((byte) row.version(),
                    Base64.getDecoder().decode(row.nonceB64()), Base64.getDecoder().decode(row.ciphertextB64()));
            check(java.util.Arrays.equals(secret, back), "stored secret decrypt mismatch");
            check(store.acceptTotpStep("alice", 50), "acceptTotpStep");
            check(!store.acceptTotpStep("alice", 49), "step replay must fail");
            String dead = hashes.get(0);
            check(store.consumeRecovery("alice", dead), "consumeRecovery");
            check(!store.consumeRecovery("alice", dead), "recovery reuse must fail");
            check(store.disableTotp("alice"), "disableTotp");
            check(!store.hasTotp("alice"), "totp gone after disable");
        } finally {
            tmp.delete();
            new File(tmp.getPath() + "-wal").delete();
            new File(tmp.getPath() + "-shm").delete();
        }
        System.out.println("store ok");
    }

    /** Prints base64 ciphertext for a fixed key+nonce — verified by PHP sodium. */
    private static void xchachaSeal(String keyHex, String nonceHex, String plaintext) {
        SecretCipher cipher = new SecretCipher(hex(keyHex));
        byte[] out = cipher.sealForTest(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8), hex(nonceHex));
        System.out.println(Base64.getEncoder().encodeToString(out));
    }

    private static void xchachaOpen(String keyHex, String nonceHex, String ciphertextB64, String expected) throws Exception {
        SecretCipher cipher = new SecretCipher(hex(keyHex));
        byte[] out = cipher.decrypt((byte) 1, hex(nonceHex), Base64.getDecoder().decode(ciphertextB64));
        check(new String(out, java.nio.charset.StandardCharsets.UTF_8).equals(expected), "xchacha-open mismatch");
        System.out.println("xchacha-open ok");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            System.err.println("SELFTEST FAILED: " + message);
            System.exit(1);
        }
    }

    private static byte[] hex(String s) {
        return HexFormat.of().parseHex(s);
    }

    private static String hex(byte[] b) {
        return HexFormat.of().formatHex(b);
    }
}
