# CLAUDE.md — MedLog

Android app (Kotlin + Jetpack Compose) for **MiniMed 780G users in Poland** (free APK on GitHub Releases,
"use at your own risk"): logs infusion sets, CGM sensors and optional reservoirs, scans box labels, reminds
about set changes, produces a warranty-claim report. No accounts, no server, no internet.
Not a medical device — **no dosing logic, ever**.

Read first: [`SPEC.md`](SPEC.md) (design + decisions, §13 = staged plan, kept up to date) and
[`README.md`](README.md) (status table, build). This file = what you need to *work* in the repo.

## Language
- The maintainer writes **Polish**: answer in Polish in issues/PRs. UI strings and user-facing
  docs (README, SPEC) are Polish. Code identifiers and code comments are English.
- UI strings are hard-coded in Kotlin (no `strings.xml` extraction yet — deliberate for v1).

## Build & test
```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug     # what CI runs; run before finishing
./gradlew :app:assembleRelease                          # R8 on; signs with debug key unless keystore/ is present
```
JDK 21, Android SDK platform 36. Gradle wrapper 9.7.0, configuration cache is ON.
`scripts/build-install.sh` is the maintainer's Windows helper (adb install) — not for CI.
Debug builds are `pl.medlog.debug`, release is `pl.medlog` (they install side by side with **separate data**).

## Toolchain gotchas (these cost hours — do not "fix")
- **AGP 9.3 has built-in Kotlin** (KGP 2.2.10 bundled). Do **not** apply `org.jetbrains.kotlin.android`.
  The Compose compiler plugin must match that Kotlin version (`kotlin = "2.2.10"` in `libs.versions.toml`).
- **KSP must be 2.3.x** (decoupled from Kotlin). Older KSP fails with a `kotlin.sourceSets` error.
- `material-icons-core` only. `material3` does not pull icons in transitively; `-extended` costs ~22 MB.
- `ndk.abiFilters = arm64-v8a + armeabi-v7a` (real phones; release ~32 MB). x86 ML Kit libs are left out;
  for the x86_64 emulator build with `-PwithX86` (debug only, never a release). `minSdk 26` — keep lint `NewApi` clean.
- Material3 1.4 API: `ExposedDropdownMenuAnchorType`, `LinearProgressIndicator(progress = { })`.
  CameraX 1.4.1: `OnImageCapturedCallback.onCaptureSuccess`.
- No `kotlinx.serialization`: event payloads are hand-built with `org.json` (`data/core/Payloads.kt`).
  In **JVM unit tests `org.json` is a stub** (android.jar) — to test `Projector`/`Payloads` add
  `testImplementation("org.json:json:<version>")`.
- Raw control characters in source break the edit tools — write `'\u001D'`, never the literal (see `Gs1Parser.kt`).

## Architecture rules
- **Event sourcing.** `events` table is the only source of truth; `placements` / `placement_events`
  are projections rebuilt by `data/core/Projector.kt` (pure: ordered events in → rows out).
  - Events are append-only. Never edit/delete an event. Order = `(createdAt, id)`; id = ULID.
  - Payload changes must be **backward compatible** (new fields optional): old events live forever and,
    after sync lands, other devices may run older app versions. `Projector` must keep ignoring
    unknown event types (don't make parsing stricter).
  - Writes go through `MedlogRepository` (single `Mutex`, `db.withTransaction`, then `rebuild`, then
    `onChanged` → reminders reschedule). Don't use `@Transaction` default methods in DAOs.
  - Schema change to projection tables ⇒ a Room `Migration`. **Never** `fallbackToDestructiveMigration`
    (it would drop `events` / `device_meta` = the user's data).
- Settings live in DataStore, **outside** the log, and ride along in the `.medlog` backup as a timestamped LWW blob.
  They include the user's equipment ("Mój sprzęt": chosen profiles, body sites, options). New fields must get
  defaults in `MedlogSettings` **and** in `BackupFile.parseSettings` (old backup files lack them). Defaults = the
  original owner's setup; installs that already have data skip the first-run setup.
- Manual DI: `di/AppContainer.kt`; ViewModels via `ui/MedlogViewModelFactory.kt`.
- Photos: content-addressed `filesDir/photos/<sha256>.jpg`; events carry only hashes; no photos table.
- Reminders: `ReminderScheduler.rescheduleAll()` cancels all stored request codes, then schedules
  WARN / DUE / OVERDUE+12h / next daily overdue nudge per **active** placement that `ReminderPlan.remindsFor`
  allows (sets always; sensors only if the user turned it on; reservoirs never) (`ReminderPlan`, pure);
  times inside quiet hours shift to the end of quiet hours. Each fired reminder reschedules.
  Boot/package-replaced → `BootReceiver` → `RescheduleWorker` with missed-DUE catch-up (only there);
  time-zone/clock change → reschedule without catch-up.
- Backup: **no Google cloud backup** (`data_extraction_rules.xml` excludes all); the `.medlog` file is the
  only off-device copy.
- **Privacy:** health data never leaves the devices. The manifest declares **no `INTERNET`** permission —
  don't add network libraries, analytics or crash reporters. (Planned Nearby sync needs none.)

## What is verified, what is not
Verified on a Galaxy Tab Active5 (Android 16) by the previous session: add set/sensor, Today countdown,
detail + failure flow, warranty text + share, alarms (scheduled, quiet-hours shift, cancelled when
inactive), camera preview + capture + ML Kit run, minified release build launches.
Verified on the owner's **S23 Ultra (Android 17)**, 2026-11-26: Quick-set + Guardian 4 profiles, body sites and
site suggestions, sensor "Wypadło" → warranty PDF + share sheet, no warranty buttons for sets, and a **real
Guardian 4 label scan** (DataMatrix + OCR: GTIN, LOT HG9S7NT, expiry, production date, REF all correct, profile
matched by GTIN; see `docs/test-labels/guardian4-HG9PQLL.md`).
2026-11-30 (S23, real data): "Wymień na nowe" replacement flow, set reminders present in AlarmManager after app update,
no INTERNET in merged manifest, ML Kit OCR runs offline, backup export + re-import (preview +0, nothing changed).
Phone↔tablet sync dropped by the owner (Settings section removed); stage 5 is not planned.
2026-11-30 on the Pixel Tablet emulator (Android 14, x86_64, `-PwithX86`): "Mój sprzęt" setup, product/site filtering,
reservoir flow, replacement, Settings, 200% font at phone size (1080×2340), minified release start.
2026-11-30 emulator, 1.0.1: chunked backup v2 export (2.6 MB → 3 chunks) and re-import (+0), wrong-password message.
**Not verified:** a reminder notification actually shown on the S23, Quick-set DataMatrix from a real box,
real Android 8–12 devices, 32-bit phones, TalkBack live, label scans of the new products, anything not listed above.

Device tests run in a separate local "tester" session that pushes reports to the `device-reports` branch:
see `docs/device-testing.md` (protocol) and `docs/device-tests/*.md` (scenarios). Read reports from there.

You have **no device access** here. So: put logic in pure Kotlin and unit-test it; keep UI edits small;
and in every PR say plainly which behaviour could only be compiled, not run.

## Roadmap (details in SPEC.md §13 and §15)
Stages 1–4 and 7 (public 780G version) are done; 5 (Nearby sync) is dropped. Open:
- REF/GTIN for Simplera Sync, Instinct, Silhouette, Sure-T, Mio Advance, Extended: add to `SeedProfiles` /
  `SeedGtins` / `ProfileMatcher.byRef` when users send labels (only confirmed values — never guess a REF).
- Releases: `scripts/release.sh` on `main` (key only in local `keystore/`, pinned cert fingerprint, APK on the `apk` branch).
- `strings.xml` extraction (Polish only today); stats; `PLACEMENT_EDITED` UI.

## Conventions
- Small, reviewable PRs. When a stage finishes, update SPEC.md §13 and the README status table.
- Prefer boring and few dependencies. Ask in the PR/issue before adding one.
- Out of scope (don't build): dose/bolus calculation, Carelink/pump integration, cloud accounts.
- Never commit anything under `keystore/` (git-ignored): the signing key is what lets every user's phone
  accept app updates. It is never uploaded anywhere (no CI secrets); releases are signed locally.
