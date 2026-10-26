# Testy na urządzeniu — sesja „tester”

Sesja Claude w chmurze nie widzi telefonu. Dlatego testy na urządzeniu robi **druga sesja Claude
na komputerze właściciela** (Claude Desktop albo `claude` w terminalu w folderze repo), z telefonem
podłączonym przez `adb`. Wyniki wracają do sesji w chmurze **przez git**.

```
sesja w chmurze ──(gałąź z kodem + scenariusz w docs/device-tests/)──▶ tester na PC + telefon
sesja w chmurze ◀──(gałąź device-reports: REPORT.md, zrzuty, UI, logcat, PDF)── tester
```

## Instrukcja dla sesji „tester” (wklej jej to)

> Jesteś testerem MedLog na urządzeniu. Przeczytaj `CLAUDE.md` i `docs/device-testing.md`.
> 1. `git fetch && git checkout <gałąź z zadania>` (domyślnie `claude/relaxed-cerf-tm877z`), `git pull`.
> 2. `adb devices` — ma być jeden telefon. Potem `./scripts/device-test.sh start <nazwa>` i `./scripts/device-test.sh install`.
> 3. Przejdź scenariusz z `docs/device-tests/<plik>.md` krok po kroku. Do klikania używaj
>    `./scripts/device-test.sh tap "<tekst>"` albo `adb shell input tap x y` (współrzędne z `ui`).
>    Przy każdym przypadku zapisz to, co scenariusz każe (`shot`, `ui`, `alarms`, `notif`, `claim`, `log`).
> 4. W `REPORT.md` biegu dopisz każdy przypadek: `T<n> PASS/FAIL/BLOKADA — co widać — nazwy plików`.
>    Przy FAIL: dokładne kroki, co oczekiwane, co jest, i `log`.
> 5. Commit **tylko** katalogu `device-reports/<bieg>/` na gałąź `device-reports`:
>    `git stash -u` (jeśli trzeba), `git switch device-reports || git switch -c device-reports origin/main`,
>    dodaj katalog, commit, `git push -u origin device-reports`. Nigdy na `main` ani na gałąź z kodem.
> 6. Napisz mi jedną linię: „Raport <bieg> wypchnięty, X PASS / Y FAIL”.
> Nie poprawiaj kodu aplikacji — tylko testuj i raportuj. Nie zmieniaj ustawień telefonu poza
> wskazanymi w scenariuszu (np. skala czcionki) i przywróć je na końcu.

## Zasady

- **Tylko build debug** (`pl.medlog.debug`) — ma osobne dane, nie dotyka prawdziwej aplikacji `pl.medlog`.
- **Tylko dane testowe** (np. pacjent „Test Testowy”, SN pompy „NG0000000T”). Zrzuty trafiają do repozytorium —
  żadnych prawdziwych danych zdrowotnych ani zdjęć ciała.
- Zrzut ekranu tylko tam, gdzie trzeba coś zobaczyć; zwykle wystarczy `ui` (tekst ekranu, tańszy).
- Skrypt zakłada Git Bash na Windows (jak `scripts/build-install.sh`); `adb` z `%LOCALAPPDATA%\Android\Sdk`.
