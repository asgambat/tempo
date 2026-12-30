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
| 009 | Ottimizzazione Android Auto (proiezione dal telefono): verifica DHU, metadati, invalidazione albero, errori, ricerca vocale, pulizia dichiarazione AAOS | 008 (stesso dominio, ne chiude i residui) | IN CORSO (2026-12-30) — fatti: fix ramo Cartelle (allineato al telefono), invalidazione albero al cambio server/logout (A2/D4), durata metadati (A3/D3), pulizia AAOS dai manifest e documentazione (D1), nota Cast+auto (D5). Restano: tetto 100→50 (D6), errori distinti (D7), verifica in auto/DHU (A1/F4/F6) |
| 010 | Modulo `:wear` (Wear OS, Compose): app standalone, libreria Subsonic (+ cartelle) e file locali, download, playback watch/BT, sideload | — (nuovi moduli; tocca il build root per il bump Kotlin) | IN CORSO (2026-12-30) — **Fasi 0–5 implementate**: `:core` estratto, Kotlin 2.2.0, setup/login, libreria, ricerca, impostazioni, sessione media con notifica, seek ±10 s, coda in Room e ripresa, download offline con tetto e LRU, import file locali (`adb`/SAF, Room v2, `file://`), companion (014), gestione download telefono (015), controlli rete/batteria, Solo Wi-Fi, accessibilità e sideload documentato (`:wear:assembleDebug` verde); restano misura batteria e prova su dispositivi reali |
| 011 | Bump Kotlin 1.8 → 2.2.x (prerequisito Compose): unica finestra compatibile con AGP 8.8/Gradle 8.10.2, rischi per i 3 flavor, rollback | `build.gradle`, `app/build.gradle` | ESEGUITO (2026-11-30) — Kotlin 2.2.0; debug `tempo` e `:core` verdi, release R8 da verificare |
| 012 | Import file locali su `:wear` (adb/SAF): pipeline, tag, `localId`/deduplica, rimozione, sweep | `:wear` (Fase 3b), `docs/WEAR-SCREENS.md` | IMPLEMENTATO (2026-12-01) — SAF multi-file invece di albero, import dalla schermata Download, Room v2 con migrazione manuale (`:wear:compileDebugKotlin` verde) |
| 013 | Servizio di riproduzione `:wear`: `MediaSessionService`, notifica, ongoing activity, tasti cuffie, ripresa | `:wear` (Fase 2), `docs/WEAR-SCREENS.md` §8 | IMPLEMENTATO (2026-11-30) — servizio, notifica con artwork, `onPlaybackResumption`, coda e stato in Room, scrobble |
| 014 | Companion telefono ⇄ watch (Data Layer): credenziali, impostazioni, richieste di download | `:core` (bridge), `:companion` (solo `tempo`/`play`), `:app` (UI), `:wear` (listener) | IMPLEMENTATO (2026-12-01) — compila su `:wear` e sui 3 flavor, non provato su dispositivi; scostamenti in §16 |
| 015 | Fase 6 — gestione download sul telefono: sezione **In corso**, riprova/rimuovi, feedback al tap | `:app` (modello, repository, adapter, fragment, layout, stringhe) | IMPLEMENTATO (2026-12-01) — `:app:compileTempoDebugJavaWithJavac` verde, non provato su dispositivo |
| 016 | Tile Wear OS per `:wear`: now playing + controlli, copertina inline con cache, scorciatoie, stati setup/offline | `:wear` (tiles 1.6.2, playback service, MainActivity) | COMPLETATO (F0–F5 implementate e compilate); resta la verifica funzionale sul watch |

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
