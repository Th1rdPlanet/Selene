#!/usr/bin/env bash
# Compiles the plugin classes and runs the offline self-test. When PHP with
# sodium is available it additionally cross-verifies the XChaCha20-Poly1305
# output and the Argon2id PHC string — the same primitives the Selene backend
# (Rust chacha20poly1305/argon2) and the Azuriom plugin (sodium/password_verify)
# use in production.
set -euo pipefail
cd "$(dirname "$0")"
./build.sh

CP=$(mktemp -d)
javac --release 21 -encoding UTF-8 -nowarn -d "$CP" \
    -cp "selene-migration.jar" \
    src/ru/moonlightproject/dev/selene/migration/SelfTest.java

MAIN=ru.moonlightproject.dev.selene.migration.SelfTest
java -cp "$CP:selene-migration.jar" "$MAIN"

if command -v php >/dev/null 2>&1 && php -r 'exit(function_exists("sodium_crypto_aead_xchacha20poly1305_ietf_encrypt")?0:1);'; then
    KEY=000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f
    NONCE=000000090000004a00000000314159270000000000000000
    # Java -> PHP
    JAVA_CT=$(java -cp "$CP:selene-migration.jar" "$MAIN" xchacha-seal "$KEY" "$NONCE" "selene-totp-secret-1234")
    PHP_PT=$(php -r 'echo sodium_crypto_aead_xchacha20poly1305_ietf_decrypt(base64_decode($argv[1]), "", hex2bin($argv[2]), hex2bin($argv[3]));' "$JAVA_CT" "$NONCE" "$KEY")
    [[ "$PHP_PT" == "selene-totp-secret-1234" ]] || { echo "SELFTEST FAILED: PHP cannot open Java ciphertext"; exit 1; }
    # PHP -> Java
    PHP_CT=$(php -r 'echo base64_encode(sodium_crypto_aead_xchacha20poly1305_ietf_encrypt("selene-totp-secret-1234", "", hex2bin($argv[1]), hex2bin($argv[2])));' "$NONCE" "$KEY")
    java -cp "$CP:selene-migration.jar" "$MAIN" xchacha-open "$KEY" "$NONCE" "$PHP_CT" "selene-totp-secret-1234"
    # Argon2id PHC -> PHP password_verify
    PHC=$(java -cp "$CP:selene-migration.jar" "$MAIN" argon2 "correct horse battery staple")
    php -r 'exit(password_verify("correct horse battery staple", $argv[1]) ? 0 : 1);' "$PHC" \
        || { echo "SELFTEST FAILED: PHP cannot verify Java argon2"; exit 1; }
    echo "PHP cross-checks OK"
else
    echo "php+sodium not found — skipped cross-implementation checks"
fi
rm -rf "$CP"
echo "ALL OK"
