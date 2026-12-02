# TurniSync 1.8.0-beta.43

Versione Android 88, package personale `com.turni.calendario` con firma originale (`cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`, SHA-256 APK `760B9B4152AE9AFFF155D0F5DE5AB5FC240F42D60ABC7DFA64B8AD443B3F3673`, dimensione `3714349` byte).

## Inversione Lavoro / Stile, nuovo carosello turni e ritmo più ampio

- **Nuovo ordine dei capitoli dell'onboarding dinamico (`DynamicFirstRunScreen.kt`, `DynamicOnboardingMotion.kt`, `DynamicOnboardingHero.kt`):**
  - Aggiornata la sequenza a **Inizio → Lavoro → Stile → Prova → Pronto** in `ScrollyProgressHeader` e nei relativi anchor/handler (`scrollToChapter`, `LaunchedEffect(imeVisible)`, `ScrollyStepSyncAndBackHandler`, `GesturePracticeHost.nearCh3` alzato a `2.45f`).
  - L'ingresso dei 14 riquadri turno avviene tra `Inizio (0)` e `Lavoro (1)` su una finestra più estesa (`p: 0.03f..0.86f`).
  - Il volo multi-direzionale di tutti gli 8 dettagli del calendario (`+1h | TR`, nota, `+1h`, etichetta, `TR`, festività, campanella reperibilità e pallini `• •`) con saldatura dinamica degli angoli e auto-spotlight su `Festa` si svolge ora tra `Lavoro (1.0)` e `Stile (2.0)` (`p: 1.12f..1.92f`), con `clipOverlayElements` aggiornato a `progress >= 1.96f`.
- **Carosello turni di `Lavoro` ridisegnato e stretto (`DynamicOnboardingHero.kt`):**
  - Sostituite le tessere allungate orizzontalmente con i reali riquadri compatti dell'app (`43dp × 30dp`, raggio `5dp`, colore pieno autentico `tone.codeFill` senza doppio alpha, sigla e orario centrati) raccolti in un carosello stretto centrato (`wrapContentWidth`, bordo sottile `0.85dp`, `horizontalScroll` se oltre 5 turni, entrata sfalsata).
- **Gap di scroll ampliati e animazioni più distese (`DynamicFirstRunScreen.kt`, `DynamicOnboardingHero.kt`, `CalendarPractice.kt`):**
  - Inseriti spaziatori di respiro proporzionali al viewport tra `Inizio → Lavoro` (`190..280dp`), `Lavoro → Stile` (`200..290dp`), `Stile → Prova` (`96..148dp`) e `Prova → Pronto`.
  - Rallentati in modo coerente lo scorrimento programmatico `scrollToChapter` (`880..1550ms`), `weekReorderAnim` (`820ms`), `timeRippleAnim`, `themeBreathAnim`, i fade tema (`320ms`), `ScrollySegmentSwitch` e l'ingresso/chiusura della barra di modifica in `CalendarPractice.kt` (`980ms` / `520ms`).

## Verifiche eseguite e limiti

- `scripts/check-android.ps1 -JavaHome "C:\Users\marco\.jdks\liberica-17.0.2"` (`assembleBeta` con R8 + `lintVitalBeta` + `testDebugUnitTest`): **65 suite, 575 test unitari, 0 fallimenti, 0 errori, 0 saltati** (`DynamicOnboardingMotionTest` aggiornato al nuovo ordine e alle nuove finestre temporali).
- Verificato `android-app/app/build/outputs/apk/beta/app-beta.apk` tramite `aapt2 dump badging` e `apksigner verify --print-certs`: package `com.turni.calendario`, `versionCode='88'`, `versionName='1.8.0-beta.43'`, certificato `cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`.
- Verifica visiva su dispositivo USB Realme 8 Pro (`cb08bc57`, Android 13, sbloccato) con package QA separato `-PsetupProbe` (`com.turni.calendario.setupqa`, senza toccare `com.turni.calendario`): acquisite e ispezionate le schermate dei capitoli `Inizio`, `Lavoro` (carosello stretto e colori fedeli), transizione intermedia `Lavoro → Stile`, `Stile` (dettagli completi e auto-spotlight `Festa`) e `Pronto` (`TurniDock` centrato).
