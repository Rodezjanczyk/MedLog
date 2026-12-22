# Scenariusz: zakładka „Statystyki”

Gałąź: `statystyki`. Build: debug. **Tylko emulator albo urządzenie bez prawdziwych danych.**
Przygotowanie: kilka zdjętych wkłuć i sensorów, w tym jedno „Wypadło”.

| # | Kroki | Zapisz | Oczekiwane |
|---|---|---|---|
| S1 | „Statystyki” na dole. | `shot s1` | Karta na każdy produkt, wkłucia przed sensorami. Noszone teraz nie są liczone. |
| S2 | „Ostatnie 30 dni”. | `ui s2` | Liczą się tylko zdjęte w ostatnich 30 dniach. |
| S3 | `font 2.0`, potem `font 1.0`. | `shot s3` | Nazwy zakładek w jednej linii, nic nie jest ucięte. |
| S4 | Pusty dziennik (po „Mój sprzęt”). | `ui s4` | „Statystyki pojawią się, gdy…”. |
