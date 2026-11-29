# TurniSync 1.8.0-beta.39

Versione Android 84, package personale `com.turni.calendario` con firma originale (`cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`, SHA-256 APK `82D63ADF92D6CA3079F48C9D997BB87A83CE698A5F6ABAA0A87F7185F55F7D75`, dimensione `3599661` byte).

## Novità e correzioni grafiche/funzionali

- **Statistiche Material 3 Expressive più organiche e giocose (`ReportExpressiveShapes.kt`, `ReportScreen.kt`, `ReportExpressiveShapesTest.kt`):**
  - Sostituite le silhouette geometriche rigide (`hexagon`, `octagon`, `squircle`, `circle`, `arch`, `cushion`) con un pool di 12 forme organiche morbide (`flower`, `clover`, `sunny`, `scallop`, `cloud`, `softBurst`, `pebble`, `cookie4`, `softDiamond`, `droplet`, `puffy`, `bloom`) tramite spline polari a raggio interno ampio (`>= 0.78`) per garantire la piena leggibilità di nome, conteggio e ore nei badge turno.
  - Rinnovato `ReportDistributionDial` mantenendo alta visibilità dei colori pastello (`shiftDisplayColor`) e bordo hairline di contrasto, aggiungendo un contorno centrale morbido `scallop`, traccia arrotondata e archi spessi `13.8.dp` a estremità a capsula (`sweep = 280f` da `130f`) con reveal fluido guidato da `animation.value`.
- **Anno coerente col pulsante "Oggi" e fix glitch tendina cambio lavoro (`CalendarScreen.kt`, `SiteWorkMenu.kt`, `SettingsScreen.kt`):**
  - Impostato il colore dell'anno nell'intestazione mensile di `CalendarScreen` su `BrandInk`, allineandolo visivamente al pulsante *"Oggi"*.
  - Risolto il flicker di scomparsa/riapparsa della tendina `SiteWorkMenu` rimuovendo `AnimatedVisibility` all'interno di `Popup` e gestendo apertura/chiusura con `MutableTransitionState` + `updateTransition` su solo `Modifier.graphicsLayer` (`TransformOrigin(0.88f, 0f)`), `AnchoredWorkMenuPositionProvider` bloccato durante apertura/chiusura, congelamento di lista/profilo attivo in chiusura, commit differito di `onChoose` al termine dell'uscita e debounce di `260 ms` su `CalendarScreen` e `SettingsScreen`.
- **Righe Reperibilità/Sveglie uniformi al tocco e dialog Elimina semplificato (`SettingsScreen.kt`):**
  - Spostato il feedback grigio arrotondato di pressione (`RoundedCornerShape(14.dp)`) sull'intera riga esterna di `TogglePreferenceRow`, così al tap di *Reperibilità* o *Sveglie* l'intera voce si evidenzia attorno alla sola capsula del `TurniSwitch` (senza riquadri scoperti), preservando il tocco indipendente sullo switch.
  - Ridotto a **3 secondi** il conto alla rovescia di sicurezza di `PreferenceDeleteDialog` e sostituite le checkbox impilate con due card radio mutuamente esclusive (*"Elimina solo turni e dati"* / *"Elimina tutto e riparti dal tutorial iniziale"*).
- **Spiegazioni esterne alle regole statistiche (`StatisticsRulesScreen.kt`):**
  - Aggiunti sottotitoli sintetici esterni sopra le card di *"Esclusioni nei festivi"* e *"Sostituzioni di turno"* tramite `StatisticsSectionHeader` per chiarire subito l'effetto di ciascuna regola.
- **Ripristino backup più compatto (`CloudBackupScreen.kt`):**
  - Mostrati di default solo gli ultimi **3** backup sia nei dialog di ripristino Google Drive sia nei backup locali, con pulsante *"Tutti i backup (N)"* per espandere/richiudere inline la lista completa scorrevole (`BackupHistoryDialog`).
- **Regole personalizzabili per l'azzeramento dei turni consecutivi (`ShiftModels.kt`, `MinimumRest.kt`, `CatalogEditorComponents.kt`, `GoogleDriveBackupHelper.kt`, `DatabaseRestore.kt`, `ConsecutiveShiftAndPermissionTest.kt`):**
  - Aggiunti a `WorkProfile` i campi retrocompatibili `consecutiveResetOnEmptyDay = true`, `consecutiveUseCustomResetShifts = false` e `consecutiveResetShiftIds = emptySet()`.
  - Aggiornato `consecutiveShiftWarnings` per azzerare o mantenere la serie sui giorni vuoti in base al flag e supportare sia la modalità *Automatico* (tutti i turni non lavorativi azzerano) sia *Turni scelti* (multi-selezione dei turni del lavoro nella sezione *"Orario e controlli"* dell'editor profilo), con persistenza JSON su Drive e backup locali.

## Verifiche eseguite e limiti

- `scripts/check-android.ps1 -JavaHome "C:\Users\marco\.jdks\liberica-17.0.2"` (`assembleBeta` con R8 + `lintVitalBeta` + `testDebugUnitTest`): **64 suite, 549 test unitari**, 0 fallimenti, 0 errori, 0 saltati (inclusa la nuova suite `ReportExpressiveShapesTest` e i nuovi test in `ConsecutiveShiftAndPermissionTest`).
- Verificato `android-app/app/build/outputs/apk/beta/app-beta.apk` tramite `aapt2 dump badging` e `apksigner verify --print-certs`: package `com.turni.calendario`, `versionCode='84'`, `versionName='1.8.0-beta.39'`, certificato `cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`.
- **Dispositivo fisico Realme 8 Pro (`cb08bc57`):** rilevato connesso via `adb devices -l`, ma le verifiche visive dal vivo su UI/animazioni sul telefono personale non sono state eseguite in questa sessione nel rispetto dell'isolamento dell'installazione personale.
- La distribuzione `beta.39` conserva la firma personale originale (`cf099674...`), quindi aggiorna direttamente `com.turni.calendario` esistente senza perdere dati locali.
