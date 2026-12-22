# Scenariusz: poprawianie zapisanych wpisów

Gałąź: `poprawianie-wpisow`. Build: debug. **Tylko emulator albo urządzenie bez prawdziwych danych.**
Przygotowanie: w „Mój sprzęt” włącz zbiorniki. Dodaj Quick-set założony **4 dni temu**, potem „Wymień na nowe” z datą **wczoraj**.

| # | Kroki | Oczekiwane |
|---|---|---|
| P1 | Historia → aktywne wkłucie → „Popraw dane”. | Pola wypełnione zapisanymi danymi, „Zapisz poprawki” nieaktywne. |
| P2 | „Założono” na pojutrze. | „Założenie jest w przyszłości.”, zapis zablokowany. |
| P3 | „Założono” 5 dni temu. | „To wcześniej niż założenie poprzedniego.”, zapis zablokowany. |
| P4 | „Założono” 2 dni temu, inne miejsce, ważność `20270331`, „Zapisz poprawki”. | Szczegóły z nowymi danymi, ważność `2027-03-31`. |
| P5 | Historia. | Poprzednie wkłucie i poprzedni zbiornik zdjęte 2 dni temu, nowy zbiornik założony 2 dni temu. |
| P6 | Alarmy aplikacji (`alarms`). | Przypomnienia o wkłuciu przesunięte o dobę wcześniej. |
| P7 | Zdjęte wkłucie → „Popraw dane” → „Zdjęto” 3 dni temu → zapis. | Nowy czas zdjęcia; w „Historia” wpis „Poprawiono dane” z „było → jest”. |
| P8 | Ekran „Popraw wpis” przy czcionce 2.0. | Teksty się zawijają, nic nie jest ucięte. |

2026-12-22: P1–P8 przeszły na emulatorze (Android 14, 1080×2340); przycisku „Zapisz poprawki” w P1–P3 nie oglądano osobno.
Koniec sensora i raport reklamacyjny po poprawce: tylko testy jednostkowe.
