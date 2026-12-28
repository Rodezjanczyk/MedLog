# Scenariusz: „Zdjęto sensor” (zdjęty / wypadł) i przerwa bez sensora

Gałąź: `wypadl-sensor`. Build: debug. Start: `./scripts/device-test.sh start wypadl-sensor`, `install`.
**Tylko emulator albo urządzenie bez prawdziwych danych** (scenariusz dopisuje i zamyka sensory).
Na telefonie właściciela: najpierw jego zgoda i kopia danych, nigdy `pm clear`.

Przygotowanie: dodaj ręcznie sensor Guardian 4, założony **wczoraj** o tej samej godzinie.

| # | Kroki | Zapisz | Oczekiwane |
|---|---|---|---|
| W1 | Dziś. | `ui w1` | Pod „Wymień na nowe” w części Sensor jest „Zdjęto sensor”, przy wkłuciu „Zdjęto wkłucie”. |
| W2 | „Zdjęto sensor”. | `shot w2` | Zaznaczone „Zdjęty” i „Teraz”, pole minut „0”, „Zdjęto: …” z bieżącą godziną, „Zapisz” aktywne. Po „Wypadł” wynik „Wypadł: …”. |
| W3 | Kliknij „15 min temu”, potem wpisz w pole `40`, potem ustaw godzinę w „Kiedy”. | `ui w3` | Za każdym razem zmienia się jeden wynik „Wypadł: …”; po wpisaniu 40 żaden szybki przycisk nie jest zaznaczony. |
| W4 | Wpisz `99999`; potem wyczyść pole; potem wybierz jutrzejszą datę. | `ui w4` | Kolejno: „wcześniej niż założenie”, „Wpisz, ile minut temu”, „w przyszłości”; „Zapisz” nieaktywne. |
| W5 | „Anuluj”. | `ui w5` | Nic się nie zapisało, sensor dalej aktywny. |
| W6 | „Zdjęto sensor” → „Wypadł” → „15 min temu”, notatka „test” → „Zapisz”. | `shot w6` | Karta „Bez sensora od GG:MM (15 min)”, „Poprzedni wypadł”, przycisk „Dodaj sensor”. Formularz się nie otworzył. |
| W7 | Dotknij karty. | `ui w7` | Szczegóły tamtego sensora: „Wypadło / odkleiło się”, „Zdjęto” = czas z W6, notatka w historii, przyciski reklamacji. |
| W8 | „Log jako tekst”. | `shot w8` | Czas noszenia kończy się w chwili wypadnięcia. |
| W9 | Dziś → „Dodaj sensor” → „Zapisz”. | `ui w9` | Karta przerwy zniknęła, jest nowy sensor. |
| W10 | Dodaj nowy sensor przez „Wymień na nowe”: zaznacz „Poprzedni sensor wypadł”, sprawdź „Kiedy wypadł”, wybierz czas między założeniem starego a nowego, „Zapisz”. | `shot w10`, `ui w10-historia` | Domyślnie „Przy założeniu nowego”. Stary wpis ma wybrany czas wypadnięcia, nowy jest aktywny. |
| W11 | W szczegółach aktywnego sensora „Wypadło”; to samo w szczegółach wkłucia. | `ui w11` | Sensor: to samo okno co na Dziś. Wkłucie: stare okno „Wypadło / odkleiło się”. |
| W12 | `font 2.0`, okno „Zdjęto sensor”. Potem `font 1.0`. | `shot w12` | Przyciski się zawijają, okno się przewija, „Zapisz” i „Anuluj” widoczne. |
| W13 | `log` | `logcat.txt` | Brak `FATAL EXCEPTION`. |
| W14 | Nowy sensor, „Zdjęto sensor” → „Zdjęty” → „Teraz” → „Zapisz”. | `ui w14` | Karta „Bez sensora od…”, „Poprzedni zdjęty”; w szczegółach „Wymiana planowa”. |
