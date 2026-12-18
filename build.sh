#!/usr/bin/env bash
# Build do APK "Roda no meu PC?" sem Gradle:
#   aapt2 (recursos+manifesto) -> javac -> d8 (dex) -> zipalign -> apksigner (debug)
#
# Pré-requisitos (instalados fora do projeto, em ~/workspace/tools):
#   - JDK 17 (Temurin)            -> ~/workspace/tools/jdk
#   - Android platform 34         -> ~/workspace/tools/android-sdk/platforms/android-34
#   - Android build-tools 34.0.0  -> ~/workspace/tools/android-sdk/build-tools/34.0.0
# Ajuste JAVA_HOME / ANDROID_SDK abaixo se os seus caminhos forem outros.
# CHECKLIST DE BUMP DE VERSÃO (fazer TODOS, na mesma mudança):
#   1. AndroidManifest.xml  -> android:versionCode (+1) e android:versionName
#   2. build.sh             -> --version-code e --version-name (iguais ao manifesto)
#   3. assets/index.html    -> APP_VERSION, rótulo "VERSÃO ATUAL", rodapé e
#                              nova entrada nas notas da aba Atualizações
#   4. README.md            -> linha "Versão atual"
#   NÃO existe constante de versão no Java: a checagem de atualização lê o
#   versionName instalado via PackageManager (MainActivity.currentVersion()).
#   Constante manual foi a causa do loop de aviso na v2.0.1 — não recriar.
set -euo pipefail

cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk}"
ANDROID_SDK="${ANDROID_SDK:-$HOME/workspace/tools/android-sdk}"
BT="$ANDROID_SDK/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_SDK/platforms/android-34/android.jar"
OUT_DIR="${OUT_DIR:-$HOME/workspace/your_files/roda-no-meu-pc-apk}"
KEYSTORE="${KEYSTORE:-$HOME/workspace/tools/debug.keystore}"

export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

rm -rf build
mkdir -p build/compiled build/classes build/dex "$OUT_DIR"

echo "== aapt2 compile (recursos) =="
"$BT/aapt2" compile --dir res -o build/compiled/res.zip

echo "== aapt2 link (manifesto + assets) =="
"$BT/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  -A assets \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code 6 --version-name 2.0.2 \
  -o build/unsigned.apk \
  build/compiled/res.zip

echo "== javac =="
find src -name '*.java' > build/sources.txt
javac -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" \
  -d build/classes @build/sources.txt

echo "== d8 (dex) =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 24 \
  --output build/dex \
  $(find build/classes -name '*.class')

echo "== empacotar classes.dex =="
cp build/unsigned.apk build/with-dex.apk
(cd build/dex && zip -q ../with-dex.apk classes.dex)

echo "== zipalign =="
"$BT/zipalign" -f 4 build/with-dex.apk build/aligned.apk

if [ ! -f "$KEYSTORE" ]; then
  echo "== gerando chave debug =="
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi

echo "== apksigner (debug) =="
"$BT/apksigner" sign \
  --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT_DIR/RodaNoMeuPC.apk" \
  build/aligned.apk

echo "== verificação =="
"$BT/apksigner" verify --verbose "$OUT_DIR/RodaNoMeuPC.apk" > build/verify.txt
sed -n '1,5p' build/verify.txt
"$BT/aapt2" dump badging "$OUT_DIR/RodaNoMeuPC.apk" > build/badging.txt
sed -n '1,8p' build/badging.txt
ls -lh "$OUT_DIR/RodaNoMeuPC.apk"
sha256sum "$OUT_DIR/RodaNoMeuPC.apk"
echo "OK: $OUT_DIR/RodaNoMeuPC.apk"
