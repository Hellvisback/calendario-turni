# TurniSync 1.8.0-beta.45

Versione Android 90, package personale `com.turni.calendario` con firma originale (`cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`, SHA-256 APK `B835328D7C9A5938F8F4BEB3D225328793830029C4D9E3BB5DDFC08A5937D1B8`, dimensione `3730733` byte).

## Rifinitura Stile, permanenza micro-badge e parità pixel 1:1 Stage ↔ Prova ↔ Calendario

- **Pulsante `"Continua alla prova"` senza gap innaturale (`DynamicFirstRunScreen.kt`):**
  - Rimosso `bottomContent` dal foglio `ScrollyChapterSheet` del Capitolo 2 (*Stile*) e posizionato il pulsante `"Continua alla prova"` direttamente sotto i controlli *Settimana / Orario* con `10.dp` di respiro naturale, portando il fade di uscita a `2.52f..2.82f`.
- **Uscita ritardata dei micro-badge di `Stile` (`DynamicOnboardingMotion.kt`):**
  - Prolungata la finestra di picco di `calloutLabelsAlpha` fino a `2.28f` (`fadeOutEnd = 2.44f`) con pausa pulita pre-*Prova* fino a `2.50f` (`practiceDockProgress`), così le pillole restano visibili mentre il calendario scende sopra i controlli prima della dissolvenza completa.
- **Intestazione settimana uniforme e parità visiva 1:1 (`DynamicOnboardingHero.kt`, `CalendarPractice.kt`, `CatalogEditorComponents.kt`):**
  - Rimosso il colore blu (`BrandInk`) su `S` e `D` nell'intestazione settimana dello stage di onboarding, di *Prova* (`CalendarPractice`), dell'anteprima rotazioni e dell'animazione finale `SetupCompletionLaunchOverlay`: tutte e 7 le lettere `L M M G V S D` usano `TextSecondary` (`12.sp`, peso regolare, `Typeface.DEFAULT`) in coerenza esatta con `CalendarScreen`.
  - Allineato `bakeShiftTileBitmaps` alle dimensioni tipografiche reali di `NativeMonthCanvas` (`11f` sigla e `11f` orario 24h/12h), `chipH = 30f * fontScale.coerceAtLeast(1f)`, `chipAlphaMod = 1f`, cella `Oggi` a piena dimensione cella (`0dp` inset), rimozione della linea divisoria intermedia assente nel calendario reale, bordo `1dp` con inset `0.5dp` e split band `+1h | TR` a `8.5f`.

## Verifiche eseguite e limiti

- `scripts/check-android.ps1 -JavaHome "C:\Users\marco\.jdks\liberica-17.0.2"` (`assembleBeta` con R8 + `lintVitalBeta` + `testDebugUnitTest`): **65 suite, 575 test unitari, 0 fallimenti, 0 errori, 0 saltati** (aggiornato `DynamicOnboardingMotionTest` con asserzioni su `2.28f`, `2.36f` e pausa pre-*Prova* a `2.47f`).
- Verificato l'APK personale `com.turni.calendario` (`versionCode='90'`, `versionName='1.8.0-beta.45'`) tramite `aapt2 dump badging` e `apksigner verify --print-certs` con certificato `cf09967400ac4931dbfa169b9bc23c6a8314ef0256285c3399f4912bee735772`.
- La verifica visiva su dispositivo fisico USB (`cb08bc57`) non è stata eseguita per questa build perché il telefono risultava bloccato con schermata keyguard attiva (`isKeyguardShowing=true`).
