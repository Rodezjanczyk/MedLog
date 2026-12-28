# MedLog — specyfikacja (wersja do wglądu)

Aplikacja pomocnicza do obsługi pompy insulinowej i CGM (Medtronic / Guardian).
Rejestruje wkłucia i sensory, przypomina o wymianie, generuje log do reklamacji,
synchronizuje się między telefonem a tabletem **bez kont i bez serwera**.

Status: **etapy 1–2 zrealizowane** (rdzeń offline + skanowanie etykiet działają na tablecie), **etap 3 napisany** (PDF reklamacji — testy jednostkowe przechodzą, czeka na sprawdzenie na urządzeniu).
Kolejne etapy wg §13. Instrukcja budowania i wgrywania: [`README.md`](README.md).

---

## 1. Cel i zakres

**W zakresie (v1):**
- Skan etykiety wkłucia / sensora (kod kreskowy GS1 + OCR + zdjęcie pudełka).
- Rejestr: co założono, kiedy, w które miejsce ciała, z którego opakowania (LOT / REF / SN / data ważności).
- Przypomnienia: wkłucie +3 dni, sensor Guardian +7 dni (konfigurowalne, z wyprzedzeniem).
- Zdarzenia elementu: założono / zdjęto planowo / **awaria** / wypadło / odczyn w miejscu wkłucia — z notatką i zdjęciami.
- Log reklamacyjny: gotowy dokument (PDF + tekst) z wszystkimi danymi potrzebnymi Medtronic.
- Powiadomienia lokalne (działają offline).
- Kopia zapasowa: eksport/import zaszyfrowanego pliku.
- Synchronizacja telefon ↔ tablet, device-to-device.

**Poza zakresem v1:** liczenie bolusów/dawek, integracja z Carelink, wykresy glikemii,
wiele profili pacjentów, konto w chmurze, publikacja w Google Play.

---

## 2. Platforma i stack

| Element | Wybór | Uzasadnienie |
|---|---|---|
| Język | Kotlin | natywnie, najlepsze wsparcie ML Kit / CameraX / AlarmManager |
| UI | Jetpack Compose + Material 3 | szybkie ekrany, jeden język z logiką |
| Baza | Room (SQLite) | lokalna, offline, stabilna |
| Ustawienia | DataStore | proste klucz-wartość |
| Aparat | CameraX | podgląd + analiza klatek |
| Skan | ML Kit Barcode + Text Recognition (on-device) | działa offline, bez opłat |
| Przypomnienia | AlarmManager (`setExactAndAllowWhileIdle`) + WorkManager (kontrola dzienna) | dokładne alarmy, przetrwają reboot |
| Synchronizacja | Nearby Connections API (Google Play Services) | P2P Bluetooth/Wi-Fi Direct, bez konta, bez serwera |
| PDF | Android `PrintedPdfDocument` | bez zależności |
| DI | ręczny graf (`AppContainer`) | mała aplikacja, mniej zależności |

- `minSdk = 31` (Android 12), `targetSdk` = najnowsze (36). Urządzenia docelowe: S23 Ultra i Galaxy Tab Active5 są na Androidzie 15/16, więc `minSdk 31` daje zapas i czysty, nowoczesny model uprawnień (Bluetooth, powiadomienia).
- Zdjęcia trzymane w pamięci wewnętrznej aplikacji (`filesDir/photos/<sha256>.jpg`) — bez uprawnień do pamięci zewnętrznej.

---

## 3. Model danych — dziennik zdarzeń (event-sourced)

Zamiast synchronizować „stan bazy", synchronizujemy **niezmienny dziennik zdarzeń**.
Stan aplikacji = deterministyczne złożenie (fold) wszystkich zdarzeń posortowanych po `(createdAt, id)`.
Dzięki temu scalanie z drugiego urządzenia jest bezkonfliktowe (suma zbiorów zdarzeń),
a przy edycji tego samego pola wygrywa nowszy wpis (last-writer-wins po znaczniku czasu).
To też naturalny model dla dziennika medycznego — pełna historia jest zawsze zachowana.

### 3.1 Zdarzenie

```
Event {
  id:         String     // "<deviceId>-<ULID>"  — globalnie unikalne, sortowalne
  deviceId:   String     // losowy UUID nadany przy pierwszym uruchomieniu
  createdAt:  Instant     // zegar urządzenia autora
  type:       EventType
  entityType: "placement" | "profile" | "settings"
  entityId:   String
  payload:    JSON        // pola ustawiane/zmieniane tym zdarzeniem
}
```

`EventType`: `PLACEMENT_APPLIED`, `PLACEMENT_REMOVED`, `PLACEMENT_FAILED`,
`PLACEMENT_DISLODGED`, `PLACEMENT_SITE_REACTION`, `PLACEMENT_NOTE`, `PLACEMENT_EDITED`,
`PROFILE_UPSERTED`, `SETTINGS_CHANGED`.

### 3.2 Encje wynikowe (po złożeniu)

**ProductProfile** — szablon produktu (seed + edytowalny):
```
id, category (INFUSION_SET | CGM_SENSOR | RESERVOIR | OTHER),
manufacturer, model, refNumber,
defaultWearHours, warnBeforeHours,
knownGtins: [String]          // do auto-rozpoznania przy skanie
```

**Placement** — jeden fizyczny element założony na ciało:
```
id, profileId, category,
lot, refNumber, serialNumber, expiryDate,
site (miejsce ciała), barcodeRaw,
appliedAt, plannedChangeAt (liczone),
removedAt, outcome (SCHEDULED | FAILED | DISLODGED | REACTION | null),
photoHashes: [String]
```

**PlacementEvent** — timeline elementu (wyprowadzony ze zdarzeń o tym `entityId`):
```
at, type, notes, photoHashes,
failure: { symptom, deviceMessage, wearTimeAtFailureH }   // tylko dla awarii
```

**Photo** — `hash (sha256), path, takenAt, kind (BOX_FRONT | BOX_BACK | SITE | ERROR_SCREEN | OTHER)`.
Binaria synchronizowane osobno (patrz §7).

**Settings** — `patientName, pumpModel, pumpSerial, defaultReminderHour, quietHoursStart/End, siteRotationEnabled`.

### 3.3 Seed profili Medtronic (wartości domyślne, edytowalne w aplikacji)

Zestaw użytkownika: **pompa MiniMed 780G, sensor Guardian 4** — to jest domyślny zestaw wybrany przy pierwszym uruchomieniu.

| Kategoria | Model | REF (typ.) | Czas noszenia | Ostrzeżenie przed |
|---|---|---|---|---|
| Sensor CGM | **Guardian 4 Sensor** | MMT-7040A | 7 dni | 12 h |
| Wkłucie | Quick-set | MMT-386/387/396/397 | 3 dni | 12 h |
| Wkłucie | Mio Advance | MMT-243/244/245/246 | 3 dni | 12 h |
| Wkłucie | Mio | MMT-941…975 | 3 dni | 12 h |
| Zbiornik | MiniMed 3,0 ml | MMT-332A | z wkłuciem | — |
| Sensor CGM | Guardian Sensor (3) | MMT-7020 | 7 dni | 12 h |

Numery REF to punkt wyjścia — przy pierwszym skanie danego opakowania przypisujesz profil,
a aplikacja zapamiętuje mapowanie GTIN → profil na przyszłość.

---

## 4. Ekrany i przepływy

1. **Dziś (pulpit)**
   - Kafel aktywnego wkłucia i aktywnego sensora: licznik „zmień za 1 d 4 h", pasek postępu.
   - Alerty: element przeterminowany / awaria niezgłoszona.
   - Duże przyciski: **+ Wkłucie**, **+ Sensor**.
   - Aktywny sensor: pod „Wymień na nowe” przycisk **„Zdjęto sensor”** (od 1.3, wcześniej „Wypadł sensor”) → wybór
     „Zdjęty” / „Wypadł” i okno z czasem: teraz / 15 min / 30 min / 1 godz. temu, dowolna liczba minut albo data i godzina
     (jedna wartość, trzy sposoby), notatka opcjonalnie.
   - Potem, aż do założenia nowego: karta **„Bez sensora od 14:05 (2 godz 10 min)”** z „Poprzedni zdjęty / wypadł / awaria”;
     dotknięcie otwiera szczegóły tamtego sensora (reklamacja).
   - Aktywne wkłucie: pod „Wymień na nowe” przycisk **„Zdjęto wkłucie”** → to samo okno czasu, plus wybór „Zdjęte” / „Wypadło”.
     Potem, aż do nowego wkłucia, karta **„Bez wkłucia od 14:05 (…)”** z „Poprzednie zdjęto / wypadło / awaria”.

2. **Skanowanie / nowy element**
   - Podgląd CameraX, automatyczne wykrycie kodu kreskowego.
   - „Zrób zdjęcie pudełka" (zapisywane jako dowód).
   - Formularz z uzupełnionymi polami: profil, LOT, SN, data ważności, **miejsce ciała**
     (ręczny wybór z listy: brzuch L/P góra/dół, ramię L/P, udo L/P, pośladek L/P — bez podpowiedzi rotacji w v1), data i godzina założenia (domyślnie: teraz).
   - Zapis → tworzy zdarzenie `PLACEMENT_APPLIED`, planuje przypomnienia.

3. **Historia**
   - Lista elementów, filtry: wkłucia / sensory / tylko awarie / zakres dat.
   - Wejście → **szczegóły elementu**.

4. **Szczegóły elementu**
   - Wszystkie pola, zdjęcia, timeline zdarzeń.
   - Akcje: „Zdjęto (planowo)", „**Zgłoś awarię**", „Wypadło", „Odczyn w miejscu wkłucia", „Dodaj notatkę/zdjęcie".
   - „**Generuj log reklamacyjny**".
   - **„Popraw dane”** → ekran „Popraw wpis”: miejsce, czas założenia i zdjęcia, produkt, czas noszenia, LOT, SN, ważność, notatka.
     W historii wpisu zostaje „Poprawiono dane” z „było → jest”.

   **Statystyki** (osobna zakładka, `data/model/WearStats.kt`)
   - Karta na produkt: „zwykle noszone” (mediana) i plan wymiany; ile noszono do terminu (zwykła wymiana po ≥ 90% planu),
     najdłużej (tylko wkłucia); ile zdjęto zwykle / wypadło / awaria, odczyny; dla miejsc na ciele liczba użyć i problemów.
   - Czas = do zapisanego zdjęcia albo założenia następnego. Sensor kończy się sam, a zamyka go zwykle dopiero następny,
     więc przy zwykłej wymianie liczy się najwyżej do terminu.
   - Bez procentów i bez średnich dla miejsc: przy kilku wpisach to szum, a brzmiałoby jak porada (ocena 2026-12-22).
   - Okres: wszystko / 90 dni (liczy się dzień zdjęcia). Tylko elementy zdjęte, bez zbiorników. Wyliczane, nie zapisywane.

5. **Reklamacje**
   - Lista wygenerowanych zgłoszeń + szybkie utworzenie z listy awarii.
   - Udostępnij PDF / skopiuj tekst / udostępnij ze zdjęciami.

6. **Ustawienia**
   - Dane do reklamacji: imię i nazwisko, model + SN pompy.
   - Profile produktów i czasy wymiany.
   - Godziny ciszy, domyślna godzina przypomnień.
   - **Synchronizacja**: sparuj urządzenie, „Synchronizuj teraz", status/log.
   - **Kopia zapasowa**: eksportuj / importuj zaszyfrowany plik, auto-eksport po każdej zmianie.

---

## 5. Skanowanie etykiet Medtronic — ✅ zrealizowane (etap 2)

Ekran „Skanuj etykietę" (CameraX + ML Kit **on-device, offline**). Po zdjęciu:

1. **Kod kreskowy (ML Kit Barcode, model wbudowany)** — GS1-128 / DataMatrix. Parser `scan/Gs1Parser.kt` czyta:
   - `(01)` GTIN → mapowanie na profil,
   - `(17)` data ważności `RRMMDD` (obsługa „dzień 00 = koniec miesiąca"),
   - `(10)` LOT, `(21)` SN, `(11)/(16)` data produkcji.
   6 testów jednostkowych, w tym dokładny format pudełka Guardian 4 z dostarczonego zdjęcia.
2. **OCR (ML Kit Text Recognition, model wbudowany)** — gdy brak/niepełny kod. `scan/LabelTextParser.kt`:
   wyrażenia na `REF`, `LOT`, `SN`, daty (nowsza = ważność, starsza = produkcja), zgadywanie modelu.
3. **Zawsze**: zdjęcie etykiety zapisane (content-addressed `filesDir/photos/<sha256>.jpg`) i dołączone do wpisu jako dowód.

Wyniki trafiają na formularz „Nowy wpis" (prefill profilu, LOT, SN, ważności) z krótką notką co odczytano.
Nieznany GTIN → użytkownik wybiera profil, aplikacja zapamiętuje mapowanie GTIN→profil (`scan/GtinStore.kt`).
Seed: GTIN `00763000523794` → Guardian 4 (potwierdzony z pudełka LOT HG9PQLL).
Zdjęcia można też dodać na ekranie szczegółów (np. zrzut ekranu błędu pompy do reklamacji).

Wzorzec testowy etykiety: [`docs/test-labels/guardian4-HG9PQLL.md`](docs/test-labels/guardian4-HG9PQLL.md).

---

## 6. Przypomnienia i powiadomienia

- Po każdej zmianie stanu aplikacja przelicza `plannedChangeAt` dla aktywnych elementów.
- Dla każdego aktywnego elementu planowane są alarmy:
  - `plannedChangeAt − warnBeforeHours` — „zbliża się wymiana",
  - `plannedChangeAt` — „wymień teraz",
  - ponaglenie 12 h po terminie, potem **co 24 h aż do zapisania wymiany** (planowane jest zawsze tylko najbliższe; po każdym przypomnieniu harmonogram liczy się od nowa — `reminders/ReminderPlan.kt`, testy).
- `AlarmManager.setExactAndAllowWhileIdle`; kanał powiadomień o wysokim priorytecie.
- `RECEIVE_BOOT_COMPLETED` → przeplanowanie po restarcie telefonu (i po aktualizacji aplikacji) z „nadrobieniem" przegapionego terminu; zmiana strefy czasowej / zegara → przeplanowanie bez nadrabiania.
- Wyłączone powiadomienia → czerwony baner na ekranie Dziś i w Ustawieniach z przejściem do ustawień systemu.
- `WorkManager` raz dziennie jako siatka bezpieczeństwa (gdyby alarm przepadł).
- Godziny ciszy przesuwają powiadomienie na najbliższą dozwoloną porę.

---

## 7. Synchronizacja telefon ↔ tablet (bez kont, bez serwera)

### 7.1 Rekomendacja: Nearby Connections API

- Transport dobierany automatycznie: Bluetooth LE → Wi-Fi Direct / hotspot. Zero internetu, zero konta.
- Tryb `P2P_POINT_TO_POINT`, stały identyfikator usługi „medlog-sync".
- **Pierwsze parowanie**: oba urządzenia pokazują ten sam 4-znakowy kod, potwierdzasz ręcznie. Później peer jest zapamiętany i akceptowany automatycznie.
- **Wyzwalanie**: przycisk „Synchronizuj teraz" + automatyczna próba przy otwarciu aplikacji, gdy peer jest w zasięgu.

### 7.2 Protokół

1. Połączenie + weryfikacja kodu.
2. Wymiana „stanu posiadania": dla każdego `deviceId` — najwyższy posiadany ULID
   (wystarczy, bo zdarzenia danego urządzenia są monotoniczne). Kompaktowe, bez listy wszystkich ID.
3. Każda strona wysyła zdarzenia nowsze niż deklarowany punkt drugiej strony.
4. Wymiana listy hashy zdjęć → wysłanie brakujących binariów.
5. Złożenie stanu, przeplanowanie przypomnień.

Ten sam silnik scalania obsługuje import z pliku (§8) — dwa transporty, jedna logika.

### 7.3 Alternatywa (plan B, gdyby Nearby był zawodny na tablecie)

Mały serwer HTTP w aplikacji + wykrywanie przez NSD/mDNS, gdy oba urządzenia są w tej samej sieci Wi-Fi.
Wymaga tylko uprawnienia `INTERNET`, ale działa jedynie w domowej sieci. Decyzję podejmiemy po uruchomieniu rdzenia offline.

### 7.4 Uprawnienia (potwierdzone dla tego zestawu urządzeń)

- Oba urządzenia (S23 Ultra, Tab Active5) na Androidzie 15/16 → **czysta ścieżka**:
  `BLUETOOTH_SCAN` (z flagą `neverForLocation`), `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`, `NEARBY_WIFI_DEVICES`.
- **Bez uprawnienia do lokalizacji.**
- Nearby wymaga Google Play Services — obecne na obu (wymagane też przez aplikację Medtronic).

---

## 8. Kopia zapasowa / eksport

- **Eksport**: wszystkie zdarzenia + zdjęcia → archiwum → szyfrowanie hasłem
  (PBKDF2-HMAC-SHA256, 210 000 iteracji → AES-256-GCM) → plik `*.medlog`.
- **Import**: odszyfrowanie → scalenie przez ten sam silnik co synchronizacja (bezpieczne przy wielokrotnym imporcie).
- **Auto-eksport**: opcjonalnie po każdej zmianie do wybranego katalogu (np. folder synchronizowany przez Dysk/Quick Share, jeśli kiedyś zechcesz).
- Plik przenosisz dowolnym kanałem (Quick Share, kabel + `adb pull`, komunikator) — to odpowiedź na „przesyłanie plików".

---

## 9. Log reklamacyjny (Medtronic)

Generowany dokument zawiera:

```
ZGŁOSZENIE REKLAMACYJNE — <data>
Pacjent: <imię nazwisko>
Pompa: MiniMed <model>, SN <...>

Produkt: <model> (REF <...>)
LOT: <...>          SN: <...>           Ważność: <...>
Założono:  2026-09-05 08:20   miejsce: lewe ramię
Awaria:    2026-09-07 14:10
Czas noszenia do awarii: 2 dni 5 h 50 min (z deklarowanych 7 dni)
Objaw: <opis użytkownika>
Komunikat urządzenia: <np. "SENSOR UPDATING przez 3 h">

Załączniki: box_front.jpg, error_screen.jpg, site.jpg
```

Wyjście: PDF + czysty tekst do wklejenia w e-mail + udostępnienie ze zdjęciami przez `ACTION_SEND_MULTIPLE`.

**Realizacja (etap 3):**
- `report/WarrantyClaim.kt` — czysty model: które zdarzenie kończy element (awaria > wypadło > zdjęcie planowe),
  czas noszenia do zdarzenia, o ile krócej niż deklarowano, objaw/komunikat/uwagi, przebieg (notatki, odczyny), zdjęcia.
- `report/ReportContent.kt` — model → wiersze „etykieta: wartość" (daty bezwzględne `RRRR-MM-DD GG:MM`, brak LOT/REF/ważności = „—"),
  nazwy załączników (`01-opakowanie-etykieta.jpg`, `02-ekran-bledu.jpg`…) i nazwa PDF (`reklamacja-<model>-<lot>-<data>.pdf`).
  Z tej samej treści powstaje tekst (`WarrantyReport.buildText`) i PDF — nie mogą się rozjechać.
- `report/PdfLayout.kt` — czysty układ stron A4: zawijanie słów, łamanie stron między liniami, zdjęcia na osobnych stronach
  w siatce 2 kolumny z podpisami, stopka „Strona X z N". Testy z atrapą pomiaru tekstu.
- `report/WarrantyPdf.kt` — cienka warstwa Androida: `PrintedPdfDocument`, rysowanie, zdjęcia skalowane do ~150 dpi
  z obrotem EXIF, kopiowanie zdjęć pod czytelnymi nazwami do `cache/reports/claim/`, arkusz `ACTION_SEND_MULTIPLE`
  (PDF + zdjęcia + tekst w treści wiadomości) przez FileProvider.
- Rodzaj zdjęcia: pole `kind` w `PLACEMENT_PHOTO_ADDED` (już istniało, wolny tekst) przyjmuje `box` / `error_screen` / `site` / `attachment`
  — format zdarzeń bez zmian, stare wpisy `attachment` czytane jako „Inne". Zdjęcia z `PLACEMENT_APPLIED` (skan) = opakowanie.

---

## 10. Uprawnienia Androida

| Uprawnienie | Po co |
|---|---|
| `CAMERA` | skan etykiet |
| `POST_NOTIFICATIONS` (13+) | przypomnienia |
| `USE_EXACT_ALARM` / `SCHEDULE_EXACT_ALARM` | dokładne alarmy wymiany |
| `RECEIVE_BOOT_COMPLETED` | przeplanowanie po restarcie |
| `BLUETOOTH_SCAN` (`neverForLocation`), `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`, `NEARBY_WIFI_DEVICES` | synchronizacja Nearby |

Bez uprawnienia do lokalizacji. Bez dostępu do internetu w wersji z Nearby (można całkiem pominąć `INTERNET`).

---

## 11. Budowanie i instalacja

- Na tej maszynie jest: Android Studio, JDK 21, SDK 36, build-tools 37, `adb` (`%LOCALAPPDATA%\Android\Sdk`).
- Tablet **podłączony i widoczny** przez `adb`: `SM-X306B` (Galaxy Tab Active5), Android 16.
- Projekt z Gradle Wrapperem (dociąga Gradle sam).
- **Stały keystore release** (podpis niezmienny między kompilacjami i urządzeniami — aktualizacje „w miejscu" działają). Trzymany **lokalnie, poza repo** (`.gitignore`, patrz `keystore/README.md`) — po wypchnięciu projektu na GitHub nie może tam trafić.
- Budowanie: `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.
- Instalacja: `adb install -r app-release.apk` (tablet po USB), potem ten sam plik wgrywasz na telefon.
- Podpięcie ścieżki `adb` w skrypcie pomocniczym repo.

---

## 12. Struktura projektu

```
app/src/main/java/.../medlog/
  data/
    db/         Room: EventEntity, PhotoEntity, DAO
    repo/       EventRepository, StateProjector, PlacementRepository
    model/      modele domenowe, enumy
    seed/       profile Medtronic, mapa GTIN
  scan/         CameraX, MlKitBarcode, MlKitText, Gs1Parser
  reminders/    ReminderScheduler, AlarmReceiver, BootReceiver, NotificationHelper
  sync/
    nearby/     NearbySyncService, protokół
    backup/     szyfrowane archiwum eksport/import
    merge/      MergeEngine (wspólny dla nearby + backup)
  report/       WarrantyReportBuilder, PdfWriter
  ui/           ekrany Compose, nawigacja, motyw
  di/           graf zależności
```

---

## 13. Plan wdrożenia (etapami, każdy etap = działający APK)

1. **Rdzeń offline** — ✅ **gotowe.** Room + dziennik zdarzeń + projektor stanu; ekrany Dziś / Historia / Szczegóły; ręczne dodanie wkłucia i sensora (bez skanu); przypomnienia (dokładne alarmy + kontrola dzienna + po restarcie, z godzinami ciszy); log reklamacyjny jako tekst + udostępnianie; tryb ciemny; UI po polsku.
2. **Skanowanie** — ✅ **gotowe.** CameraX + ML Kit (kod GS1 + OCR, modele wbudowane, offline), parser GS1 z testami, mapa GTIN→profil, zdjęcia dowodowe (content-addressed), prefill formularza, dodawanie zdjęć na ekranie szczegółów. R8 włączone, APK ograniczony do arm64-v8a → release **~24 MB**.
3. **Log reklamacyjny** — ✅ **napisane, do sprawdzenia na urządzeniu.** PDF A4 (`PrintedPdfDocument`, bez nowych zależności) z danymi pacjenta/pompy, produktem, czasem noszenia vs deklarowany, opisem awarii, przebiegiem i zdjęciami z podpisami; udostępnianie PDF + zdjęć przez `ACTION_SEND_MULTIPLE`; tekst „do maila" z tej samej treści. Zdjęcia z rodzajem (pudełko / ekran błędu / miejsce wkłucia / inne) dodawane na ekranie szczegółów i w oknie „Zgłoś awarię". 18 nowych testów jednostkowych (model, treść, łamanie stron).
4. **Kopia zapasowa** — szyfrowany eksport/import `.medlog` + silnik scalania.
   - **4a ✅ rdzeń (czysty Kotlin, testy):** `sync/backup/BackupFile.kt` — nagłówek `MEDLOG\x01` + JSON (KDF, sól, nonce; uwierzytelniony jako AAD) + AES-256-GCM(zip: `manifest.json`, `events.jsonl`, `settings.json`, `gtins.json`, `photos/<sha256>.jpg`); PBKDF2-HMAC-SHA256 210 000. Odczyt „fail-closed": nic nie jest rozpakowane, zanim tag GCM się nie zgodzi; zdjęcia weryfikowane po sha256; tylko poprawne nazwy `photos/<hash>.jpg` (bez zip-slip). Błędy: nie-kopia / nowsza wersja / złe hasło lub uszkodzony plik. `sync/merge/MergeEngine.kt` — tylko dokładanie: zdarzenia po id, zdjęcia po hashu, ustawienia LWW po `updatedAt`, mapa GTIN — suma, lokalne wygrywa. 17 testów.
   - **4b ✅ napisane, do sprawdzenia na urządzeniu:** `sync/backup/BackupManager.kt` (eksport przez SAF `CreateDocument`, import przez `OpenDocument` → odszyfrowanie do `cache/import` → podgląd → zastosowanie: zdjęcia, ustawienia, kody GTIN, na końcu zdarzenia + przebudowa + przeplanowanie przypomnień). Ustawienia → „Kopia zapasowa”: hasło ×2 z ostrzeżeniem, podgląd „co się zmieni”, wynik. Złe hasło → komunikat w oknie hasła. Scenariusz testu: `docs/device-tests/backup.md`.
   - Testy na urządzeniu robi lokalna sesja „tester” — `docs/device-testing.md`.
   - **Format v2 (od 1.0.1):** szyfrowanie porcjami po 1 MB (GCM na Androidzie buforuje całą wiadomość — przy dużych
     kopiach brakowało pamięci). Pliki v1 z wersji 1.0.0 nadal się importują. Opis: `BackupFile.kt`.
5. ~~**Synchronizacja Nearby**~~ — **porzucone** (decyzja właściciela, 2026-11-27). Dane między telefonami przenosi kopia `.medlog`.
6. **Szlif** — rotacja miejsc wkłucia, edycja profili produktów, statystyki (✅ 2026-12-22, §4), R8/minify (mniejszy APK).
7. **Wersja publiczna dla użytkowników 780G w Polsce** — ✅ **gotowe** (2026-11-30), szczegóły i odstępstwa w §15.7. Do zrobienia przez właściciela: klucz podpisu + sekrety, pierwszy tag.

### Odstępstwa od pierwotnego planu (etap 1)

- **AGP 9.3** ma wbudowany Kotlin — nie stosujemy wtyczki `kotlin-android`; KSP 2.3.11.
- Bez `kotlinx.serialization` — payloady zdarzeń budowane przez `org.json` (mniej zależności, format jawny).
- Ustawienia (imię, SN pompy, godziny ciszy) trzymane w **DataStore**, poza dziennikiem zdarzeń — przy synchronizacji/backupie pojadą jako osobny, znakowany czasem blok „last-writer-wins" (patrz §8). Dziennik zdarzeń przewiduje typ `SETTINGS_CHANGED`, ale w v1 nieużywany.
- `material-icons-extended` odrzucone (ważyło ~22 MB) — używamy `material-icons-core`.

### Odstępstwa (etap 2)

- ML Kit **modele wbudowane** (`com.google.mlkit:barcode-scanning`, `:text-recognition`) — działa w 100% offline, kosztem rozmiaru.
- **R8/minify włączone** wcześniej niż planowano (etap 6) + `abiFilters = ["arm64-v8a"]` (oba urządzenia to arm64). Bez tego APK z modelami ML Kit ważył ~99 MB; teraz release **~24 MB**, debug ~63 MB. Jeśli kiedyś potrzebny emulator x86 — usunąć `abiFilters`.
- Nowy typ zdarzenia `PLACEMENT_PHOTO_ADDED`; migracja Room 1→2 (kolumna `photoHashesCsv` w projekcji `placements` — event log nietknięty).
- Ustawienia aparatu / latarki: pominięte w v1 (autofocus CameraX wystarcza).

### Poprawki po przeglądzie (2026-10-25)

- Nauka GTIN działa: zapis wpisu ze skanu z nieznanym (lub poprawionym) kodem zapamiętuje GTIN → profil (`SeedGtins.shouldLearn`, testy). Wcześniej funkcja istniała, ale nie była wywoływana.
- Zdjęcia zapisywane w max. 2000 px na dłuższym boku (z obrotem EXIF przy zdjęciach z galerii) zamiast pełnej rozdzielczości aparatu — mniejsza kopia i PDF (`scan/PhotoSizing.kt`, testy). Dotyczy nowych zdjęć; stare zostają.
- Kopia w chmurze Google wyłączona (`data_extraction_rules.xml`); przenoszenie urządzenie→urządzenie obejmuje bazę (z WAL), zdjęcia i DataStore.
- Ustawienia mają znacznik `updatedAt` (zegar „last-writer-wins" dla kopii i synchronizacji).

### Odstępstwa (etap 3)

- Zdjęcia do reklamacji wybierane z galerii (systemowy selektor zdjęć) — bez robienia zdjęcia aparatem z poziomu okna awarii.
- Rodzaj zdjęcia odczytywany bezpośrednio ze zdarzeń (`MedlogRepository.reportPhotos`) — projekcje i schemat Room bez zmian, bez migracji.
- Sekcja „Reklamacje" (lista wygenerowanych zgłoszeń, §4.5) — nie w tym etapie; zgłoszenie generuje się z ekranu szczegółów.

---

## 14. Decyzje

**Ustalone:**
- Synchronizacja: Nearby Connections jako główny mechanizm + szyfrowany eksport/import pliku jako uzupełnienie i backup.
- Urządzenia: S23 Ultra + Galaxy Tab Active5, Android 15/16 → czysta ścieżka uprawnień, bez lokalizacji.
- Zestaw: MiniMed 780G + Guardian 4 (domyślny seed).
- Kolejność prac: etapami wg §13, każdy etap = działający APK. Zaczynamy od etapu 1 (rdzeń offline).
- DI: ręczny graf (`AppContainer`) — mniej zależności, apka jest mała.
- `minSdk 31`.

**Ustalone (druga runda):**
- v1 loguje **tylko wkłucia i sensory**. Zbiornik/bateria — później, jeśli się przydadzą (kategorie zostają w modelu, nieaktywne).
- Rotacja miejsc wkłucia — **etap 6**. W v1 miejsce ciała wybierasz ręcznie z listy, bez podpowiedzi.
- Blokada aplikacji (biometria/PIN) — **nie w v1**. Polegamy na blokadzie ekranu urządzenia.

**Ustalone (trzecia runda, 2026-10-25):**
- **Bez kopii w chmurze Google:** `<cloud-backup>` ma wykluczać bazę i zdjęcia (zostaje `<device-transfer>` przy konfiguracji nowego telefonu); jedyną kopią „na zewnątrz” jest plik `.medlog`.
- **Kopia `.medlog`: tylko hasło + wyraźne ostrzeżenie**, bez kodu odzyskiwania. Import wyłącznie scala (dokłada brakujące), bez trybu „zastąp”.
- **Ponaglenia po terminie co 24 h aż do zapisania wymiany** (zamiast limitu 24 h).
- Bez SQLCipher — wystarcza szyfrowanie urządzenia (FBE) + blokada ekranu + brak kopii w chmurze + szyfrowany eksport.
- Mockupy ekranów: projekt „MedLog — mockupy” na claude.ai (Design).

**Ustalone (czwarta runda, 2026-11-26) — aplikacja „pod mnie”:**
- Produkty: tylko **MiniMed Quick-set** (wkłucie) i **Guardian 4** (sensor). Pozostałe profile usunięte z seedu; stare wpisy w dzienniku mają własny model/REF, więc nic się nie psuje.
- Miejsca: wkłucie — noga L/P, brzuch L/P, pośladek L/P; sensor — ramię L/P (ok. 95%), czasem brzuch L/P. Stare „brzuch górny/dolny” zostają w modelu tylko do odczytu starych zdarzeń.
- Podpowiedź miejsca (wcześniej niż etap 6, prosta): sensor — przeciwne ramię niż ostatni sensor na ramieniu; wkłucie — miejsce najdawniej używane. Zawsze można zmienić.
- **Reklamacja tylko dla Guardian 4** (np. odpadnięty sensor). Przy wkłuciach przyciski PDF/tekstu reklamacji są ukryte; zdarzenia (awaria, wypadło, odczyn) nadal się zapisują.

**Ustalone (piąta runda, 2026-11-27 – 2026-11-30):**
- Przypomnienia **tylko dla wkłuć**; Guardian 4 kończy się sam, a pompa o tym informuje.
- Synchronizacja telefon ↔ tablet **porzucona** (sekcja usunięta z Ustawień).
- Dane do reklamacji: wpisz → „Zapisz” → widok z jednym przyciskiem „Edytuj”.
- Na „Dziś” przycisk **„Wymień na nowe”**; zapis nowego zamyka poprzednie (planowo albo „wypadło” dla sensora).
- Aplikacja **bez uprawnienia INTERNET** — także tego, które dokłada ML Kit (`tools:node="remove"`).

**Ustalone (szósta runda, 2026-12-16) — „Wypadł sensor”:**
- Przerwa bez sensora to normalny stan: `PLACEMENT_DISLODGED` z czasem wypadnięcia, bez następcy. Bez nowego typu zdarzenia i bez migracji;
  przerwa jest wyliczana z wpisów (`data/model/SensorGap.kt`), nie zapisywana.
- Czas wypadnięcia: od założenia do teraz, przy wymianie także nie później niż założenie nowego (`data/model/DislodgeTime.kt`).
  „X minut temu” liczy się od chwili zapisu.
- Przy wymianie z „Poprzedni sensor wypadł” podaje się, kiedy wypadł (domyślnie: przy założeniu nowego), więc czas noszenia w reklamacji jest prawdziwy.
- ~~Karta przerwy sensora tylko po wypadnięciu.~~ Zmienione 2026-12-28 (właściciel: „przy sensorze tak jak przy wkłuciu”):
  „Zdjęto sensor” z wyborem „Zdjęty” (`PLACEMENT_REMOVED`) / „Wypadł” (`PLACEMENT_DISLODGED`), karta przerwy po każdym
  zakończeniu ostatniego sensora. W szczegółach sensora „Wypadło” zostaje jak było.
- **Wkłucie (2026-12-21):** „Zdjęto wkłucie” zapisuje `PLACEMENT_REMOVED` albo, przy „Wypadło”, `PLACEMENT_DISLODGED`.
  Karta „Bez wkłucia od…” po każdym zakończeniu ostatniego wkłucia (`data/model/WearGap.kt`, dawniej `SensorGap`).
  „Wymień na nowe” dla wkłucia: „Poprzednie zdjęto wcześniej” + „Kiedy zdjęto”. Zbiornik zostaje aktywny, jak dotąd.

**Ustalone (siódma runda, 2026-12-22) — poprawianie wpisów:**
- Poprawka to `PLACEMENT_EDITED` tylko ze zmienionymi polami; pierwotne zdarzenia zostają. Jawny `null` czyści pole opcjonalne.
  Nowe opcjonalne pola: `profileId`, `manufacturer`, `removedAt`. Bez migracji Room (`data/model/PlacementEdit.kt`, `data/core/EditDiff.kt`).
- `removedAt` przesuwa koniec zakończonego wpisu, ale nigdy nie kończy noszonego. Raport reklamacyjny liczy czas z poprawionych dat.
- Zmiana daty założenia przesuwa też wpisy zapisane razem z tym (koniec poprzedniego, zbiornik); można to odznaczyć.
- „Założono” w historii wpisu pokazuje czas założenia, a nie czas zapisania wpisu.
- Poza zakresem: usuwanie wpisów, zmiana rodzaju (wkłucie ↔ sensor), zmiana sposobu zakończenia i cofanie zakończenia.

---

## 15. Wersja publiczna (plan, 2026-11-30)

Cel: darmowa aplikacja dla polskich użytkowników **MiniMed 780G**, „na własną odpowiedzialność”.
Zasady się nie zmieniają: bez kont, bez serwera, bez internetu, **bez dawek i porad**.
Aplikacja właściciela działa dalej tak samo — jego wybory to po prostu jedna z konfiguracji.

### 15.1 Kreator „Mój sprzęt” (etap 7a)

Przy pierwszym uruchomieniu użytkownik zaznacza swój sprzęt; zmiana później w Ustawieniach → „Mój sprzęt”.
Aplikacja pokazuje tylko zaznaczone produkty i miejsca.

**Pompa:** MiniMed 780G (jedyna na start; pole zostaje, żeby dało się dodać kolejne).

**Sensory** (czas noszenia z dokumentacji producenta; do sprawdzenia na ulotkach PL przed wydaniem):

| Sensor | Noszenie | Przypomnienia (domyślnie) | Uwagi |
|---|---|---|---|
| Guardian 4 | 7 dni | wyłączone | REF MMT-7040 |
| Simplera Sync | 6 dni + 24 h zapasu | wyłączone | REF do potwierdzenia z pudełka |
| Instinct (Abbott) | 15 dni | wyłączone | CE dla 780G od 03.2026; dostępność w PL niepotwierdzona |

Pompa sama ostrzega o końcu sensora, więc przypomnienia dla sensorów są domyślnie wyłączone; użytkownik może je włączyć.
Reklamacja (PDF/tekst) dostępna dla każdego sensora.

**Wkłucia:**

| Wkłucie | Noszenie | Uwagi |
|---|---|---|
| Quick-set | 3 dni | 90°, miękka kaniula, REF MMT-386/387/396/397 |
| Silhouette | 3 dni | kąt 30–45° |
| Sure-T | 3 dni | stalowa igła, dodatkowy plaster |
| Mio Advance | 3 dni | wbudowany aplikator |
| Extended | 7 dni | razem ze zbiornikiem Extended |

Reklamacja dla wkłuć: przełącznik w Ustawieniach (domyślnie wyłączony, jak teraz u właściciela).

**Miejsca na ciele:** pełna lista (ramię, brzuch, noga, pośladek, każde L/P, plus „inne”);
użytkownik zaznacza osobno miejsca dla wkłuć i dla sensorów. Podpowiedź miejsca jak teraz (`Sites.suggest`).

**Model danych:** wybory trzymane w DataStore (jak reszta ustawień, jadą w kopii `.medlog`).
Profile produktów dalej w seedzie (`SeedProfiles`) + mapa GTIN (`SeedGtins`) — dopisać GTIN-y z prawdziwych pudełek.
Wybór użytkownika filtruje seed; nic nie trafia do dziennika zdarzeń, więc bez migracji.

### 15.2 Zbiorniki — opcja (etap 7b)

Przełącznik „Śledź zbiorniki” w Ustawieniach (domyślnie wyłączony). Kategoria `RESERVOIR` już istnieje w modelu (nieaktywna).

| Zbiornik | Pojemność | Noszenie |
|---|---|---|
| MiniMed MMT-332A | 3,0 ml | z wkłuciem 3-dniowym |
| Extended MMT-342 | 3,0 ml | 7 dni (z wkłuciem Extended) |

- Zbiornik zmienia się razem z wkłuciem, więc **bez osobnych przypomnień**: w formularzu wymiany wkłucia
  pojawia się pole „Wymieniłem też zbiornik” (+ LOT ze skanu, do reklamacji np. przecieku).
- Zapis jako osobny wpis `RESERVOIR` (zwykłe `PLACEMENT_APPLIED`), żeby historia i reklamacja działały bez zmian w projektorze.

### 15.3 Każdy Android (etap 7c)

- **Duża czcionka:** układ działa przy czcionce systemowej 200% (bez stałych wysokości tekstu); przyciski min. 48 dp;
  opisy dla TalkBacka (`contentDescription`, semantyka); kontrast WCAG AA.
- **Tablety i składane:** od Androida 16 duże ekrany (≥ 600 dp) nie mogą blokować obrotu — układ adaptacyjny
  (window size classes): na szerokim ekranie lista + szczegóły obok siebie.
- **Edge-to-edge + tryb ciemny + kolory z tapety** (z gotowym motywem jako zapasem).
- **Starsze telefony:** `minSdk` z 31 na **26** (Android 8). Do sprawdzenia: CameraX, ML Kit, `PrintedPdfDocument`, alarmy, uprawnienie
  powiadomień (przed Androidem 13 nie trzeba prosić). Rozważyć `armeabi-v7a` (stare telefony 32-bit) kosztem rozmiaru —
  albo osobny APK per ABI.
- **Usypianie aplikacji przez producentów** (Samsung, Xiaomi, Huawei, Oppo…): ekran „Żeby przypomnienia działały”
  z instrukcją „Bez ograniczeń” dla danej marki i przyciskiem do ustawień baterii aplikacji.
- **Dokładne alarmy:** `USE_EXACT_ALARM` Google Play dopuszcza tylko dla budzików/kalendarzy. W wersji ze sklepu:
  `SCHEDULE_EXACT_ALARM` + prośba o zgodę (ekran ustawień systemu); bez zgody — alarm niedokładny i jasna informacja.
- **targetSdk 36** (wymóg Google Play od 31.08.2026 — już spełnione).
- Teksty do `strings.xml` (na razie tylko polski; ułatwi tłumaczenia).

### 15.4 Prawo i zaufanie (etap 7d)

To nie jest porada prawna — przed udostępnieniem warto zapytać URPL o klasyfikację.

- **Przeznaczenie:** dziennik i organizer wymiany sprzętu. Bez liczenia dawek, bez porad terapeutycznych,
  bez alarmów na podstawie glikemii — wtedy aplikacja zwykle nie jest wyrobem medycznym (MDR, reguła 11),
  ale decyduje deklarowane przeznaczenie.
- **Zastrzeżenie** przy pierwszym uruchomieniu (akceptacja) i w opisie: „to nie wyrób medyczny; używasz na własną
  odpowiedzialność; nie zastępuje pompy, jej alarmów ani lekarza; zawsze stosuj się do instrukcji producenta”.
- „Aplikacja niezależna, niezwiązana z Medtronic ani Abbott”; nazwy produktów tylko opisowo, **bez logo**.
- **RODO:** brak serwera i kont = dane tylko na telefonie użytkownika; krótka polityka prywatności (wymagana przez Google Play).
- Licencja kodu do decyzji (np. otwarta, „bez gwarancji”).

### 15.5 Dystrybucja (etap 7e)

Do decyzji właściciela:
- **Google Play** — konto dewelopera, polityka prywatności, formularz „Bezpieczeństwo danych” (nic nie jest zbierane),
  deklaracja aplikacji zdrowotnej, aktualizacje automatyczne. Wymaga zmiany alarmów (§15.3).
- **Plik APK** (np. GitHub Releases) — prościej, ale użytkownik musi zezwolić na instalację z nieznanych źródeł
  i sam pilnować aktualizacji.
- Klucz podpisu wydań poza gitem (jak teraz `keystore/`) — jego utrata = brak aktualizacji u użytkowników.

### 15.6 Kolejność i otwarte pytania

Kolejność: **7a → 7b → 7c → 7d → 7e**; każdy etap = działający APK, aplikacja właściciela bez zmian w działaniu.

Otwarte:
- REF/GTIN Simplera Sync, Instinct, Silhouette, Sure-T, Mio Advance, Extended — z prawdziwych pudełek.
- Czy Instinct jest dostępny w Polsce (refundacja, dystrybucja).
- Gdzie zgłasza się reklamację Instinct (Medtronic czy Abbott) — wpływa na treść PDF.
- Google Play czy APK.

Źródła (dostęp 2026-11-30): news.minimed.com (Instinct CE, 10.03.2026); minimed.com — porównanie sensorów i wkłuć;
professional.minimed.com (Simplera Sync 6 dni + 24 h); FDA K210714 (zbiornik Extended MMT-342, 3 → 7 dni);
android-developers.googleblog.com (aplikacje adaptacyjne, Android 16/17); support.google.com/googleplay (target API);
gov.pl/web/urpl (klasyfikacja MDR).

### 15.7 Stan realizacji (2026-11-30)

Decyzje właściciela (2026-11-30): REF/GTIN brakujących produktów dostaniemy od użytkowników; Instinct jest dostępny
w Polsce; komu użytkownik wysyła reklamację — nie nasza sprawa (raport jest ogólny); dystrybucja: **APK na GitHubie**.

- **7a ✅** Katalog (`SeedProfiles`): 3 sensory, 5 wkłuć, 2 zbiorniki; nieznane REF puste → dopasowanie po nazwie
  (`ProfileMatcher`, `LabelTextParser`). Kreator `ui/setup/` (zastrzeżenie → sensory → wkłucia → miejsca), ustawienia
  w `MedlogSettings` (DataStore + kopia `.medlog`, stare pliki bez nowych pól → wartości domyślne).
  Wartości domyślne = konfiguracja pierwotnego właściciela, a instalacja z danymi pomija kreator — u niego nic się nie zmienia.
  Opcje: przypomnienia dla sensora (domyślnie wył.), reklamacje wkłuć (wył.), zbiorniki (wył.).
- **7b ✅** Zbiornik jako osobny wpis `RESERVOIR` (bez przypomnień, bez miejsca na ciele), zapis razem z wkłuciem,
  zamyka poprzedni zbiornik; linia „Zbiornik: …” na ekranie Dziś. Extended → MMT-342, reszta → MMT-332A.
- **7c ✅** `minSdk 26`; ABI `arm64-v8a` + `armeabi-v7a` (release ~32 MB; `-PwithX86` tylko do emulatora);
  `SCHEDULE_EXACT_ALARM` dla Androida 12; lint `NewApi` czysty. Tablety: `NavigationRail` od 600 dp i treść max 720 dp.
  Duża czcionka: sprawdzone 200% na 1080×2340 — poprawione steppery (etykieta nad przyciskami) i wiersze.
  Wiersze z checkboxem/przełącznikiem = cały wiersz klikalny, min. 48 dp, rola dla TalkBacka. Ekran baterii per marka.
  `strings.xml` — **odłożone** (tylko polski).
- **7d ✅** Zastrzeżenie przy pierwszym uruchomieniu (akceptacja) i w „O aplikacji”; `LICENSE` (MIT); `PRIVACY.md`.
  Wniosek do URPL o klasyfikację — decyzja właściciela, nie wysłany.
- **7e ✅** (zmienione 2026-11-30) `scripts/release.sh`: klucz tylko na komputerze właściciela, podpis lokalnie,
  sprawdzenie odcisku certyfikatu, APK na gałęzi `apk` (jeden commit z najnowszym plikiem), tag `vX.Y.Z`.
  Bez sekretów na GitHubie. Wcześniejszy `release.yml` (sekrety w GitHub Actions) usunięty.
  `versionName 1.0.0`.

Sprawdzone na emulatorze Pixel Tablet (Android 14, x86_64): kreator, filtrowanie produktów i miejsc, zbiornik,
wymiana (stare wkłucie i zbiornik zamknięte, kolejne miejsce podpowiedziane), Ustawienia, 200% czcionki na wymiarach
telefonu, release po R8 (kreator → Dziś bez błędów).
**Niesprawdzone:** prawdziwy Android 8–11 (brak obrazu emulatora), Android 12 z prośbą o dokładne alarmy,
telefony 32-bit, skan etykiet nowych produktów, TalkBack na żywo.
