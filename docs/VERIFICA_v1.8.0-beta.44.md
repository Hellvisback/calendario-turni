# TurniSync 1.8.0-beta.44

Versione Android 89, package personale `com.turni.calendario` con firma originale (`cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`, SHA-256 APK `87178C412D52EFDC5A32EED33D6ED9978231C9FC067887578F4EDFE096F2C395`, dimensione `3730733` byte).

## Ripristino backup, gap tra animazioni e ottimizzazione fluidità

- **Dialogo di ripristino backup simmetrico su singola riga (`CloudBackupScreen.kt`, `CloudFeatureComponents.kt`):**
  - Introdotto `singleLine: Boolean = false` in `CloudButton` e impostati i due bottoni della conferma ripristino dentro `Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min))` con `weight(1f).fillMaxHeight()`, testo su una riga e etichetta accorciata da `"Conferma ripristino"` ad `"Annulla"` / `"Conferma"`.
- **Animazione finale attiva anche accedendo dal backup iniziale (`DynamicFirstRunScreen.kt`):**
  - La rotta `"restore"` in pagina iniziale ora chiude l'overlay backup, riallinea `name` al profilo appena ripristinato ed esegue `finishWithCelebration(persistLocalWorkName = false)` (`SetupCompletionLaunchOverlay`), così la composizione finale del calendario parte con lavoro, modelli, rotazioni e preferenze reali del backup senza sovrascrivere il nome del lavoro.
- **Spazi di scorrimento ampliati e finestre animate con pause nette (`DynamicFirstRunScreen.kt`, `DynamicOnboardingMotion.kt`):**
  - Spaziatori inter-capitolo ampliati su tutta la sequenza: `gap01` (`300..420dp`), `gap12` (`320..440dp`), `gap23` (`220..320dp`) e `gap34` (`340..480dp`), con `scrollToChapter` calibrato su `950..1750ms`.
  - Finestre di animazione accorciate e separate da pause pulite prima e dopo ogni fase: tessere iniziali in `0.06..0.66`, carosello *Lavoro* in `0.74..1.24`, ingresso multi-direzionale degli 8 dettagli in `1.32..1.74`, micro-badge *Stile* in `1.80..2.26`, discesa in *Prova* in `2.38..2.94`, rientro e *TurniDock* in `3.62..3.92`.
- **Ottimizzazione UI thread sullo stage scrolly (`DynamicFirstRunScreen.kt`, `DynamicOnboardingHero.kt`):**
  - Aggiunta guardia `abs(chapterTops[0] - y) > 0.5f` su `Spacer` iniziale (evita `recomputeAnchors()` a ogni frame di scroll).
  - Isolati i boundary `derivedStateOf` in leaf composable dedicati (`StageHolidayAutoSpotlightEffect`, `StageCalendarHeader`, `StageMicroDetailLegend`, `StageWorkModelsCarousel`, `StageDockHost`), rimossi i `graphicsLayer` individuali dalle tessere del carosello *Lavoro* e applicato `horizontalScroll` solo se i modelli superano 5 elementi.
  - Messaggi scrim (`Brush.verticalGradient`) memorizzati in cache per colore/geometria, pre-calcolati in `remember` gli offset ottici di numeri giorno e lettere settimana, eliminato lo stencil `clipPath` fuori dalla finestra di riordino `Lun ↔ Dom` tramite `weekendPath`, ed introdotti short-circuit per `progress >= 0.68f` (tile) e `progress <= 1.30f` (dettagli).

## Verifiche eseguite e limiti

- `scripts/check-android.ps1 -JavaHome "C:\Users\marco\.jdks\liberica-17.0.2"` (`assembleBeta` con R8 + `lintVitalBeta` + `testDebugUnitTest`): **65 suite, 575 test unitari, 0 fallimenti, 0 errori, 0 saltati** (inclusi i test su tutte le pause tra capitoli in `DynamicOnboardingMotionTest`).
- Verificato l'APK personale `com.turni.calendario` (`versionCode='89'`, `versionName='1.8.0-beta.44'`) tramite `aapt2 dump badging` e `apksigner verify --print-certs` con certificato `cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`.
- Verifica su dispositivo USB Realme 8 Pro (`cb08bc57`, sbloccato) con variante R8 QA separata `-PsetupProbe` (`com.turni.calendario.setupqa`, senza toccare `com.turni.calendario`):
  - `dumpsys gfxinfo` durante tour completo di scroll (`545` frame): **p50 = 20ms, p90 = 34ms, p95 = 36ms, p99 = 42ms** (`0` frame oltre `48ms`, `0` slow bitmap uploads, p90 GPU `14ms`).
  - Verifica visiva tramite screenshot reali di `Inizio`, `Lavoro`, `Stile`, `Prova`, `Pronto` e della schermata di accesso/ripristino backup. (La schermata specifica del popup `Annulla`/`Conferma` non è stata aperta sul dispositivo perché la build QA non aveva un backup locale/Drive associato).
