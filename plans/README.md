# plans/ — Indice piani di miglioramento

Audit del **2026-10-15** (base commit `50365b8c`), sessione di sola analisi.
Stato del repository al momento dell'audit: esiste già un diff di lavoro **non committato** (campagna anti-NPE su repository/adapter + refactor `SongListPageViewModel`). Ogni piano contiene lo snapshot del codice rilevante e resta valido anche dopo il commit di quel diff, tranne dove indicato.

## Ordine di esecuzione consigliato

| Piano | Titolo | Dipendenze | Stato |
|---|---|---|---|
| 001 | Guardie su `QueueRepository` (crash NPE + IOOBE) | — | DONE (2026-10-15, verificato con `compileTempoDebugJavaWithJavac`) |
| 002 | Robustezza playback/UI (leak `MediaBrowser`, mutazioni lista, `subList` asincrone, sort NPE residui) | — (dopo 001 consigliato, tocca lo stesso dominio) | DONE (2026-10-15, 3 flavor compilati, v. diario nel plan) |
| 003 | `savePlayQueue` con posizione reale | — | DONE (2026-10-25: già implementato nel codice, `PlayerBottomSheetViewModel.savePlayQueue(long)`; compilazione da confermare in CI) |
| 004 | Connectivity: `NetworkCallback` al posto del broadcast morto | — | DONE (2026-10-15, `compileTempoDebugJavaWithJavac` exit 0; receiver cancellato) |
| 005 | Logging senza credenziali (OkHttp level condizionato al debug) | — | DONE (2026-10-15, `compileTempoDebugJavaWithJavac` exit 0) |
| 006 | Observer accumulation + retry-on-failure | NON prima di 003 (①toccano lo stesso flusso bottom-sheet) | DONE (2026-10-25: 6a `observeOnce`, retry lista e sweep `Log.e` sugli `onFailure` dei repository; compilazione `tempo` OK; `notquitemy`/`play` non verificate — build interrotte su richiesta per instabilità dell'host) |
| 007 | "Riproduci con le sottocartelle" nella schermata cartella | — | DONE (2026-10-25, `compileTempoDebugJavaWithJavac` exit 0; `notquitemy`/`play` non verificate) |
| 008 | Supporto Android Auto (+ dichiarazione AAOS): browsing, metadati, flavor, presentazione | 002 (stesso dominio playback) | DONE (2026-11-09) — F0.1–F0.9 + Fasi 1-6, 3 flavor compilati; verifica in auto (DHU/emulatore AAOS) ancora da fare. Decisioni chiuse: Auto+AAOS, 3 flavor condivisi, Home/Library/Downloads, ripresa+offline, cover senza token, AAOS solo su `tempo`/`notquitemy` |
| 009 | Ottimizzazione Android Auto (proiezione dal telefono): verifica DHU, metadati, invalidazione albero, errori, ricerca vocale, pulizia dichiarazione AAOS | 008 (stesso dominio, ne chiude i residui) | PROPOSTO (2026-11-09) — sostituisce il piano AAOS-only ritirato; decisioni chiuse (via AAOS, durata, invalidazione albero, tetto 50, messaggi d'errore, Cast documentato), verifica in auto differita (niente DHU) |
| 010 | Modulo `:wear` (Wear OS, Compose): app standalone, libreria Subsonic (+ cartelle) e file locali, download, playback watch/BT, sideload | — (nuovi moduli; tocca il build root per il bump Kotlin) | PROPOSTO (2026-11-30) — decisioni Q1–Q9 prese (`plans/010-wear-os-module.md` §5.0), design schermate in `docs/WEAR-SCREENS.md`, nessun file di codice toccato |
| 011 | Bump Kotlin 1.8 → 2.2.x (prerequisito Compose): unica finestra compatibile con AGP 8.8/Gradle 8.10.2, rischi per i 3 flavor, rollback | `build.gradle`, `app/build.gradle` | PROPOSTO (2026-11-30) — analisi statica, nessuna build eseguita |
| 012 | Import file locali su `:wear` (adb/SAF): pipeline, tag, `localId`/deduplica, rimozione, sweep | `:wear` (Fase 3b), `docs/WEAR-SCREENS.md` | PROPOSTO (2026-11-30) — nessun codice scritto |
| 013 | Servizio di riproduzione `:wear`: `MediaSessionService`, notifica, ongoing activity, tasti cuffie, ripresa | `:wear` (Fase 2), `docs/WEAR-SCREENS.md` §8 | PROPOSTO (2026-11-30) — nessun codice scritto |
| 014 | Companion telefono ⇄ watch (Data Layer): credenziali, impostazioni, richieste di download | `:app` (solo `tempo`/`play`), nuovo `:companion`, `:wear` | PROPOSTO (2026-11-30) — companion opzionale, app standalone senza GMS (§1) |

## Regole trasversali per ogni executor

- **Verifica minima obbligatoria** (repo senza test): `./gradlew :app:compileTempoDebugJavaWithJavac`.
- Se il piano tocca `service/` o `util/Flavors.java` → compilare **tutti e tre** i flavor: `./gradlew :app:compileTempoDebugJavaWithJavac :app:compileNotquitemyDebugJavaWithJavac :app:compilePlayDebugJavaWithJavac`.
- Ambiente a risorse limitate (Raspberry Pi 4): **non** lanciare `assemble*` o `build` completi, solo i task `compile*` sopra.
- Lingua: modifiche a file esistenti → mantenere il linguaggio del file (Java dove è Java, Kotlin dove è Kotlin). Fonte: `AGENTS.md` §5.1.
- Nessuna nuova dipendenza. Nessuna modifica a `versionCode`, `applicationId`, manifest (salvo indicazioni del piano).
- Commit: un tema per piano, subject inglese con prefisso usato nel repo (`fix:` / `feat:`).

## Considerati e scartati (non ripescare)

- `getActiveNetworkInfo()` deprecata in `MainActivity.checkConnectionType()` — funziona ancora, fix non necessario adesso.
- Race benigna in `App.getSubsonicClientInstance()` (init statica non sincronizzata) — impatto pratico nullo.
- `MusicUtil.limitPlayableMedia()` che restituisce la `subList` raw — l'unico caller (`SongHorizontalAdapter`) la copia già; coperto dal piano 002 solo come protezione difensiva.
