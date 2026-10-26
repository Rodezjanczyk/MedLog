# MedLog

Aplikacja Android do prowadzenia dziennika wkłuć i sensorów CGM (Medtronic MiniMed 780G + Guardian 4):
skanowanie etykiet, przypomnienia o wymianie, log do reklamacji, synchronizacja telefon ↔ tablet.

Pełny projekt i decyzje: [`SPEC.md`](SPEC.md).

## Stan

| Etap | Zakres | Status |
|---|---|---|
| 1 | Rdzeń offline: dziennik zdarzeń, ekrany Dziś / Historia / Szczegóły, dodawanie ręczne, przypomnienia, log reklamacyjny (tekst) | **gotowe** |
| 2 | Skanowanie etykiet (ML Kit: kod kreskowy GS1 + OCR, offline), zdjęcia dowodowe, mapa GTIN→profil | **gotowe** |
| 3 | Log reklamacyjny jako PDF + zdjęcia w załączniku | **napisane** — testy jednostkowe OK, do sprawdzenia na urządzeniu |
| 4 | Zaszyfrowany eksport/import pliku `.medlog` | **napisane** (Ustawienia → Kopia zapasowa), testy jednostkowe OK, do sprawdzenia na urządzeniu |
| 5 | Synchronizacja Nearby (telefon ↔ tablet) | planowane |
| 6 | Szlif: rotacja miejsc wkłucia, edycja profili, statystyki | planowane |

Release APK jest ograniczony do **arm64-v8a** (S23 Ultra + Tab Active5). Emulator x86 wymaga
usunięcia `abiFilters` z `app/build.gradle.kts`.

## Budowanie

Wymagane (jest na tej maszynie): Android Studio + JDK 21, Android SDK 36, `adb`.
Gradle dociąga się sam przez wrapper.

```bash
# debug na podłączony tablet (pakiet pl.medlog.debug)
./scripts/build-install.sh

# wersja release na telefon (pakiet pl.medlog)
./scripts/build-install.sh release
```

Ręcznie:

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Podpis

Release podpisywany jest kluczem z `keystore/medlog-release.jks` + `keystore/signing.properties`.
Te pliki **nie są w repozytorium** (`.gitignore`) — to one decydują, że aktualizacje „w miejscu"
działają na telefonie i tablecie, a kto je ma, może wypuścić „aktualizację" na Twoje urządzenia.
Trzymaj je lokalnie i zrób kopię (menedżer haseł). Wzór: `keystore/signing.properties.example`,
instrukcja: [`keystore/README.md`](keystore/README.md). Bez tych plików release podpisuje się kluczem
debug (OK dla CI, ale taki APK **nie zaktualizuje** aplikacji podpisanej prawdziwym kluczem).

## Praca z Claude na GitHubie

- `CLAUDE.md` — kontekst i zasady dla Claude (czytany automatycznie).
- `.github/workflows/ci.yml` — testy jednostkowe + debug APK (do pobrania z zakładki Actions).
- `.github/workflows/claude.yml` — wywołanie przez `@claude` w issue / PR. Wymaga zainstalowania
  [aplikacji Claude](https://github.com/apps/claude) na repo i sekretu `ANTHROPIC_API_KEY`
  (albo `CLAUDE_CODE_OAUTH_TOKEN` — patrz komentarz w pliku).

## Zastrzeżenie

MedLog to osobisty dziennik pomocniczy, **nie wyrób medyczny**. Nie liczy dawek insuliny i nie
zastępuje instrukcji producenta ani zaleceń lekarza. Przypomnienia mogą zawieść (tryb oszczędzania
baterii, awaria systemu) — nie polegaj na nich jako jedynym zabezpieczeniu.

## Architektura (skrót)

- **Kotlin + Jetpack Compose**, `minSdk 31`, `compileSdk 36`, ręczny DI (`AppContainer`).
- **Event sourcing**: tabela `events` (append-only) to jedyne źródło prawdy; tabele
  `placements` / `placement_events` są odtwarzane przez „złożenie" dziennika
  (`data/core/Projector.kt`). Ten sam silnik obsłuży scalanie przy synchronizacji i imporcie.
- `id` zdarzenia = ULID; licznik `deviceSeq` per urządzenie → do znaczników synchronizacji.
- Przypomnienia: `AlarmManager` (dokładne alarmy) + `WorkManager` (kontrola dzienna) +
  `BootReceiver` (po restarcie). Godziny ciszy przesuwają powiadomienia.
- Ustawienia: DataStore (poza dziennikiem — patrz SPEC §8).
