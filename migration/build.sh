#!/usr/bin/env bash
# Builds selene-migration.jar without Gradle: downloads pinned deps, compiles
# with javac, merges everything into one jar. Requires JDK 21+ and curl.
set -euo pipefail
cd "$(dirname "$0")"

DEPS_DIR=.deps
BUILD_DIR=build
OUT=selene-migration.jar

PAPER_REPO=https://repo.papermc.io/repository/maven-public
CENTRAL=https://repo1.maven.org/maven2

BCPROV=$DEPS_DIR/bcprov-jdk18on-1.80.jar
SQLITE=$DEPS_DIR/sqlite-jdbc-3.50.3.0.jar
ZXING=$DEPS_DIR/core-3.5.4.jar
AUTHME=libs/authme-6.0.0.jar
PAPER_API=$DEPS_DIR/paper-api.jar

mkdir -p "$DEPS_DIR"

fetch() {
    local url=$1 dest=$2
    [[ -f $dest ]] && return 0
    echo "[deps] $url"
    curl -fsSL --retry 3 -o "$dest.tmp" "$url"
    mv "$dest.tmp" "$dest"
}

# Paper API snapshot resolves through maven-metadata.
if [[ ! -f $PAPER_API ]]; then
    meta=$DEPS_DIR/paper-api-metadata.xml
    fetch "$PAPER_REPO/io/papermc/paper/paper-api/1.21.8-R0.1-SNAPSHOT/maven-metadata.xml" "$meta"
    ts=$(grep -oP '<timestamp>\K[^<]+' "$meta" | head -1)
    bn=$(grep -oP '<buildNumber>\K[^<]+' "$meta" | head -1)
    [[ -z $ts || -z $bn ]] && { echo "cannot resolve paper-api snapshot"; exit 1; }
    fetch "$PAPER_REPO/io/papermc/paper/paper-api/1.21.8-R0.1-SNAPSHOT/paper-api-1.21.8-R0.1-$ts-$bn.jar" "$PAPER_API"
fi
fetch "$CENTRAL/org/bouncycastle/bcprov-jdk18on/1.80/bcprov-jdk18on-1.80.jar" "$BCPROV"
fetch "$CENTRAL/org/xerial/sqlite-jdbc/3.50.3.0/sqlite-jdbc-3.50.3.0.jar" "$SQLITE"
fetch "$CENTRAL/com/google/zxing/core/3.5.4/core-3.5.4.jar" "$ZXING"
# Compile-time API deps not bundled inside paper-api.
ADVENTURE=$DEPS_DIR/adventure-api-4.24.0.jar
ADVKEY=$DEPS_DIR/adventure-key-4.24.0.jar
EXAM=$DEPS_DIR/examination-api-1.3.0.jar
BUNGEE=$DEPS_DIR/bungeecord-chat-1.21.jar
fetch "$CENTRAL/net/kyori/adventure-api/4.24.0/adventure-api-4.24.0.jar" "$ADVENTURE"
GUAVA=$DEPS_DIR/guava-33.3.1-jre.jar
fetch "$CENTRAL/com/google/guava/guava/33.3.1-jre/guava-33.3.1-jre.jar" "$GUAVA"
fetch "$CENTRAL/net/kyori/adventure-key/4.24.0/adventure-key-4.24.0.jar" "$ADVKEY"
fetch "$CENTRAL/net/kyori/examination-api/1.3.0/examination-api-1.3.0.jar" "$EXAM"
fetch "$PAPER_REPO/net/md-5/bungeecord-chat/1.21-R0.2-deprecated%2Bbuild.21/bungeecord-chat-1.21-R0.2-deprecated%2Bbuild.21.jar" "$BUNGEE" \
    || fetch "https://oss.sonatype.org/content/repositories/snapshots/net/md-5/bungeecord-chat/1.21-R0.2-deprecated%2Bbuild.21/bungeecord-chat-1.21-R0.2-deprecated%2Bbuild.21.jar" "$BUNGEE"
[[ -f $AUTHME ]] || { echo "missing $AUTHME"; exit 1; }

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/classes" "$BUILD_DIR/fat"

echo "[javac] compiling"
javac --release 21 -encoding UTF-8 -nowarn \
    -cp "$PAPER_API:$AUTHME:$BCPROV:$SQLITE:$ZXING:$ADVENTURE:$ADVKEY:$EXAM:$BUNGEE:$GUAVA" \
    -d "$BUILD_DIR/classes" \
    $(find src -name '*.java')

cp resources/plugin.yml resources/config.yml "$BUILD_DIR/classes/"

# Merge dependency jars (unsigned: drop signatures and module descriptors).
for jar in "$BCPROV" "$SQLITE" "$ZXING"; do
    unzip -o -q "$jar" -d "$BUILD_DIR/fat" \
        -x 'META-INF/*.SF' 'META-INF/*.RSA' 'META-INF/*.DSA' 'META-INF/versions/*' 'module-info.class' 'META-INF/MANIFEST.MF'
done
cp -r "$BUILD_DIR/classes/." "$BUILD_DIR/fat/"

jar --create --file "$OUT" -C "$BUILD_DIR/fat" .
echo "[done] $OUT ($(du -h "$OUT" | cut -f1))"
