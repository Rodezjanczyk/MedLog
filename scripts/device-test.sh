#!/usr/bin/env bash
# Device-test helper for the "tester" Claude session running on the maintainer's PC (phone on adb).
# Everything lands in device-reports/<run>/ so the cloud session can read it from git.
#
#   ./scripts/device-test.sh start [name]   new run dir (prints it); later commands append to the latest run
#   ./scripts/device-test.sh install        build debug APK + install (pl.medlog.debug)
#   ./scripts/device-test.sh shot <name>    screenshot  -> <run>/<name>.png
#   ./scripts/device-test.sh ui <name>      UI tree (texts, bounds) -> <run>/<name>.xml   (cheaper than a screenshot)
#   ./scripts/device-test.sh tap "<text>"   tap the first element whose text/content-desc matches exactly
#   ./scripts/device-test.sh log            app + crash logcat -> <run>/logcat.txt
#   ./scripts/device-test.sh alarms         scheduled alarms of the app -> <run>/alarms.txt
#   ./scripts/device-test.sh notif          posted notifications of the app -> <run>/notifications.txt
#   ./scripts/device-test.sh claim          copy the last generated claim (PDF + photos) -> <run>/claim/
#   ./scripts/device-test.sh font <scale>   system font scale (1.0 normal, 1.3 large)
set -euo pipefail

cd "$(dirname "$0")/.."

SDK="${ANDROID_SDK_ROOT:-${LOCALAPPDATA:-$HOME}/Android/Sdk}"
ADB="${ADB:-$SDK/platform-tools/adb}"
command -v "$ADB" >/dev/null 2>&1 || ADB=adb
PKG="pl.medlog.debug"
ROOT="device-reports"

latest_run() { ls -1d "$ROOT"/*/ 2>/dev/null | sort | tail -1 | sed 's#/$##'; }
run_dir() {
    local d; d="$(latest_run)"
    [ -n "$d" ] || { echo "No run yet: ./scripts/device-test.sh start" >&2; exit 1; }
    echo "$d"
}

cmd="${1:-}"; shift || true
case "$cmd" in
    start)
        d="$ROOT/$(date +%Y-%m-%d-%H%M)${1:+-$1}"
        mkdir -p "$d"
        {
            echo "# Device test run $(basename "$d")"
            echo
            echo "- commit: $(git rev-parse --short HEAD) ($(git rev-parse --abbrev-ref HEAD))"
            echo "- device: $("$ADB" shell getprop ro.product.model | tr -d '\r'), Android $("$ADB" shell getprop ro.build.version.release | tr -d '\r')"
            echo
        } > "$d/REPORT.md"
        echo "$d"
        ;;
    install)
        if [ -z "${JAVA_HOME:-}" ] && [ -d "/c/Program Files/Android/Android Studio/jbr" ]; then
            export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
        fi
        ./gradlew :app:assembleDebug
        "$ADB" install -r app/build/outputs/apk/debug/app-debug.apk
        "$ADB" shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null
        ;;
    shot)
        "$ADB" exec-out screencap -p > "$(run_dir)/${1:?name}.png"
        ;;
    ui)
        "$ADB" shell uiautomator dump /sdcard/medlog-ui.xml >/dev/null
        "$ADB" exec-out cat /sdcard/medlog-ui.xml > "$(run_dir)/${1:?name}.xml"
        ;;
    tap)
        want="${1:?text}"
        "$ADB" shell uiautomator dump /sdcard/medlog-ui.xml >/dev/null
        bounds="$("$ADB" exec-out cat /sdcard/medlog-ui.xml | tr '>' '\n' \
            | grep -E "(text|content-desc)=\"$want\"" | head -1 \
            | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')"
        [ -n "$bounds" ] || { echo "Not on screen: $want" >&2; exit 1; }
        read -r x1 y1 x2 y2 <<< "$bounds"
        "$ADB" shell input tap $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 ))
        ;;
    log)
        pid="$("$ADB" shell pidof "$PKG" | tr -d '\r' || true)"
        {
            echo "== crashes =="
            "$ADB" logcat -d -b crash || true
            echo "== app (pid ${pid:-not running}) =="
            if [ -n "$pid" ]; then "$ADB" logcat -d --pid="$pid"; fi
        } > "$(run_dir)/logcat.txt"
        ;;
    alarms)
        "$ADB" shell dumpsys alarm | tr -d '\r' | grep -A4 "$PKG" > "$(run_dir)/alarms.txt" || true
        ;;
    notif)
        "$ADB" shell dumpsys notification --noredact | tr -d '\r' | grep -B2 -A25 "pkg=$PKG" > "$(run_dir)/notifications.txt" || true
        ;;
    claim)
        d="$(run_dir)/claim"; mkdir -p "$d"
        for f in $("$ADB" shell run-as "$PKG" ls cache/reports/claim | tr -d '\r'); do
            "$ADB" exec-out run-as "$PKG" cat "cache/reports/claim/$f" > "$d/$f"
        done
        ls -la "$d"
        ;;
    font)
        "$ADB" shell settings put system font_scale "${1:?scale}"
        ;;
    *)
        sed -n '2,15p' "$0"
        exit 1
        ;;
esac
