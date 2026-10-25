#!/usr/bin/env bash
# Build MedLog and install it on a connected device.
#   ./scripts/build-install.sh            -> debug APK to the connected device (pl.medlog.debug)
#   ./scripts/build-install.sh release    -> release APK (pl.medlog), for the phone
set -euo pipefail

cd "$(dirname "$0")/.."

export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Android/Android Studio/jbr}"
SDK="${ANDROID_SDK_ROOT:-$LOCALAPPDATA/Android/Sdk}"
ADB="$SDK/platform-tools/adb"

VARIANT="${1:-debug}"

if [ "$VARIANT" = "release" ]; then
    ./gradlew :app:assembleRelease
    APK="app/build/outputs/apk/release/app-release.apk"
else
    ./gradlew :app:assembleDebug
    APK="app/build/outputs/apk/debug/app-debug.apk"
fi

echo
echo "APK: $APK ($(du -h "$APK" | cut -f1))"
"$ADB" devices -l
"$ADB" install -r "$APK"
echo "Installed."
