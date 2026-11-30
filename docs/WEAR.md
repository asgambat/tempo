# Wear OS — modulo `:wear` (pianificato)

> **Stato: PROPOSTO, non implementato.** Questo documento descrive l'architettura **prevista** del
> modulo `:wear`; il modulo non esiste ancora nel repository. Il piano esecutivo, le opzioni e le
> decisioni prese (Q1–Q9, 2026-11-30) sono in [`plans/010-wear-os-module.md`](../plans/010-wear-os-module.md)
> §5.0. Finché la Fase 0 non è chiusa, le regole di [`AGENTS.MD`](../AGENTS.MD) valgono per `:app`.

## 1. Obiettivo

Un'app **separata** per Wear OS che usa lo stesso server Subsonic/OpenSubsonic del telefono: naviga
la libreria (anche per cartelle), riproduce in streaming, scarica sul watch, importa file audio
copiati via `adb`/MTP e riproduce offline, con l'audio dallo speaker del watch o da cuffie Bluetooth.
Requisito di partenza: **sideload** su watch recenti (Pixel Watch 3/4/5 e simili), non distribuzione;
un companion opzionale è previsto come Fase 5, quindi il watch deve restare autosufficiente.

Non è un port del client telefono: la UI View-based (30 fragment, 97 layout) non è trasferibile su
un quadrante da 1.4". È un secondo client con UI Compose, che condivide con `:app` solo il layer
Subsonic.

## 2. Stack e vincoli del modulo

| Aspetto | Scelta prevista | Note |
|---|---|---|
| Linguaggio/UI | Kotlin + **Compose Material3 per Wear** (`androidx.wear.compose`) | Compose è ammesso **solo** qui, non in `:app` |
| Kotlin | 2.x + plugin `org.jetbrains.kotlin.plugin.compose` | Richiede un bump **condiviso** nel build root (commit `gradle:`): il plugin Kotlin è unico nel classpath |
| `minSdk` / `targetSdk` / `compileSdk` | 34 / 35 / 35 | Wear OS 5+; nessun supporto Wear OS 2/3 |
| ABI | solo `arm64-v8a` | Watch recenti sono arm64-only; niente 32-bit |
| `jvmTarget` | 11 | `:app` resta a 8: sono moduli distinti |
| `applicationId` | `com.cappielloantonio.tempo.wear` | Indipendente da `:app`; nessun flavor |
| GMS | nessuna per l'app standalone; `play-services-wearable` solo per il companion (Fase 5) | Il companion è opzionale e si disattiva senza GMS: l'app resta completa (piano 014 §1) |
| Playback | Media3 `ExoPlayer` + `MediaSessionService` | Come `MediaService` del telefono |
| Download | Media3 `DownloadManager`/`DownloadService` | **File originali** (nessuna transcodifica), tetto 8 GB configurabile e LRU: il telefono non ha tetto |
| File locali | Import da `adb`/MTP o da cartella scelta (SAF) | Metadati dai tag; `LocalFileEntity` in Room, stesso player dei download |
| Persistenza | Room (download, coda, account, file locali) + KSP | Eccezione alla regola "niente KSP" di `AGENTS.MD` §9, limitata a `:wear` |
| Threading | coroutine/`StateFlow` nel modulo | Il divieto di `:app` non si estende a `:wear` |

Versioni esatte di Compose/Kotlin/Media3 da fissare in Fase 0 con la matrice di compatibilità: non
sono congelate qui di proposito.

## 3. Struttura prevista

```
:wear
├── MainActivity.kt            Compose, unica activity
├── ui/                        schermate + tema Material3 Wear (Home, Library, Search,
│                              Downloads, Player, Settings)
├── viewmodel/                 AndroidViewModel + StateFlow
├── data/                      repository Subsonic (callback Retrofit → StateFlow),
│                              repository download, sessione/credenziali
├── local/                     import file audio (adb/SAF) + scansione tag
├── playback/                  WearMediaService (MediaSessionService), OngoingActivity, coda
└── db/                        Room: DownloadEntity, QueueEntity, AccountEntity, LocalFileEntity
```

Schermate Fase 1: **Home** (continua, recenti, casuale), **Library** (artisti → album → brani,
playlist in sola lettura, preferiti, **cartelle**), **Search** (testo + voce), **Downloads**,
**Impostazioni di import**, **Player**, **Settings/Login**. Fuori: podcast, radio, generi, editing
playlist, Cast. Layout, misure per schermo tondo, stati e schizzi Compose delle schermate principali
(più ricerca, playlist, Locale, login e impostazioni) sono in [`WEAR-SCREENS.md`](WEAR-SCREENS.md).

## 4. Dati e autenticazione

- Client Subsonic condiviso con il telefono tramite un modulo `:core` (estrazione di
  `app/src/main/java/com/cappielloantonio/tempo/subsonic/`, package invariati) — **decisione presa**,
  in Fase 0; `:app` passa a `implementation project(':core')`.
- Autenticazione: `SubsonicPreferences` (token MD5 + salt, con fallback `enc:hex` per server
  `low_security`, riusando `passwordHexEncoding` del telefono). Le credenziali restano in
  `SharedPreferences` locali e in `AccountEntity`, come sul telefono; `allowBackup=false`.
- Inserimento sul watch: **wizard di 4 passi, un campo per schermata** (URL → utente → password →
  verifica), perché la tastiera Wear occupa tutto lo schermo. L'account si salva solo dopo un
  `ping` riuscito; URL normalizzato (`/rest` rimosso, `https://` di default, warning esplicito per
  HTTP). Dettagli, errori e schermate in [`WEAR-SCREENS.md`](WEAR-SCREENS.md) §12.
- **Nessun ping bloccante all'avvio**: con credenziali presenti l'app apre la Home e, senza rete,
  resta in modalità *Solo download* con chip "Offline". Il server spento non impedisce di
  riprodurre i brani scaricati. Retry con backoff solo su riconnessione, mai in loop.
- Un solo indirizzo per account nella v1 (niente doppio locale/remoto con cooldown): il watch è
  spesso fuori casa e la complicazione non paga.
- Errori distinti e azionabili: *server non configurato*, *server irraggiungibile*, *offline*, *401*,
  *certificato non valido* — mai un caricamento infinito (lezione del piano 008).
- Nessuna sincronizzazione con il telefono in Fase 1: DB e download del watch sono indipendenti. Il
  companion (Wearable Data Layer) è Fase 5 e non deve diventare un prerequisito per configurare il
  watch né per qualsiasi altra funzione.

## 5. Riproduzione

- `WearMediaService : MediaSessionService` con `ExoPlayer`: `AudioAttributes.DEFAULT` + audio focus,
  `setHandleAudioBecomingNoisy(true)`, `setWakeMode(C.WAKE_MODE_NETWORK)`.
- **Uscita audio**: nessun codice di routing. Lo speaker del watch è il default; con cuffie
  Bluetooth connesse il sistema instrada su A2DP e i tasti multimediali arrivano alla
  `MediaSession`. La disconnessione BT mette in pausa (`becoming noisy`).
- **Ongoing activity**: per le app media Wear la crea il sistema dalla notifica media; serve una
  `sessionActivity` valida e l'artwork via `content://`. Fallback esplicito con
  `androidx.wear:wear-ongoing` in [`../plans/013-wear-playback-service.md`](../plans/013-wear-playback-service.md) §8.
- **Ripresa** dopo processo morto o riavvio: `MediaButtonReceiver` +
  `onPlaybackResumption` legge coda e posizione da Room; in pausa all'apertura, in play solo su
  richiesta esplicita (tasto cuffie).
- UI: `MediaController` connesso in `onStart` e rilasciato in `onStop` (stesso ciclo del telefono).
- Streaming: **file originali**, nessuna transcodifica lato server (decisione Q7), cache streaming su
  disco (256 MB). Niente prefetch di artwork (batteria); copertine a 200–300 px.
- Offline: `CacheDataSource` in lettura sopra la cache download, `file://` per i file importati;
  nessuna richiesta di rete quando il server non risponde, con fallback alla sola libreria locale.
- **Coda**: una sola, massimo 100 brani (taglio dal brano toccato), shuffle/repeat delegati a
  Media3, persistita in Room e **ripristinata in pausa** (mai autoplay all'avvio). Comportamento
  completo in [`WEAR-SCREENS.md`](WEAR-SCREENS.md) §8.4–8.9.
- **Reti che cade a metà brano**: un retry, poi pausa con posizione conservata; `WAKE_MODE_NETWORK`
  solo per gli item remoti. `savePlayQueue` al server rimandata al companion: due client che
  scrivono la stessa play queue si sovrascriverebbero.
- **ALAC**: senza l'AAR FFmpeg non è riproducibile. Il formato va riconosciuto e segnalato nella UI
  (brano non supportato), non lasciato fallire in silenzio.

## 6. Download e spazio

- `WearDownloadService : DownloadService` (`foregroundServiceType="dataSync"`), notifica con
  avanzamento, ripresa dopo interruzione/riavvio (`RECEIVE_BOOT_COMPLETED`).
- Tetto di spazio configurabile (**default 8 GB**, decisione Q3) e sfratto LRU sui brani meno
  recenti: il telefono usa `NoOpCacheEvictor` e non ha tetto, sul watch non è sostenibile. Con gli
  originali (Q7) 8 GB si riempiono in fretta: le impostazioni mostrano spazio usato e residuo.
- Budget dichiarato: 8 GB ai download, import senza tetto ma **mai** sfrattati, cache streaming 256
  MB, artwork 100 MB, HTTP 20 MB, riserva di sistema `max(1,5 GB, 5%)`. Schermata Locale, soglie e
  sfratto LRU in [`WEAR-SCREENS.md`](WEAR-SCREENS.md) §13.
- Metadati in Room (`DownloadEntity`): stato, URI locale, artista/album/traccia per l'ordinamento.
- Rimozione singola o "svuota download" dalle impostazioni.
- **File locali** (Q6): import di una cartella scelta o di file copiati via `adb` in una directory
  dedicata; tag letti con `MediaMetadataRetriever` e indicizzati in `LocalFileEntity`. La rimozione
  cancella solo i file gestiti dall'app, mai quelli originali dell'utente.

## 7. Manifest e permessi previsti

```xml
<uses-feature android:name="android.hardware.type.watch" android:required="true" />

<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.WAKE_LOCK" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
```

`usesCleartextTraffic` + `network_security_config` sono necessari per i server HTTP self-hosted,
come in `:app`.

## 8. Sideload

Il watch non ha Play Store in fase 1: si installa l'APK debug.

```bash
# 1. watch in modalità sviluppatore + debug wireless (Impostazioni → Sistema → Informazioni)
adb pair <ip>:<porta-pairing>
adb connect <ip>:<porta-debug>

# 2. build e installazione
bash ./gradlew :wear:assembleDebug
adb install -r wear/build/outputs/apk/debug/wear-debug.apk
```

Su host aarch64 (Raspberry Pi 4) vale `docs/BUILD.md` §1.1: AAPT2 è un binario x86-64 e richiede
`QEMU_LD_PREFIX`. Le build Compose sono pesanti: meglio sulla macchina dell'utente o in CI.

## 9. Limiti dichiarati

- Integrazione col telefono **opzionale** (Fase 5, [`../plans/014-wear-companion.md`](../plans/014-wear-companion.md)):
  credenziali, un sottoinsieme di impostazioni e richieste di download via Data Layer. Usa GMS se
  presente e `play-services-wearable` in `:app` solo per `tempo`/`play`; senza GMS o senza companion
  il watch resta completo e configurabile a mano.
- Solo watch recenti: `minSdk 34`, `arm64-v8a`. Pixel Watch 1/2 e watch Wear OS 3/4 restano fuori.
- Nessuna transcodifica: lo streaming usa gli originali, quindi più dati e batteria rispetto al
  telefono (dove la transcodifica è configurabile). È reversibile: reintrodurla come preferenza non
  cambia l'architettura.
- Scrobble **solo online** nella v1: nessuna coda di eventi offline da inviare dopo (il "recenti"
  locale funziona, le statistiche del server no).
- Coda non sincronizzata col server (`savePlayQueue` fuori v1, v. §5).
- Import file locali: piano dedicato in [`../plans/012-wear-local-import.md`](../plans/012-wear-local-import.md);
  la schermata Locale unisce download e importati, con badge della sorgente.
- Nessun decoder FFmpeg in Fase 1: ALAC non è riproducibile, né offline né in streaming, senza l'AAR
  (arm64, quindi compatibile se servirà).
- Nessuna pubblicazione su Play nella v1: un'app watch su Play richiede un companion o un track
  dedicato. L'architettura (standalone + companion in Fase 5) la lascia aperta.
- Verifica: il repo non ha test; la verifica minima è la compilazione, quella funzionale è manuale
  sul dispositivo (audio, batteria, download).
