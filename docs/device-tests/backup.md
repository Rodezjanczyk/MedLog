# Scenariusz: kopia zapasowa `.medlog` (etap 4b)

Gałąź: `claude/relaxed-cerf-tm877z`. Build: debug. Start: `./scripts/device-test.sh start backup`, `install`.
Wymaga choć jednego wpisu ze zdjęciem (np. po scenariuszu `pr1.md`).

| # | Kroki | Zapisz | Oczekiwane |
|---|---|---|---|
| B1 | Ustawienia → „Eksportuj kopię…”. Hasło `test1234`, powtórz `test12345`. | `ui b1` | Błąd „Hasła się różnią”, przycisk zapisu nieaktywny. |
| B2 | Popraw powtórzenie na `test1234` → „Wybierz miejsce i zapisz” → w selektorze zapisz w Pobranych (nazwa domyślna `medlog-RRRR-MM-DD-GGMM.medlog`). | `shot b2-wynik` | Okno „Kopia zapisana” z liczbą wpisów, zdjęć i rozmiarem. |
| B3 | `adb shell ls -l /sdcard/Download/ \| grep medlog` | wynik w raporcie | Plik istnieje, rozmiar zgodny z oknem. |
| B4 | „Importuj kopię…” → wybierz ten plik → hasło `zlehaslo`. | `ui b4` | „Błędne hasło albo plik jest uszkodzony.”, okno hasła zostaje. |
| B5 | Hasło `test1234`. | `shot b5-podglad` | Podgląd: Wpisy +0, Zdjęcia +0 (te same dane), „Ustawienia: na urządzeniu nowsze — bez zmian” lub „brak zmian”; przycisk „OK”. |
| B6 | Odinstaluj debug (`adb uninstall pl.medlog.debug`), zainstaluj ponownie (`install`), importuj ten sam plik z hasłem `test1234`. | `shot b6-podglad`, potem `shot b6-wynik` | Podgląd: +N wpisów, +M zdjęć, ustawienia przyjęte; po imporcie te same wpisy na Dziś/Historii, zdjęcia w szczegółach, imię pacjenta w Ustawieniach. |
| B7 | Zaimportuj ten sam plik drugi raz. | `ui b7` | Wpisy +0, zdjęcia +0 — nic się nie dubluje. |
| B8 | Zaimportuj dowolny inny plik (np. zrzut PNG z `/sdcard/Pictures`). | `ui b8` | „Błędne hasło…” albo „To nie jest plik kopii MedLog.” — bez awarii aplikacji. |
| B9 | `alarms`, `log` | pliki | Alarmy zaplanowane dla aktywnych wpisów po imporcie; brak `FATAL EXCEPTION`. |
