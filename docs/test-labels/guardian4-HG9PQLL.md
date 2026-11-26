# Etykieta testowa — Guardian 4 Sensor

Zdjęcie tylnej etykiety opakowania (dostarczone przez użytkownika, 2026-09-08).
Służy jako wzorzec do testów parsera GS1 i OCR.

## Dane widoczne na etykiecie (human-readable)

| Pole | Wartość |
|---|---|
| Produkt | Guardian 4 Glucose Sensor |
| Producent | Medtronic MiniMed, Northridge CA / Medtronic B.V., Heerlen NL |
| REF | `MMT-7040` |
| LOT `(10)` | `HG9PQLL` |
| Data produkcji (ikona fabryki) | `2026-07-29` |
| Data ważności `(17)` | `2027-07-29` |
| GTIN `(01)` | `00763000523794` |
| `(91)` | `M003366C001_4` |
| `(92)` | `7005929J106` |
| Sterylizacja | STERILE R (radiacyjna) |
| Przechowywanie | +2°C … +27°C |

## Oczekiwany łańcuch GS1 z DataMatrix (do potwierdzenia skanem)

Element string (AI bez nawiasów, FNC1/GS po polach zmiennej długości):

```
01 00763000523794      GTIN
17 270729              ważność RRMMDD  -> 2027-07-29
10 HG9PQLL             LOT (zmiennej długości -> zakończony GS)
91 M003366C001/4       informacja wewnętrzna producenta
92 7005929J106         informacja wewnętrzna producenta
```

Parser ma z tego wyciągnąć: `gtin=00763000523794`, `expiry=2027-07-29`, `lot=HG9PQLL`.
Brak `(21)` — sensor nie ma numeru seryjnego na opakowaniu (SN jest na transmiterze).

## Oczekiwane dopasowanie profilu

GTIN `00763000523794` → profil `guardian4` (Guardian 4 Sensor, 7 dni noszenia).

## Do OCR (gdy brak/niepełny kod)

Wyrażenia mają złapać: `REF MMT-7040`, `LOT HG9PQLL`, dwie daty `RRRR-MM-DD`
(nowsza = ważność, starsza = produkcja).

## Wynik na prawdziwej etykiecie (S23 Ultra, 2026-11-26)

Etykieta z woreczka sensora, LOT `HG9S7NT`. Aplikacja odczytała: GTIN `00763000523794`,
LOT `HG9S7NT`, ważność `2027-09-03`, produkcja `2026-09-03`, REF (OCR) `MMT-7040`,
produkt (OCR) `Guardian 4 Sensor`, profil rozpoznany po kodzie. Wszystko zgodne z etykietą.
SN pusty — zgodnie z oczekiwaniem (brak `(21)`).

## Quick-set (S23 Ultra, 2026-11-26)

Etykieta MiniMed Quick-set 9 mm / 60 cm, REF `MMT-397A`, LOT `6011821`, GTIN `05705244017573`
(nadrukowany jako „GTIN …”, nie „(01)”). Zdjęcie robione z ekranu monitora — DataMatrix się
nie odczytał, OCR tak: LOT, produkcja `2025-02-01`, ważność `2028-01-01`, REF i nazwa poprawne.
Profil `quickset` dopasowany po REF (`ProfileMatcher`). Nie sprawdzono jeszcze kodu z prawdziwego pudełka.
