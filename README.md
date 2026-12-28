# MedLog

Darmowa aplikacja na Androida dla osób z pompą **Medtronic MiniMed 780G**: dziennik wymian
wkłuć, sensorów CGM i (opcjonalnie) zbiorników, przypomnienia o wymianie wkłucia, skanowanie etykiet
z pudełek i raport do reklamacji (PDF). Bez kont, bez serwera, **bez internetu** — dane zostają na telefonie.

> **To nie jest wyrób medyczny.** MedLog nie liczy dawek, nie podpowiada leczenia i nie zastępuje
> pompy, jej alarmów ani lekarza. Korzystasz na własną odpowiedzialność, bez gwarancji (licencja MIT).
> Aplikacja niezależna — niezwiązana z Medtronic, MiniMed ani Abbott.

## Instalacja (dla użytkowników)

1. Pobierz na telefon plik **[MedLog.apk](https://github.com/Rodezjanczyk/MedLog/raw/apk/MedLog.apk)**
   (zawsze najnowsza wersja; suma SHA-256 obok, na gałęzi `apk`).
2. Otwórz go. Android zapyta o zgodę na instalację z tego źródła — zezwól.
3. Przy pierwszym uruchomieniu wybierz swój sprzęt („Mój sprzęt”). Zmienisz go później w Ustawieniach.
4. Ustawienia → Przypomnienia: ustaw baterię MedLog na **„Bez ograniczeń”** (instrukcja dla Twojej marki
   jest w aplikacji) — inaczej telefon może wstrzymywać przypomnienia.

Aktualizacja: zainstaluj nowszy plik na starszy — dane zostają. Wymagany Android 8 lub nowszy.
Nowy telefon: dane **nie** przechodzą same (ani przez chmurę Google, ani przy przenoszeniu kablem) —
zrób kopię w Ustawieniach → Kopia zapasowa i zaimportuj ją na nowym telefonie.
Prywatność: [`PRIVACY.md`](PRIVACY.md).

**Obsługiwany sprzęt** (wybierasz swój):

| | Produkty |
|---|---|
| Pompa | MiniMed 780G |
| Sensory | Guardian 4 (7 dni), Simplera Sync (6 dni + 24 h), Instinct (15 dni) |
| Wkłucia | Quick-set, Silhouette, Sure-T, Mio Advance (3 dni), Extended (7 dni) |
| Zbiorniki (opcja) | MMT-332A 3,0 ml, Extended MMT-342 3,0 ml |

Brakuje kodów REF/GTIN części produktów — rozpoznawanie działa wtedy po nazwie z etykiety.
Jeśli masz pudełko, zgłoś w Issues zdjęcie etykiety (bez danych osobowych).

## Stan

| Etap | Zakres | Status |
|---|---|---|
| 1 | Rdzeń offline: dziennik zdarzeń, ekrany Dziś / Historia / Szczegóły, przypomnienia | **gotowe** |
| 2 | Skanowanie etykiet (ML Kit offline: kod GS1 + OCR), zdjęcia, mapa GTIN→produkt | **gotowe** |
| 3 | Raport reklamacyjny PDF + zdjęcia | **gotowe** (sprawdzone na S23 Ultra) |
| 4 | Zaszyfrowana kopia `.medlog` (eksport/import) | **gotowe** (sprawdzone na S23 Ultra) |
| 5 | Synchronizacja Nearby | **porzucone** — dane przenosi kopia `.medlog` |
| 6 | Szlif: rotacja miejsc, statystyki | częściowo (podpowiedź miejsca, statystyki — sprawdzone na emulatorze) |
| 7 | Wersja publiczna 780G: „Mój sprzęt”, zbiorniki, Android 8+, duża czcionka, tablety, wydania APK | **gotowe** — patrz SPEC §15 |
| 1.1 | „Wypadł sensor” i „Zdjęto wkłucie” na ekranie Dziś, przerwa „Bez sensora / wkłucia od…” | **gotowe** (sprawdzone na emulatorze) |
| 1.2 | Poprawianie zapisanych wpisów („Popraw dane” w szczegółach), zakładka „Statystyki” | **gotowe** (sprawdzone na emulatorze) |
| 1.3 | „Zdjęto sensor” z wyborem „Zdjęty / Wypadł” (jak przy wkłuciu) | **gotowe** (sprawdzone na emulatorze) |

## Wydanie nowej wersji (dla autora)

Klucz podpisu jest **tylko na komputerze autora** (`keystore/`, poza gitem) — nie ma go na GitHubie.
Wydanie: podbij `versionCode` i `versionName` w `app/build.gradle.kts`, zatwierdź na `main` i uruchom
`./scripts/release.sh`. Skrypt uruchamia testy, buduje i podpisuje APK, sprawdza odcisk certyfikatu,
wrzuca plik na gałąź `apk` (zawsze jeden commit z najnowszym APK) i taguje wersję (`v1.0.0` itd.).
Utrata klucza = użytkownicy nie zainstalują aktualizacji na starszą wersję — trzymaj kopię poza komputerem.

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

- **Kotlin + Jetpack Compose**, `minSdk 26` (Android 8), `compileSdk 36`, ręczny DI (`AppContainer`).
- **Event sourcing**: tabela `events` (append-only) to jedyne źródło prawdy; tabele
  `placements` / `placement_events` są odtwarzane przez „złożenie" dziennika
  (`data/core/Projector.kt`). Ten sam silnik obsłuży scalanie przy synchronizacji i imporcie.
- `id` zdarzenia = ULID; licznik `deviceSeq` per urządzenie → do znaczników synchronizacji.
- Przypomnienia: `AlarmManager` (dokładne alarmy) + `WorkManager` (kontrola dzienna) +
  `BootReceiver` (po restarcie). Godziny ciszy przesuwają powiadomienia.
- Ustawienia: DataStore (poza dziennikiem — patrz SPEC §8).
