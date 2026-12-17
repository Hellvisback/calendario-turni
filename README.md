# TurniSync

**Applicazione Android nativa per pianificare turni di lavoro, rotazioni, straordinari, reperibilità e statistiche — sviluppata in Kotlin e Jetpack Compose con estetica Material 3 Expressive.**

[![Release v1.8.0-beta.45](https://img.shields.io/badge/release-v1.8.0--beta.45-1F5EFF?style=flat-square)](https://github.com/Hellvisback/calendario-turni/releases/latest)
[![Android CI](https://github.com/Hellvisback/calendario-turni/actions/workflows/android.yml/badge.svg)](https://github.com/Hellvisback/calendario-turni/actions/workflows/android.yml)
[![Kotlin & Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square)](android-app/)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?style=flat-square)](android-app/app/build.gradle.kts)
[![Unit Tests](https://img.shields.io/badge/test-575%20superati%20(65%20suite)-2EA043?style=flat-square)](docs/VERIFICA_v1.8.0-beta.45.md)

---

## Scarica e prova subito l'APK (`v1.8.0-beta.45`)

> **Download diretto:** [**TurniSync v1.8.0-beta.45 (APK firmato, ~3,7 MB)**](https://github.com/Hellvisback/calendario-turni/releases/latest)
>
> - **100% offline-first:** nessun account obbligatorio, zero abbonamenti server, zero pubblicità, nessuna API key richiesta.
> - **Onboarding dinamico interattivo:** al primo avvio ti guida passo-passo tra stile, creazione turni e prova diretta sulla griglia reale.
> - **Nota su Google Drive / Calendar:** l'accesso OAuth per la sincronizzazione Google è ancora in test chiuso privato; tutte le funzioni dell'app, l'esportazione PDF, l'importazione assistita AI e i backup JSON locali funzionano immediatamente senza login.
> - **Nota su nome e logo:** sia il nome provvisorio *TurniSync* sia l'icona attuale sono gli elementi meno definiti del progetto, lasciati per ultimi prima dell'eventuale lancio sullo store.

---

## Anteprima dell'interfaccia

| Calendario e Resoconto — Tema Scuro vs Tema Chiaro |
| :---: |
| ![Calendario e Resoconto TurniSync in tema scuro e chiaro](design/qa-beta23/calendario-e-statistiche.png) |

| Statistiche Material 3 Expressive | Reperibilità e Festività |
| :---: | :---: |
| ![Schermata Statistiche in tema scuro](design/qa-beta20/statistics-dark.png) | ![Schermata Reperibilità e Festività](design/qa-beta25/reperibilita-festivita.png) |

*Nota: gli screenshot sopra provengono dalle sessioni QA precedenti; l'ultima release [`v1.8.0-beta.45`](https://github.com/Hellvisback/calendario-turni/releases/latest) aggiunge l'onboarding dinamico a scorrimento continuo, le 12 forme organiche delle statistiche, il calendario a parità visiva 1:1 e numerose rifiniture grafiche e prestazionali.*

---

## Perché TurniSync

TurniSync è nata per un'esigenza personale reale: avere un calendario turni veloce, leggibile e curato nei dettagli senza dipendere da una professione specifica né da servizi cloud a pagamento. È sviluppata nativamente su Android con il supporto dell'IA e centinaia di iterazioni manuali su micro-interazioni, contrasto e fluidità della griglia.

- **Agnostica rispetto al lavoro:** ogni utente definisce i propri lavori, sigle, orari e colori pastello.
- **Zero costi di backend, zero ads:** tutti i dati restano sul dispositivo con export/import JSON portabile.

---

## Funzionalità principali

- **Calendario multi-turno & Modifica rapida**
  - Più turni nello stesso giorno con riquadri ad altezza fissa e pallini colorati per eventuali eccedenze.
  - Modifica singola, aggiunta multipla, selezione **intervalli con pressione prolungata** (*Cambia*, *Più turni*, *Gomma*, *Reperibilità*), annullamento (`Undo`) e rotazioni cicliche con anteprima e conservazione dell'*"ex turno"*.
  - Note e etichette personalizzate per giorno, distinzione weekend fino alle intestazioni e festività configurabili (Nazionali, Patroni, CCNL).
- **Straordinari, Permessi, Trasferte, Riposo & Reperibilità**
  - Calcolo automatico dello stacco effettivo e delle ore extra/permesso direttamente nella scheda orario e nelle bande saldate sotto la cella turno.
  - Avvisi configurabili per **riposo minimo** tra turni e limite massimo di **turni consecutivi**.
  - Reperibilità *Per turno*, *Manuale* o *Stagionale / a cicli* con evidenziazione dedicata.
- **Statistiche Material 3 Expressive & Export PDF**
  - Quadrante di distribuzione a capsule, 12 sagome organiche e filtri per *Mese*, *Anno*, *Periodo personalizzato* e *Lavoro*, con regole statistiche configurabili dall'utente.
  - Esportazione PDF in stile editoriale (*Elenco*, *Mese*, *Anno*, *Periodo*).
- **Sveglie, Widget Home & Importazione AI a 0 costi**
  - Sveglie dinamiche legate ai turni e alle regole configurate.
  - Widget Home giornaliero, settimanale, due settimane e mensile associabili a un singolo profilo lavoro.
  - Wizard **Importa con AI** senza alcuna API key integrata: genera il prompt, usa l'assistente AI che preferisci sul tuo PDF/tabella e incolla il risultato per la revisione prima del salvataggio.
- **Onboarding dinamico & Temi**
  - Percorso interattivo a scorrimento continuo (*Inizio → Lavoro → Stile → Prova → Pronto*) reversibile verso la guida classica.
  - Temi **Chiaro**, **Scuro** e **Automatico** basati sulla palette condivisa **Grafite + Cobalto** (`TurniPalette.kt`).

---

## Design System & Architettura

- **Linguaggio & UI:** Kotlin + Jetpack Compose (`compileSdk 36`, `targetSdk 36`, `minSdk 26`, Material 3 `1.3.2`).
- **Rendering ad alte prestazioni:** griglia calendario disegnata su `Canvas` nativo (`NativeMonthCanvas.kt`) ottimizzato per GPU senza ricreazioni al cambio strumento.
- **Base di codice:** `91` file Kotlin sorgenti in `android-app/app/src/main/java` e `66` file di test in `android-app/app/src/test/java`.
- **Qualità & Build:** ottimizzazione **R8** + resource shrinking (`assembleBeta`), `lintVitalBeta` e **575 test unitari in 65 suite** (`testDebugUnitTest`).

---

## Compilazione e test in locale

Per l'ambiente completo e l'elenco delle verifiche aggiornate vedi [docs/CLOUD_HANDOFF.md](docs/CLOUD_HANDOFF.md) e [docs/VERIFICA_v1.8.0-beta.45.md](docs/VERIFICA_v1.8.0-beta.45.md).

**Linux (con JDK 17):**
```bash
git clone https://github.com/Hellvisback/calendario-turni.git
cd calendario-turni
bash scripts/cloud-setup.sh --accept-licenses
bash scripts/check-android.sh
```

**Windows (PowerShell, con JDK 17 e Android SDK configurato):**
```powershell
.\scripts\check-android.ps1 -JavaHome "C:\percorso\del\jdk-17"
```

---

## Struttura del repository

| Percorso | Contenuto |
| --- | --- |
| [`android-app/`](android-app/) | Codice sorgente Android Kotlin/Compose, risorse, test unitari e strumentazione |
| [`scripts/`](scripts/) | Setup cloud, script di verifica (`check-android.sh` / `.ps1`), release e helper Windows in `scripts/windows/` |
| [`docs/`](docs/) | Stato aggiornato ([`CLOUD_HANDOFF.md`](docs/CLOUD_HANDOFF.md)), verbali di verifica per release e archivio storico (`docs/archive/`) |
| [`design/`](design/) | Screenshot QA delle versioni, studi di contrasto, esportazioni SVG e prototipi HTML archiviati |
| `esApp/`, `stitch_assets/` | Riferimenti storici delle prime esplorazioni grafiche (non usati a runtime) |

---

## Firma, account e privacy

Chiavi di firma, keystore, token, configurazioni locali (`local.properties`, `.env`), database personali e backup dell'autore restano rigorosamente esclusi dal repository. Le build compilate su macchine terze utilizzano la firma debug locale a meno che non vengano fornite privatamente le variabili `TURNISYNC_KEYSTORE_*`.
