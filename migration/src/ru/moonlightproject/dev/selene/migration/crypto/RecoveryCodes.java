package ru.moonlightproject.dev.selene.migration.crypto;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Recovery codes in the Selene format: 20 characters from the unambiguous
 * alphabet, displayed as XXXXX-XXXXX-XXXXX-XXXXX, stored as
 * hex(HMAC-SHA256(masterKey, normalizedCode)) — backend/src/totp.rs.
 */
public final class RecoveryCodes {
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int CODE_LEN = 20;

    private RecoveryCodes() {}

    public static List<String> generate(int count, SecureRandom random) {
        if (count < 1 || count > 32) throw new IllegalArgumentException("invalid recovery code count");
        List<String> codes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            StringBuilder raw = new StringBuilder(CODE_LEN);
            for (int j = 0; j < CODE_LEN; j++) raw.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            codes.add(raw.substring(0, 5) + "-" + raw.substring(5, 10) + "-" + raw.substring(10, 15) + "-" + raw.substring(15));
        }
        return codes;
    }

    public static String normalize(String code) {
        StringBuilder normalized = new StringBuilder(code.length());
        for (char c : code.toCharArray()) {
            if (c == '-' || Character.isWhitespace(c)) continue;
            normalized.append(Character.toUpperCase(c));
        }
        String result = normalized.toString();
        if (result.length() != CODE_LEN || !result.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0)) {
            throw new IllegalArgumentException("invalid recovery code");
        }
        return result;
    }

    /** hex(lowercase) HMAC-SHA256 hash of the normalized code, as stored. */
    public static String hash(byte[] masterKey, String code) {
        String normalized = normalize(code);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(masterKey, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("recovery code hashing failed", e);
        }
    }
}
