# Scenariusz: „Zdjęto wkłucie” i przerwa bez wkłucia

Gałąź: `brak-wklucia`. Build: debug. **Tylko emulator albo urządzenie bez prawdziwych danych.**
Przygotowanie: dodaj ręcznie wkłucie Quick-set założone **wczoraj**.

| # | Kroki | Zapisz | Oczekiwane |
|---|---|---|---|
| K1 | Dziś. | `ui k1` | Pod „Wymień na nowe” przy wkłuciu jest „Zdjęto wkłucie”. |
| K2 | „Zdjęto wkłucie”. | `shot k2` | Zaznaczone „Zdjęte” i „Teraz”, wynik „Zdjęto: …”. Po „Wypadło” wynik „Wypadło: …”. |
| K3 | Wpisz `99999` minut. | `ui k3` | „To wcześniej niż założenie.”, „Zapisz” nieaktywne. |
| K4 | „Zdjęte”, „30 min temu”, „Zapisz”. | `shot k4` | Karta „Bez wkłucia od GG:MM (30 min)”, „Poprzednie zdjęto”, „Dodaj wkłucie”. Brak napisu „Nic nie jest założone”. |
| K5 | Dotknij karty. | `ui k5` | Szczegóły: „Wymiana planowa”, „Zdjęto” = czas z K4. |
| K6 | „Dodaj wkłucie” (wczoraj), potem „Wymień na nowe”, zaznacz „Poprzednie zdjęto wcześniej”, „1 godz. temu”, „Zapisz”. | `ui k6` | Stare wkłucie zdjęte godzinę temu, nowe aktywne. |
| K7 | „Zdjęto wkłucie” → „Wypadło” → „Teraz” → „Zapisz”. | `ui k7` | Karta z „Poprzednie wypadło”. |
| K8 | `alarms` | `alarms` | Brak alarmów dla zdjętego wkłucia. |
| K9 | `font 2.0` na Dziś z obiema kartami. Potem `font 1.0`. | `shot k9` | Teksty się zawijają, nic nie jest ucięte. |
