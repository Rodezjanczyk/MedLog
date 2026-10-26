# Scenariusz: PR #1 (PDF reklamacji, poprawki po przeglądzie, filtry Historii)

Gałąź: `claude/relaxed-cerf-tm877z`. Build: debug. Na start: `./scripts/device-test.sh start pr1`, `install`.

**Przygotowanie zdjęć testowych** (bez zdjęć ciała): zrób 2 zrzuty ekranu telefonu jako „zdjęcia”:
```
adb shell screencap -p /sdcard/Pictures/medlog-test-1.png
adb shell input keyevent KEYCODE_HOME && adb shell screencap -p /sdcard/Pictures/medlog-test-2.png
adb shell content call --method scan_volume --uri content://media --arg external_primary
```

| # | Kroki | Zapisz | Oczekiwane |
|---|---|---|---|
| T1 | Uruchom aplikację. Jeśli pyta o powiadomienia — **odmów**. | `shot t1-dzis` | Ekran Dziś z czerwonym banerem „Powiadomienia są wyłączone”. |
| T2 | Kliknij „Włącz powiadomienia” w banerze, włącz je w ustawieniach systemu, wróć (`adb shell input keyevent BACK`). | `ui t2-dzis` | Baner zniknął. |
| T3 | Ustawienia: wpisz pacjenta „Test Testowy”, SN pompy „NG0000000T”. Dodaj **sensor** ręcznie: Guardian 4, Ramię — lewe, czas założenia **3 dni temu**, LOT „HG9PQLL”, ważność „2027-07-29”. | `ui t3-dzis` | Na Dziś karta sensora z licznikiem ok. 4 dni. |
| T4 | `alarms` | `alarms` | Kilka alarmów dla `pl.medlog.debug` (ostrzeżenie, termin, +12 h, ponaglenie dzienne). |
| T5 | Ustawienia → „Wyślij testowe powiadomienie”. `adb shell cmd statusbar expand-notifications` | `shot t5-powiadomienie`, `notif` | Powiadomienie widoczne, polskie znaki poprawne. Potem `adb shell cmd statusbar collapse`. |
| T6 | Wejdź w szczegóły sensora → sekcja Zdjęcia → „+ Pudełko” → wybierz `medlog-test-1`. | `ui t6-szczegoly` | Miniatura w sekcji Zdjęcia; w historii wpis „Zdjęcie — Opakowanie / etykieta”. |
| T7 | „Zgłoś awarię”: objaw „Brak odczytów”, komunikat „SENSOR UPDATING”, uwagi „test”. W oknie: „+ Ekran błędu” → `medlog-test-2`. Zapisz awarię. | `shot t7-okno-awarii` (przed zapisem), `ui t7-po` | Okno pokazuje miniaturę i „Zdjęcia: ekran błędu”; po zapisie status Awaria. |
| T8 | „Log reklamacyjny — PDF ze zdjęciami”. | `shot t8-udostepnianie`, potem `claim` | Arkusz udostępniania. W `claim/`: PDF `reklamacja-…-hg9pqll-….pdf` + `01-opakowanie-etykieta.jpg` + `02-ekran-bledu.jpg`. Zamknij arkusz (BACK). |
| T9 | Otwórz PDF z `claim/` (Read) i opisz w raporcie: polskie znaki, czas noszenia „z deklarowanych 7 dni”, strona ze zdjęciami (2 miniatury z podpisami), obrót zdjęć, liczba stron, rozmiar pliku. | — | Wszystko czytelne, „Strona X z N” w stopce. |
| T10 | „Log jako tekst (do wklejenia w e-mail)”. | `shot t10-tekst` | Arkusz udostępniania z tekstem. BACK. |
| T11 | `font 1.3`, otwórz Historię. Potem `font 1.0`. | `shot t11-historia` | „Awarie” w jednej linii; filtry przewijają się w bok zamiast łamać tekst. |
| T12 | `log` | `logcat.txt` | Brak `FATAL EXCEPTION` dla `pl.medlog.debug`. |

Poza zakresem testera (zrobi właściciel ręcznie): skan prawdziwego pudełka i nauka nowego GTIN, wysyłka maila do skrzynki.
