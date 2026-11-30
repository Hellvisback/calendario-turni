# TurniSync 1.8.0-beta.41

Versione Android 86, package personale `com.turni.calendario` con firma originale (`cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`, SHA-256 APK `D242008CBE2F423AD9CF173E8825A63B0D198BA42F076CCBF98478B286B624CA`, dimensione `3714349` byte).

## Novità e correzioni su Rotazioni e Campiture (Calendario principale e Prova iniziale)

- **Campiture diagonali continue sopra l'intestazione settimana (`NativeMonthCanvas.kt`, `CalendarScreen.kt`, `CalendarPractice.kt`):**
  - Estratto l'helper condiviso `drawCalendarEditHatch` ancorato a una coordinata verticale comune (`yOffset` / `hatchHeaderOffset`), estendendo senza interruzioni le campiture diagonali della modalità modifica sopra la riga dei giorni della settimana (`L M M G V S D` / `D L M M G V S`) sia nel calendario reale sia nella schermata interattiva di prova dell'onboarding (inclusa la spazzata cobalto animata iniziale).
- **Riquadro selezione Material 3 Expressive + badge ciclo rotazione (`1`, `2`, ...) senza compenetrazioni (`NativeMonthCanvas.kt`, `CalendarEditInteractionTest.kt`):**
  - Ridisegnata la selezione/ancora della cella in stile Material 3 Expressive con riempimento tonale morbido (`lerp`), angoli espressivi e cornice perimetrale concentrica (`focusInset = inset + 0.9.dp`, `focusRadius = 9.1.dp`) accompagnata da fade-in `anchorReveal` anche in modalità `ROTATION`.
  - Spostato il badge di ripetizione ciclo (`calendarCycleMarkerLayout`) dentro una pillola arrotondata allineata all'asse della riga data (`centerY = 13.dp`, `width = 10/12.5.dp`, riempimento solido cobalto su `1` e tonale su `2+`), lasciando spazio netto tra il bordo della cella, la data/festività e la campanella anche su schermi compatti da `360dp`.
- **Onda di colore su tutti i turni modificati dalla rotazione (`NativeMonthCanvas.kt`, `CalendarScreen.kt`, `CalendarPractice.kt`):**
  - Esteso `CalendarPaintRequest` con `perDateDefinitions: Map<LocalDate, String>` e aggiunto `calendarPaintCellReveal` per animare in cascata morbida ogni giorno applicato dalla rotazione con il colore del rispettivo turno assegnato (non più il solo ultimo giorno toccato), sia nel calendario principale sia nelle lezioni/prova libera del tutorial.

## Verifiche eseguite e limiti

- `scripts/check-android.ps1 -JavaHome "C:\Users\marco\.jdks\liberica-17.0.2"` (`assembleBeta` con R8 + `lintVitalBeta` + `testDebugUnitTest`): **65 suite, 575 test unitari, 0 fallimenti, 0 errori, 0 saltati** (inclusi `rotationPaintRequestTracksPerDateDefinitionsAndStaggersReveal` e `cycleMarkerPillClearsSelectionStrokeAndDateRowOnNarrowCells` in `CalendarEditInteractionTest`).
- Verificato `android-app/app/build/outputs/apk/beta/app-beta.apk` tramite `aapt2 dump badging` e `apksigner verify --print-certs`: package `com.turni.calendario`, `versionCode='86'`, `versionName='1.8.0-beta.41'`, certificato `cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`.
- **Dispositivo fisico Realme 8 Pro (`cb08bc57`, `com.turni.calendario.setupqa`):** compilata e installata la build QA con le nuove modifiche, ma non è stato possibile acquisire screenshot visivi dal vivo in questa sessione perché il telefono risultava con schermata di blocco PIN/biometrica attiva.
- La distribuzione `beta.41` conserva la firma personale originale (`cf099674...`), quindi aggiorna direttamente `com.turni.calendario` esistente senza perdere dati locali.
