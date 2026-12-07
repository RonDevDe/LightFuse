#!/usr/bin/env bash
# LightFuse HDR Camera: bauen, testen, prüfen und abliefern in einem Lauf.
#
# Die Version kommt aus app/build.gradle. Geprüft, kopiert und versandt wird immer genau die
# APK, die in diesem Lauf gebaut wurde. Passen versionName oder versionCode der APK nicht zu
# app/build.gradle, bricht das Skript ab, bevor etwas kopiert oder versandt wird.
#
# Stufen: check, apk-build, unit-tests, dependencies, apk-verify, deliver, telegram-apk
#
# Einstellbar über Umgebungsvariablen:
#   LF_DELIVER_DIR  Zielordner für die fertige APK   (Standard: ./out neben diesem Paket)
#   LF_LOG_DIR      Ordner für die Protokolle        (Standard: ./build-run/logs)
#   ANDROID_HOME    Android-SDK                      (Standard: ~/Android/Sdk)
#   TG_NOTIFY       Pfad zu tg_notify.sh; ohne Angabe wird tg_notify.sh im PATH gesucht.
#                   Fehlt es, wird die Telegram-Stufe übersprungen.
#   LF_SKIP_TELEGRAM=1  Telegram-Stufe immer überspringen
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
BUILD="$ROOT/scripts/android/build-apk.sh"
VERSION="$("$BUILD" --version)"
CODE="$(sed -n 's/^[[:space:]]*versionCode[[:space:]]*\([0-9]*\).*/\1/p' "$ROOT/app/build.gradle" | head -1)"
DASHED="$(echo "$VERSION" | tr '.' '-')"
APK="$HOME/lightfuse-out/LightFuse-$VERSION.apk"
DELIVER="${LF_DELIVER_DIR:-$(dirname "$ROOT")/out}"
LOGS="${LF_LOG_DIR:-$ROOT/build-run/logs}"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
mkdir -p "$LOGS" "$DELIVER"

stage() { # stage <name> <command...>: läuft mit Protokoll, Abbruch bei Fehler
    local name="$1"; shift
    local start; start="$(date '+%H:%M:%S')"
    printf '\n\342\226\266 %s (%s)\n' "$name" "$start"
    if "$@" 2>&1 | tee "$LOGS/$name.log"; then
        printf '  \342\234\224 %s fertig um %s\n' "$name" "$(date '+%H:%M:%S')"
    else
        printf '  \342\234\226 %s fehlgeschlagen, Protokoll: %s\n' "$name" "$LOGS/$name.log"
        exit 1
    fi
}

tool() { # neuestes Werkzeug aus den Build-Tools
    local t
    t="$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1)"
    [ -n "$t" ] && [ -x "$t$1" ] && { echo "$t$1"; return 0; }
    command -v "$1" || { echo "$1 nicht gefunden" >&2; return 1; }
}

build_fresh() {
    rm -f "$APK" # nie eine alte Datei weiterreichen
    "$BUILD"
    [ -f "$APK" ] || { echo "APK fehlt: $APK"; return 1; }
}

dependencies() {
    cd "$ROOT" && ./gradlew --no-daemon -q :app:dependencies --configuration releaseRuntimeClasspath | grep -E '^[+\\| ]' | sed 's/^[+\\| -]*//' | sort -u
}

verify() {
    echo "APK: $APK"
    "$(tool apksigner)" verify --verbose --print-certs "$APK"
    "$(tool zipalign)" -c -p 4 "$APK" && echo "zipalign OK"
    local badge
    badge="$("$(tool aapt)" dump badging "$APK" | head -1)"
    echo "$badge"
    echo "$badge" | grep -q "versionCode='$CODE'" || { echo "versionCode passt nicht zu app/build.gradle ($CODE)"; return 1; }
    echo "$badge" | grep -q "versionName='$VERSION'" || { echo "versionName passt nicht zu app/build.gradle ($VERSION)"; return 1; }
    sha256sum "$APK"
}

deliver() {
    cp "$APK" "$DELIVER/LightFuse-$VERSION.apk"
    cp "$APK" "$DELIVER/LightFuse-V$DASHED.apk"
    local a b
    a="$(sha256sum "$APK" | cut -d' ' -f1)"
    b="$(sha256sum "$DELIVER/LightFuse-V$DASHED.apk" | cut -d' ' -f1)"
    [ "$a" = "$b" ] || { echo "Kopie weicht ab"; return 1; }
    echo "Abgelegt: $DELIVER/LightFuse-$VERSION.apk und LightFuse-V$DASHED.apk ($a)"
}

telegram() {
    local tg="${TG_NOTIFY:-$(command -v tg_notify.sh || true)}"
    if [ "${LF_SKIP_TELEGRAM:-0}" = 1 ] || [ -z "$tg" ] || [ ! -x "$tg" ]; then
        echo "Telegram übersprungen (tg_notify.sh nicht gefunden oder abgeschaltet)"
        return 0
    fi
    "$tg" "LightFuse $VERSION (versionCode $CODE), SHA-256 $(sha256sum "$APK" | cut -c1-16)…" "$DELIVER/LightFuse-$VERSION.apk"
}

echo "LightFuse $VERSION, versionCode $CODE"
stage check "$BUILD" --check
stage apk-build build_fresh
stage unit-tests "$BUILD" --test
stage dependencies dependencies
stage apk-verify verify
stage deliver deliver
stage telegram-apk telegram
printf '\nFertig: LightFuse %s in %s\n' "$VERSION" "$DELIVER"
