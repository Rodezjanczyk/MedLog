#!/usr/bin/env bash
# Publish a signed MedLog release. Run on main, from the repo root (Git Bash on Windows):
#   ./scripts/release.sh
#
# The signing key never leaves this computer (keystore/, git-ignored): the APK is built and
# signed here, its certificate is checked against the pinned fingerprint, then it is pushed
# to the `apk` branch (always ONE commit with the latest APK, so the repo stays small) and the
# version is tagged. Users download: https://github.com/Rodezjanczyk/MedLog/raw/apk/MedLog.apk
set -euo pipefail

# SHA-256 of the release certificate (keystore/medlog-release.jks, created 2026-11-30).
# A different key = users cannot update. Never change this unless the key is deliberately replaced.
EXPECTED_CERT="905dd722db9e859d96a69fb63df61508a4a357065b9e7136504699c447b1be09"

cd "$(git rev-parse --show-toplevel)"
[ -f keystore/signing.properties ] || { echo "Brak keystore/signing.properties — bez klucza nie wydajemy."; exit 1; }
[ "$(git rev-parse --abbrev-ref HEAD)" = "main" ] || { echo "Wydania tylko z gałęzi main."; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Najpierw zatwierdź zmiany (git status nie jest czysty)."; exit 1; }

VERSION=$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts)
TAG="v$VERSION"
if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
  echo "Tag $TAG już istnieje — podbij versionCode i versionName w app/build.gradle.kts."; exit 1
fi

./gradlew :app:testDebugUnitTest :app:assembleRelease
APK=app/build/outputs/apk/release/app-release.apk

SDK="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"
APKSIGNER=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)/apksigner
[ -f "$APKSIGNER" ] || APKSIGNER="$APKSIGNER.bat"
CERT=$("$APKSIGNER" verify --print-certs "$APK" | grep -m1 "certificate SHA-256 digest" | awk '{print $NF}')
[ "$CERT" = "$EXPECTED_CERT" ] || { echo "Zły certyfikat APK ($CERT) — przerywam."; exit 1; }

# The tag must point at a commit GitHub has: publish main first (fails if origin/main moved on).
git push origin main

WORK=$(mktemp -d)
TMP_BRANCH="apk-release-$$"
trap 'git worktree remove --force "$WORK" 2>/dev/null || true; git branch -D "$TMP_BRANCH" >/dev/null 2>&1 || true' EXIT
git worktree add --detach "$WORK" >/dev/null
(
  cd "$WORK"
  git checkout -q --orphan "$TMP_BRANCH"
  git rm -rfq . >/dev/null 2>&1 || true
  cp "$OLDPWD/$APK" MedLog.apk
  sha256sum MedLog.apk > MedLog.apk.sha256
  echo "$VERSION" > VERSION
  cat > README.md <<EOF
# MedLog — plik do pobrania

Najnowsza wersja: **$VERSION** → [MedLog.apk](MedLog.apk) (suma SHA-256: [MedLog.apk.sha256](MedLog.apk.sha256)).

Instalacja i zastrzeżenia: https://github.com/Rodezjanczyk/MedLog#instalacja-dla-użytkowników
EOF
  git add -A
  git commit -qm "MedLog $VERSION"
  git push -f origin HEAD:refs/heads/apk
)

git tag -a "$TAG" -m "MedLog $VERSION"
git push origin "$TAG"
echo "Wydano $VERSION: https://github.com/Rodezjanczyk/MedLog/raw/apk/MedLog.apk"
