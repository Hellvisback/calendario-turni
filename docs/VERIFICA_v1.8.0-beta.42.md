# TurniSync 1.8.0-beta.42

Versione Android 87, package personale `com.turni.calendario` con firma originale (`cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`, SHA-256 APK `B90628F41439AB8C804CAF48A61202C8B0D8C9022B490851C9F44BA4423245C0`, dimensione `3714349` byte).

## Fix centratura numero giorno in Rotazione

- **Numero del giorno sempre centrato (`NativeMonthCanvas.kt`, `CalendarEditInteractionTest.kt`):**
  - Impostato `dateCenter = center` in modo costante per tutte le modalità, eliminando lo spostamento orizzontale (`-3.5.dp` / `+1.dp`) che decentrava il numero del giorno selezionato all'avvio della rotazione sia nel calendario principale (`CalendarScreen`) sia nella schermata interattiva di prova (`CalendarPractice`).
  - Ricalibrato `calendarCycleMarkerLayout` con pillola M3 Expressive simmetrica (`9.2 x 10.5 dp` a 1 cifra, `11.5 x 10.5 dp` a 2+ cifre, raggio `3.8 dp`) posizionata chiaramente all'esterno dei box `Oggi`/`Festa` centrati e ben staccata all'interno del bordo concentrico di selezione (`focusInset = inset + 0.65.dp`), verificata su celle da `360dp` e `412dp`.

## Verifiche eseguite e limiti

- `scripts/check-android.ps1 -JavaHome "C:\Users\marco\.jdks\liberica-17.0.2"` (`assembleBeta` con R8 + `lintVitalBeta` + `testDebugUnitTest`): **65 suite, 575 test unitari, 0 fallimenti, 0 errori, 0 saltati** (incluso `cycleMarkerPillClearsSelectionStrokeAndDateRowOnNarrowCells` su `46.85dp` e `54.3dp`).
- Verificato `android-app/app/build/outputs/apk/beta/app-beta.apk` tramite `aapt2 dump badging` e `apksigner verify --print-certs`: package `com.turni.calendario`, `versionCode='87'`, `versionName='1.8.0-beta.42'`, certificato `cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`.
- La verifica visiva su dispositivo fisico non è stata eseguita in questa sessione; la distribuzione `beta.42` conserva la firma personale originale (`cf099674...`), quindi aggiorna direttamente `com.turni.calendario` esistente senza perdere dati locali.
