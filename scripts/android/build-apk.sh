#!/usr/bin/env bash
# LightFuse HDR Camera: APK bauen unter Fedora (und anderen Linux-Systemen)
#   --check    zeigt, was fehlt
#   --setup    richtet JDK 21 und Android-SDK ein (einmalig)
#   --test     führt die Unit-Tests aus
#   (ohne)     baut die APK nach ~/lightfuse-out
#   --install  installiert die APK per USB auf das Handy
#   --version  gibt die Version aus app/build.gradle aus
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
# Version kommt aus app/build.gradle, damit sie nie von Hand nachgezogen werden muss
VERSION="$(sed -n 's/^[[:space:]]*versionName[[:space:]]*"\([^"]*\)".*/\1/p' "$ROOT/app/build.gradle" | head -1)"
[ -n "$VERSION" ] || { echo "versionName in app/build.gradle nicht gefunden"; exit 1; }
TOOLS="$HOME/.openbracket-tools"
KEYDIR="$HOME/.openbracket-android"
OUT="$HOME/lightfuse-out"
APK="$OUT/LightFuse-$VERSION.apk"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
SDK_URLS="https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"

ok()   { printf '  \342\234\224 %s\n' "$*"; }
miss() { printf '  \342\234\226 %s\n' "$*"; }
step() { printf '\n\342\226\266 %s\n' "$*"; }

java_major() { # gibt die Hauptversion des übergebenen java aus
    "$1" -version 2>&1 | awk -F'"' '/version/ {split($2,a,"."); print (a[1]=="1")?a[2]:a[1]; exit}'
}

find_jdk() {
    local c m
    for c in "${JAVA_HOME:-}" "$TOOLS/jdk-21" /usr/lib/jvm/java-21-openjdk /usr/lib/jvm/java-17-openjdk /usr/lib/jvm/temurin-21-jdk; do
        [ -n "$c" ] && [ -x "$c/bin/javac" ] || continue
        m="$(java_major "$c/bin/java")"
        if [ "$m" -ge 17 ] && [ "$m" -le 21 ]; then echo "$c"; return 0; fi
    done
    return 1
}

check() {
    local fail=0 c
    step "Prüfung"
    for c in curl unzip python3; do
        if command -v "$c" >/dev/null; then ok "$c"; else miss "$c fehlt: sudo dnf install $c"; fail=1; fi
    done
    if J="$(find_jdk)"; then ok "JDK $(java_major "$J/bin/java") in $J"; else miss "JDK 17 bis 21 fehlt (--setup lädt Temurin 21)"; fail=1; fi
    if [ -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then ok "Android-SDK in $SDK"; else miss "Android-SDK fehlt (--setup)"; fail=1; fi
    if [ -d "$SDK/platforms/android-35" ]; then ok "Plattform 35"; else miss "Plattform 35 fehlt (--setup)"; fail=1; fi
    if [ -d "$SDK/build-tools/35.0.0" ]; then ok "Build-Tools 35"; else miss "Build-Tools 35 fehlen (--setup)"; fail=1; fi
    if command -v adb >/dev/null || [ -x "$SDK/platform-tools/adb" ]; then ok "adb"; else miss "adb fehlt (--setup)"; fi
    return $fail
}

setup_jdk() {
    find_jdk >/dev/null && return 0
    step "Lade Eclipse Temurin 21 nach $TOOLS/jdk-21"
    local arch
    case "$(uname -m)" in x86_64) arch=x64;; aarch64) arch=aarch64;; *) echo "Unbekannte Architektur $(uname -m)"; exit 1;; esac
    mkdir -p "$TOOLS"
    local meta="$TOOLS/jdk.json"
    curl -fsSL -o "$meta" "https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=$arch&image_type=jdk&os=linux&vendor=eclipse"
    local link sum
    link="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))[0]["binary"]["package"]["link"])' "$meta")"
    sum="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))[0]["binary"]["package"]["checksum"])' "$meta")"
    curl -fL --progress-bar -o "$TOOLS/jdk.tar.gz" "$link"
    echo "$sum  $TOOLS/jdk.tar.gz" | sha256sum -c -
    rm -rf "$TOOLS/jdk-21" "$TOOLS/jdk-tmp"
    mkdir -p "$TOOLS/jdk-tmp"
    tar -xzf "$TOOLS/jdk.tar.gz" -C "$TOOLS/jdk-tmp" --strip-components=1
    mv "$TOOLS/jdk-tmp" "$TOOLS/jdk-21"
    rm -f "$TOOLS/jdk.tar.gz" "$meta"
}

setup_sdk() {
    export JAVA_HOME; JAVA_HOME="$(find_jdk)"
    if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
        step "Lade Android-Kommandozeilenwerkzeuge nach $SDK"
        mkdir -p "$SDK/cmdline-tools" "$TOOLS"
        local got=0 u
        for u in $SDK_URLS; do
            if curl -fL --progress-bar -o "$TOOLS/cmdline.zip" "$u"; then got=1; break; fi
        done
        [ "$got" = 1 ] || { echo "Download fehlgeschlagen. Aktuelle Adresse: developer.android.com/studio#command-tools"; exit 1; }
        rm -rf "$SDK/cmdline-tools/latest" "$TOOLS/cmdline"
        unzip -q "$TOOLS/cmdline.zip" -d "$TOOLS/cmdline"
        mv "$TOOLS/cmdline/cmdline-tools" "$SDK/cmdline-tools/latest"
        rm -rf "$TOOLS/cmdline" "$TOOLS/cmdline.zip"
    fi
    step "Installiere Plattform 35 und Build-Tools"
    local sm="$SDK/cmdline-tools/latest/bin/sdkmanager"
    set +o pipefail; yes | "$sm" --licenses >/dev/null; set -o pipefail
    "$sm" "platforms;android-35" "build-tools;35.0.0" "platform-tools"
}

ensure_key() {
    mkdir -p "$KEYDIR"; chmod 700 "$KEYDIR"
    if [ ! -f "$KEYDIR/pass" ]; then
        python3 -c 'import secrets; print(secrets.token_urlsafe(24))' > "$KEYDIR/pass"
        chmod 600 "$KEYDIR/pass"
    fi
    if [ ! -f "$KEYDIR/test.jks" ]; then
        step "Erzeuge Test-Schlüssel in $KEYDIR (aufbewahren: Updates brauchen denselben Schlüssel)"
        "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYDIR/test.jks" -alias openbracket -keyalg RSA -keysize 3072 \
            -validity 10000 -storepass "$(cat "$KEYDIR/pass")" -keypass "$(cat "$KEYDIR/pass")" -dname "CN=LightFuse Test" >/dev/null 2>&1
    fi
}

gradle_env() {
    export JAVA_HOME; JAVA_HOME="$(find_jdk)" || { echo "JDK fehlt: zuerst --setup"; exit 1; }
    export ANDROID_HOME="$SDK"
    [ -d "$SDK/platforms/android-35" ] || { echo "Android-SDK fehlt: zuerst --setup"; exit 1; }
    chmod +x "$ROOT/gradlew"
}

build() {
    gradle_env
    ensure_key
    step "Baue LightFuse $VERSION (beim ersten Mal einige Minuten)"
    cd "$ROOT"
    OB_KEYSTORE="$KEYDIR/test.jks" OB_KEYPASS="$(cat "$KEYDIR/pass")" ./gradlew --no-daemon :app:assembleRelease
    mkdir -p "$OUT"
    cp app/build/outputs/apk/release/app-release.apk "$APK"
    step "Fertig: $APK"
    sha256sum "$APK"
}

run_tests() {
    gradle_env
    cd "$ROOT"
    ./gradlew --no-daemon :app:testDebugUnitTest --tests 'org.openbracket.core.*'
    # Ergebnis aus den JUnit-Berichten, Gradle zeigt es sonst nicht an
    python3 - "$ROOT/app/build/test-results/testDebugUnitTest" <<'PY'
import glob, sys, xml.etree.ElementTree as E
t = f = e = s = 0
for x in glob.glob(sys.argv[1] + "/*.xml"):
    r = E.parse(x).getroot()
    t += int(r.get("tests", 0)); f += int(r.get("failures", 0)); e += int(r.get("errors", 0)); s += int(r.get("skipped", 0))
print(f"Tests run: {t}, Failures: {f}, Errors: {e}, Skipped: {s}")
sys.exit(1 if f or e or t == 0 else 0)
PY
}

install_apk() {
    [ -f "$APK" ] || { echo "Keine APK gefunden: zuerst ohne Parameter bauen"; exit 1; }
    local adb=adb
    command -v adb >/dev/null || adb="$SDK/platform-tools/adb"
    "$adb" install -r "$APK"
}

case "${1:-}" in
    --check)   check ;;
    --setup)   setup_jdk; setup_sdk; check ;;
    --test)    run_tests ;;
    --install) install_apk ;;
    --version) echo "$VERSION" ;;
    "")        build ;;
    *)         sed -n 2,8p "$0"; exit 1 ;;
esac
