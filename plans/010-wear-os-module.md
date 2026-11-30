# Plan 010 — Modulo `:wear` (Wear OS, Compose)

**Base commit:** `develop` @ 2026-11-30 · **Categoria:** feature (nuovo modulo) · **Sforzo:** L (6–8 settimane part-time) · **Rischio:** medio-alto
**Stato:** PROPOSTO (2026-11-30) — nessun file di codice toccato; decisioni Q1–Q9 raccolte (§5.0)

## Risposta breve

Sì, è fattibile, ma **non è un port**: è un **secondo client** con UI propria. La parte che vale la
pena condividere è il layer Subsonic (108 file, ~2.4k righe, di cui solo 2 accoppiati ad `App`); la
UI View-based (30 fragment, 97 layout) non si trasferisce su un quadrante da 1.4" e va riscritta in
Compose Material3 per Wear.

L'impostazione scelta è **ibrida** (Q1=c): app **standalone** nella sostanza — credenziali e database
propri, nessuna dipendenza dal telefono — con un **companion opzionale** previsto in Fase 5. È anche
l'unica impostazione che soddisfa alla lettera "riprodurre senza connessione attiva al cellulare" e
lascia aperta la strada al Play Store (Q8). Il client Subsonic si estrae in un modulo `:core` (Q2=a,
package invariati): in Fase 0 cambiano `settings.gradle` e i build file, non i sorgenti di `:app`.

Costo realistico: **Fase 0 di impalcatura (2–3 giorni) + 5–7 settimane** per libreria (cartelle
comprese), player, download, import file locali e rifiniture, di cui almeno 2–3 giorni di prove sul
watch reale (qui non c'è emulatore).

## 1. Requisiti richiesti → come si soddisfano

| Requisito | Come |
|---|---|
| Modulo `:wear` separato con UI moderna Compose | Nuovo modulo Gradle `:wear`, Compose Material3 per Wear, unica activity Compose + navigation Wear |
| Installabile via sideload | APK debug `:wear:assembleDebug` + `adb install -r`; nessuna pubblicazione richiesta in fase 1 |
| Navigare la libreria Subsonic | Client Subsonic condiviso (`Browsing`, `AlbumSongList`, `Playlist`, `Searching`), schermate Artisti/Album/Playlist/Recenti/Preferiti |
| Navigare la libreria locale | Schermata Download (brani scaricati) **+ file copiati via `adb`/MTP** importati nella libreria, riproduzione senza rete |
| Riproduzione locale e remota | Media3 `ExoPlayer` con `CacheDataSource` sopra i download, `file://` per i file importati, `DefaultHttpDataSource` per lo streaming |
| Download remoto → offline | `DownloadManager`/`DownloadService` Media3 (stesso schema del telefono), **file originali senza transcodifica**, tetto 8 GB e LRU |
| Audio dal watch **o** cuffie Bluetooth | `AudioAttributes` + audio focus: il routing A2DP è di sistema. `handleAudioBecomingNoisy` per la pausa alla disconnessione |
| Solo watch recenti (Pixel Watch 3/4/5 e simili) | `minSdk 34` (Wear OS 5), `abiFilters 'arm64-v8a'`, nessun 32-bit, nessuna compatibilità Wear OS 2/3 |

## 2. Perimetro

**Dentro (Fase 1)**

- Login/configurazione server sul watch (wizard a 4 passi, tastiera Wear, verifica con `ping` prima del salvataggio) con persistenza locale — design in [`../docs/WEAR-SCREENS.md`](../docs/WEAR-SCREENS.md) §12.
- Libreria remota: Artisti → Album → brani, Album recenti/casuali, Preferiti, Playlist (sola lettura), **Cartelle** (`getIndexes`/`getMusicDirectory`), Ricerca (con voce).
- Libreria locale: download sul watch **+ import di file audio copiati via `adb`/MTP** in una cartella dedicata, riproduzione offline, coda e ripresa dell'ultimo brano.
- Download dei **file originali** (nessuna transcodifica lato server).
- Player: schermata Compose con copertina, progresso, play/pause, next/prev, seek, shuffle/repeat.
- Sessione media (`MediaSessionService`) + notifica + **ongoing activity** Wear (indicatore sul quadrante).
- Download in background con notifica e ripresa dopo interruzione.
- Sideload documentato; stringhe in `values` + `values-it`.

**Fuori (Fase 1)**

- Modifiche a `:app` (nessuna: companion, sync credenziali e invio download sono Fase 5).
- Podcast, radio, generi, condivisione, rating, playlist editing, Cast.
- Pubblicazione su Play (richiede companion + track dedicato): l'architettura la lascia aperta, la release no.
- Transcodifica lato server e tetto di bitrate: si usano gli originali (Q7).
- Ambient mode "always on" con UI dedicata (si usa il comportamento di sistema).

## 3. Architettura proposta

```
:wear (application, com.cappielloantonio.tempo.wear)
├── MainActivity (Compose) ── SwipeDismissableNavHost
│     Home · Library · Downloads · Player · Search · Settings
├── ui/            composable + tema Material3 Wear
├── viewmodel/     AndroidViewModel + StateFlow (unico posto in cui si ammettono coroutine)
├── data/          repository Subsonic (callback → StateFlow) + repository download
├── playback/      WearMediaService (MediaSessionService) + OngoingActivity + coda
├── local/         import file audio (SAF/adb) + scansione metadati → stessa coda del player
└── db/            Room + KSP (download, queue, account, file locali)

:core (library, in Fase 0)
└── subsonic/      client REST + modelli (108 file) — nessun codice UI
```

- **Threading**: `:wear` è un modulo nuovo, quindi qui Compose/`StateFlow`/coroutine sono ammessi;
  in `:app` restano vietati (AGENTS.MD §9). Il ponte tra i due mondi è il callback Retrofit: il
  repository del watch converte `enqueue(...)` in uno `StateFlow` con `MutableStateFlow.tryEmit`,
  senza cambiare i client.
- **Playback**: `WearMediaService : MediaSessionService` con `ExoPlayer` configurato come
  `MediaService` del telefono (`setAudioAttributes(AudioAttributes.DEFAULT, true)`,
  `setHandleAudioBecomingNoisy(true)`, `setWakeMode(C.WAKE_MODE_NETWORK)`), più
  `OngoingActivity` (`androidx.wear:wear-ongoing`) creato in `onCreate` della sessione.
  La UI parla con un `MediaController` connesso in `onStart` e rilasciato in `onStop`, come sul
  telefono.
- **Download**: `WearDownloadService : DownloadService` (`foregroundServiceType="dataSync"`) +
  `DownloadManager` sopra `SimpleCache` con `NoOpCacheEvictor`, ma **con tetto di spazio e LRU
  manuale** (il telefono non ha tetto: sul watch 32 GB totali non è accettabile).
- **Sorgente audio**: `CacheDataSource` (cache download in lettura) → `SimpleCache` streaming
  (256 MB) → `DefaultHttpDataSource`. Nessun prefetch dell'artwork (batteria), artwork a 200–300 px.
- **Storage**: `filesDir` (niente SD sul watch); niente `getExternalFilesDirs` multipli.

### Manifest `:wear` (minimo)

`INTERNET`, `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`,
`FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_DATA_SYNC`, `RECEIVE_BOOT_COMPLETED`;
`<uses-feature android:name="android.hardware.type.watch" android:required="true"/>`;
`usesCleartextTraffic` + `network_security_config` per server HTTP self-hosted (come `:app`).

## 4. Opzioni e trade-off

### D1 — Come arriva la libreria sul watch

| Opzione | Pro | Contro |
|---|---|---|
| **A. Standalone** (client Subsonic + DB propri) | Funziona senza telefono né GMS; sideload immediato; nessuna modifica a `:app`; nessuna dipendenza da Play Services | Credenziali da inserire sul watch; due DB da gestire; niente "download già fatti sul telefono" |
| **B. Companion via Wearable Data Layer** | Configurazione una volta sola dal telefono; si possono spingere credenziali, impostazioni e download | Richiede `play-services-wearable` **e modifiche a `:app`**; `notquitemy` è senza GMS; il trasferimento BT è lento (~100 KB/s); non soddisfa "senza cellulare" se il watch non ha rete propria |
| **C. Ibrido** (standalone + companion opzionale in Fase 2) | Tutti i vantaggi di A subito, B quando serve | Due volte il lavoro di integrazione, ma diluito |

**Scelto: C (ibrido).** Fasi 0–4 standalone, senza toccare `:app`; il companion è Fase 5, opzionale, e richiede
`play-services-wearable` in `:app` (per `notquitemy`, senza GMS, il watch resta standalone). La scelta non cambia il codice delle Fasi 1–3, ma vieta di mettere configurazione o stato *solo* nel companion. Il companion resta opzionale: nessuna funzione del watch dipende da GMS o dal telefono.

### D2 — Riuso del codice Subsonic

| Opzione | Pro | Contro |
|---|---|---|
| **A. Estrarre `:core`** con `subsonic/` (108 file, 2.430 righe) | Una sola fonte di verità; le correzioni al client valgono per telefono e watch; in `:app` **nessun import cambia** (stessi package) | Spostamento di 108 file; 2 accoppiamenti ad `App` da recidere (`RetrofitClient`: cache dir + flag debuggable; `CacheUtil`); `Child` porta annotazioni Room + Parcelize → `:core` dipende da `room-runtime` e `kotlin-parcelize` |
| **B. Copia minima dentro `:wear`** (~20 file: `Subsonic`, `SubsonicPreferences`, 5 client, ~10 modelli) | Zero rischio su `:app`, zero refactor, si parte in un giorno | Doppia manutenzione su un layer che cambia (es. nuove estensioni OpenSubsonic); copie che divergono |
| **C. Dipendere da `:app`** | — | `:app` è un'application, non una library: non è praticabile senza riconvertirlo |

**Scelto: A.** L'accoppiamento è di 2 file e i package restano identici: refactor meccanico con
guadagno strutturale. Va in Fase 0, prima di qualsiasi UI: `:app` deve continuare a compilare sui 3
flavor con `implementation project(':core')`.

### D3 — Motore di download

| Opzione | Pro | Contro |
|---|---|---|
| **A. Media3 `DownloadManager` + `DownloadService`** (come il telefono) | Ripresa/retry/notifica già risolti; stessa chiave di cache del telefono; `Download`/`DownloadDao` riusabili; path noto al progetto | File `.exo` a chunk, non ispezionabili dall'utente; `NoOpCacheEvictor` → serve un tetto scritto a mano; dipendenze `media3-exoplayer` complete |
| **B. OkHttp + file veri** (`filesDir/music/<id>.<ext>`) | File audio leggibili, spazio misurabile banalmente, poche dipendenze, eviction semplice | Ripresa/retry/notifica da scrivere; niente `CacheDataSource` (si usa `file://`); indice da mantenere a mano |
| **C. Scarica il telefono, poi push sul watch** | Riutilizza i download esistenti | Richiede companion + Data Layer/BT; lento; contraddice "senza cellulare" |

**Scelto: A**, con **tetto 8 GB** (Q3) e sfratto LRU sui brani non riprodotti di recente. Su 32 GB
totali restano ~24 GB al sistema: il tetto è configurabile e le impostazioni mostrano lo spazio
occupato, perché con gli originali (Q7) 8 GB si riempiono in fretta.

### D4 — Persistenza locale sul watch

| Opzione | Pro | Contro |
|---|---|---|
| **A. Room** (download, coda, cronologia) come `:app` | Pattern noto, query pronte (ordinamenti, ripresa coda), schema esportabile | Su Kotlin 2.x serve **KSP o kapt**: AGENTS.MD vieta KSP nel progetto → eccezione da documentare, oppure `kapt` (più lento) |
| **B. JSON/DataStore + file index** | Nessun annotation processor, build più leggera, meno classi | Ordinamenti e filtri a mano; rischio di corruzione del file; niente query |
| **C. Solo cache Media3** | Zero persistenza da progettare | Niente libreria offline navigabile, niente ripresa: non soddisfa i requisiti |

**Scelto: A** (KSP, eccezione documentata in `docs/WEAR.md`), con entità minime `DownloadEntity`,
`QueueEntity`, `AccountEntity` più `LocalFileEntity` per i file importati (Q6). Con D3 = A la coerenza
è piena: il DB è l'indice sia dei download sia degli import.

### D5 — Toolchain Compose

| Opzione | Pro | Contro |
|---|---|---|
| **A. Bump Kotlin a 2.x nel build root** (+ plugin `org.jetbrains.kotlin.plugin.compose`) | Compose Material3 per Wear attuale (linea 1.6/1.7 al 2026-11); una sola versione di Kotlin nel build; `:app` non richiede modifiche ai sorgenti | Commit `gradle:` che tocca tutti i moduli; da verificare con i 3 flavor; `jvmTarget` 1.8 di `:app` resta (in `:wear` si usa 11) |
| **B. Restare su Kotlin 1.8** e usare Wear Material pre-M3 (Compose 1.4/1.5) | Nessun bump | Niente Material3 Expressive; API vecchie; contraddice "UI moderna" |
| **C. Due versioni di Kotlin nel build** | — | Non supportato in modo affidabile: il plugin Kotlin è unico nel classpath |

**Scelto: A.** Le versioni esatte si fissano in Fase 0 leggendo la matrice di compatibilità
Compose/Kotlin e la pagina di `androidx.wear.compose` (non a memoria): il piano non le congela.
Analisi dettagliata del bump, rischi per flavor e rollback: [`011-kotlin-2-bump.md`](011-kotlin-2-bump.md).
Con AGP 8.8.0 e Gradle 8.10.2 l'unica finestra compatibile è **KGP 2.2.0–2.2.10**.

### D6 — Decoder

| Opzione | Pro | Contro |
|---|---|---|
| **A. Solo decoder di piattaforma** (MP3, AAC, FLAC, Opus, WAV) + transcodifica lato server | Nessun AAR, APK piccolo, meno batteria | ALAC non supportato (il formato per cui il telefono usa FFmpeg) |
| **B. Aggiungere l'AAR FFmpeg** (`libs/lib-decoder-ffmpeg-release.aar`, solo `arm64-v8a`) | ALAC/extra offline | Peso, JNI da verificare sul watch, AAR condiviso con `:app` (dipendenza da `implementation files(...)` nel nuovo modulo) |

**Scelto: A**, ma con gli originali (Q7): nessuna transcodifica lato server, quindi i file **ALAC**
scaricati o in streaming non sono riproducibili senza FFmpeg. Va dichiarato nella UI (formato non
supportato) e B va valutato se la libreria dell'utente contiene ALAC.

### D7 — Come si inseriscono le credenziali sul watch

| Opzione | Pro | Contro |
|---|---|---|
| **A. Tastiera Wear** (URL + utente + password → token+salt) | Sempre disponibile, nessuna dipendenza; `SubsonicPreferences` fa già token+salt | Digitare un URL lungo su 1.4" è scomodo (ma una volta sola) |
| **B. Import da `adb`** (extra/JSON in `filesDir`, build debug) | Setup in 10 secondi per il sideload | Solo per sviluppatori; non è UX utente |
| **C. Companion Data Layer** | Setup dal telefono in un tap | Richiede `:app` + GMS, v. D1-B |

**Scelto: A ora + B come scorciatoia di sviluppo**, C in Fase 5 (companion). Con Q1 = ibrido il watch
deve comunque essere configurabile da solo: il companion è una comodità, non un requisito.

## 5. Decisioni e domande

### 5.0 Decisioni raccolte (2026-11-30)

| # | Tema | Scelta | Conseguenza immediata |
|---|---|---|---|
| Q1 | Modello | **Ibrido** | Standalone in Fasi 0–4; companion in Fase 5, nessun blocco se manca |
| Q2 | Riuso client | **Estrarre `:core`** | Fase 0 sposta `subsonic/**`, package invariati |
| Q3 | Download | **Media3 `DownloadManager`, tetto 8 GB** | `DownloadService` + LRU + indicatore spazio in impostazioni |
| Q4 | Database | **Room + KSP** | Eccezione documentata a `AGENTS.MD` §9, limitata a `:wear` |
| Q5 | Libreria v1 | **Base + Cartelle** | Schermata Cartelle in Fase 1 (`getIndexes` → `getMusicDirectory`) |
| Q6 | Libreria locale | **Anche file via `adb`/MTP** | Import in Fase 3b: scansione cartella, tag, `LocalFileEntity` |
| Q7 | Audio | **Nessuna transcodifica, originali** | Streaming e download a piena qualità; ALAC non riproducibile senza FFmpeg |
| Q8 | Distribuzione | **Sideload ora, Play in futuro** | Niente companion obbligatorio, ma architettura Play-compatibile |
| Q9 | Identità | **Confermato** | `minSdk 34`, `arm64-v8a`, `com.cappielloantonio.tempo.wear`, senza GMS |

Le due decisioni che alzano il rischio sono Q7 e Q6: gli originali tolgono la leva del bitrate
(consumo dati e batteria in streaming, download più pesanti) e l'import file aggiunge un modello di
metadati che non passa dal server. Entrambe restano reversibili: la transcodifica si può reintrodurre
come preferenza senza toccare l'architettura.

### 5.1 Domande originali (chiuse)

**Q1 — Modello di funzionamento.** `a` standalone (consigliato); `b` companion che dipende dal
telefono; `c` ibrido. *Conta per: modifiche a `:app`, supporto GMS, tempo.*

→ **Risposta: c — ibrido.** Fasi 0–4 standalone; companion in Fase 5, senza renderlo obbligatorio.

**Q2 — Riuso del client Subsonic.** `a` estrarre `:core` (consigliato, 2–3 giorni); `b` copia minima
nel modulo (più veloce, doppia manutenzione).

→ **Risposta: a — estrarre `:core`.**

**Q3 — Download.** `a` Media3 `DownloadManager` (consigliato, coerente col telefono); `b` OkHttp +
file audio reali (più semplice, meno feature); tetto di spazio default: 2 GB / 4 GB / 8 GB?

→ **Risposta: a — Media3 `DownloadManager`, tetto 8 GB** (configurabile, con spazio usato visibile).

**Q4 — Database.** `a` Room + KSP (eccezione documentata); `b` JSON/DataStore; `c` niente DB (non
consigliato). Se Q3=b, `b` torna coerente.

→ **Risposta: a — Room + KSP.**

**Q5 — Cosa deve esserci nella libreria v1.** Confermi questo set: Artisti, Album (recenti/casuali),
Preferiti, Playlist in sola lettura, Ricerca, Download? Fuori: podcast, radio, cartelle, generi,
shuffle "intelligente". Serve anche il **genere** o le **cartelle** (tipiche di chi ha librerie
vecchie non taggate)?

→ **Risposta: base + Cartelle.** Generi restano fuori dalla v1.

**Q6 — "Libreria locale".** Intendi solo ciò che si scarica dall'app (consigliato), o anche file
audio copiati sul watch via `adb`/`MTP`? La seconda opzione richiede un import file (SAF sul watch è
scomodo) e cambia il modello di metadati.

→ **Risposta: anche file copiati via `adb`/MTP**, importati in una cartella dedicata e indicizzati in
Room. Stima +1 settimana circa (Fase 3b).

**Q7 — Formati/qualità.** Va bene **transcodifica lato server** con tetto di bitrate configurabile
(default 128 kbps, scelta importante per batteria e traffico LTE) e **niente FFmpeg** in Fase 1? Ti
serve ALAC offline?

→ **Risposta: nessuna transcodifica, file originali.** Nessun tetto di bitrate, nessun FFmpeg in
Fase 1: i file ALAC vanno segnalati come non riproducibili.

**Q8 — Target e distribuzione.** Confermi `minSdk 34`, solo `arm64-v8a`, `applicationId`
`com.cappielloantonio.tempo.wear` indipendente (non un flavor di `:app`), app **senza GMS** (funziona
anche per chi usa `notquitemy`)? E in futuro: pubblicazione su Play (richiede companion + track watch)
o solo GitHub/sideload?

→ **Risposta: sideload ora, Play in futuro.** L'architettura non deve precludere companion e track
watch, ma la v1 non richiede né GMS né companion.

**Q9 — Identità tecnica (aggiunta in fase di risposta).** Confermi `minSdk 34`, solo `arm64-v8a`,
`applicationId` `com.cappielloantonio.tempo.wear`, nessun flavor, nessuna dipendenza GMS?
→ **Risposta: confermato.**

## 6. Fasi

### Fase 0 — Impalcatura (2–3 giorni)

- `settings.gradle`: `include ':wear'` e `include ':core'` (Q2=a).
- `wear/build.gradle`: `com.android.application` + Kotlin + plugin Compose, `minSdk 34`,
  `targetSdk 35`, `compileSdk 35`, `jvmTarget 11`, `abiFilters 'arm64-v8a'`,
  `buildFeatures { compose true }`, nessun flavor, plugin KSP per Room (Q4).
- Bump Kotlin root a 2.x (D5) + `org.jetbrains.kotlin.plugin.compose`, **commit `gradle:` separato**.
- Estrazione `:core` (Q2=a): spostare `subsonic/**` con i package invariati, recidere i 2
  accoppiamenti ad `App` (config iniettata: `serverUrl`, auth, `cacheDir`, `debuggable`), `:app`
  passa a `implementation project(':core')`.
- Manifest `:wear` con feature watch e permessi; icona/round icon proprie; tema Wear.
- Verifica: `:app` compila sui 3 flavor **e** `:wear:assembleDebug` produce l'APK.

### Fase 1 — Dati + navigazione (1.5–2 settimane)

- `data/`: repository Subsonic (browse, album, playlist, ricerca, preferiti) su `StateFlow`; cache
  in memoria delle ultime liste per non ripetere le richieste al ritorno.
- Schermate: Setup/Login (§12 di `WEAR-SCREENS.md`), Home (Continua, Recenti, Casuale),
  Library (Artisti → Album → brani, Playlist, **Cartelle**), Search (testo + voce, §14), Settings.
- Gestione errori esplicita: server non configurato, server irraggiungibile, offline → card
  azionabile, mai spinner infinito (lezione del piano 008).
- Verifica: `:wear:assembleDebug` + prova su watch (browse end-to-end).

### Fase 2 — Player e sessione (1 settimana)

Piano dettagliato: [`013-wear-playback-service.md`](013-wear-playback-service.md).

- `WearMediaService : MediaSessionService` (niente browse tree) + `MediaSession` + notifica media;
  `MediaController` nella UI, ongoing activity lasciata al sistema (fallback documentato).
- Player Compose: artwork, titolo/artista, progresso circolare, seek, next/prev, shuffle, volume.
- Audio: speaker del watch e cuffie BT senza codice di routing; pausa su disconnessione BT;
  audio focus; `WAKE_LOCK`/FGS per lo schermo spento.
- Scrobble + "recenti" locali; coda persistita e ripresa all'avvio.
- Verifica: riproduzione con schermo spento, con BT connesso/disconnesso, cambio brano da notifica.

### Fase 3 — Download e offline (1 settimana)

Design della schermata e del modello di spazio: [`../docs/WEAR-SCREENS.md`](../docs/WEAR-SCREENS.md) §13.

- `WearDownloadService` + `DownloadManager` sui **file originali**, tetto 8 GB configurabile,
  sfratto LRU solo oltre il tetto (mai import, mai coda/pin), riserva di sistema, notifica di
  avanzamento, spazio usato in impostazioni.
- Schermata Download: in corso / completati, spazio usato, rimozione; badge "scaricato" nelle liste.
- Riproduzione offline: `CacheDataSource` in lettura, `artwork` dalla cache locale; nessuna chiamata
  di rete se il server non è raggiungibile (fallback silenzioso sulla libreria locale).
- Verifica: modalità aereo → download riproducibili, UI senza errori.

### Fase 3b — Import file locali (circa 1 settimana, Q6)

Piano dettagliato: [`012-wear-local-import.md`](012-wear-local-import.md).

- Ingresso principale `adb push` in `getExternalFilesDir("import")` (nessun permesso, nessun root);
  in alternativa SAF (cartella o file multipli) con **copia** nell'area privata dell'app.
- Scansione + tag (`MediaMetadataRetriever`) → `LocalFileEntity`; `localId = "local:" + SHA-256(primi
  64 KiB + size)"` per una deduplica idempotente e una coda stabile.
- Deduplica **solo tra import** (stesso percorso, stesso contenuto, file ritaggato): download e
  import convivono con badge della sorgente, i master diversi non si nascondono.
- Rimozione che cancella solo le copie gestite dall'app; sweep all'avvio di tmp e righe orfane.
- Verifica: file mp3/flac copiati via `adb`, visibili nella sezione Locale e riproducibili in
  modalità aereo.

### Fase 4 — Rifiniture e sideload (3–5 giorni)

- Batteria: misura del consumo in streaming a piena qualità (30 min) e offline (30 min); **senza
  tetto di bitrate** la leva resta la cache e l'assenza di prefetch (v. rischi); `SimpleCache`
  streaming dimensionata.
- Accessibilità/testi (font scalati), stringhe `values` + `values-it`.
- Procedura di sideload in `docs/BUILD.md` (§2.1.2, §3) e `docs/WEAR.md`.
- `plans/README.md` aggiornato (stato DONE), `AGENTS.MD` §1/§2/§5.1/§9/§11 consolidati.

### Fase 5 — Companion (prevista, Q1=c)

Piano dettagliato: [`014-wear-companion.md`](014-wear-companion.md).

- Modulo `:companion` (`play-services-wearable`) incluso **solo** da `tempo`/`play`; il `main` resta
  senza GMS grazie a un bridge registrato da `Flavors`; `notquitemy` non ha companion.
- Il Data Layer trasporta **intenzioni, non file**: credenziali via `MessageClient` (mai persistite),
  impostazioni e richieste di download via `DataItem` con ack; i file li scarica il watch dal server.
- ⚠️ Richiede `play-services-wearable` anche in `:wear`: il companion è l'unica eccezione alla
  regola "nessuna dipendenza GMS", ma resta opzionale: nessuna funzione core dipende da GMS (piano 014 §1).
- Verifica: telefono + watch reali, 3 flavor compilati, `notquitemy` senza GMS nel classpath.

## 7. Verifica

Il repo non ha test: la verifica minima è la compilazione, quella funzionale è manuale sul watch.

```bash
# Fase 0 (tocca build root e :app): tutti e tre i flavor + il modulo wear
task verify
bash ./gradlew :wear:assembleDebug

# Iterazioni su :wear
bash ./gradlew :wear:compileDebugKotlin        # verifica rapida senza risorse
bash ./gradlew :wear:assembleDebug             # APK per il sideload

# Host aarch64 (Raspberry Pi 4): vale docs/BUILD.md §1.1 (AAPT2 x86-64 sotto qemu)
```

Checklist manuale (watch reale, `adb` in modalità wireless):

- [ ] `adb install -r wear-debug.apk` riesce su Pixel Watch; icona visibile nel launcher.
- [ ] Login con URL self-hosted (HTTP e HTTPS), token+salt; riapertura senza nuovo login.
- [ ] Browse Artisti → Album → brano; Album recenti; Preferiti; Playlist; Cartelle; ricerca testuale
      e vocale.
- [ ] Import di 3 file (mp3 + flac) via `adb push` e riproduzione in modalità aereo.
- [ ] Streaming di un file originale pesante (FLAC) dallo speaker e in BT: nessun underrun evidente.
- [ ] Riproduzione dallo **speaker** del watch, schermo spento, con controllo da notifica.
- [ ] Riproduzione con **cuffie Bluetooth**: play/pause e next dai comandi delle cuffie; pausa alla disconnessione.
- [ ] Download di un album: avanzamento in notifica, ripresa dopo interruzione forzata.
- [ ] Modalità aereo: libreria Download navigabile e brani riprodotti senza rete.
- [ ] Riavvio del watch: coda/ultimo brano ripristinati, download integri.
- [ ] Server spento: messaggio chiaro, nessun crash, download ancora funzionanti.
- [ ] Consumo batteria misurato (30 min streaming + 30 min offline), annotato nel diario.

## 8. Rischi

- **Bump Kotlin (D5)**: tocca il build di tutti i moduli. Va isolato in un commit `gradle:` e
  verificato sui 3 flavor prima di scrivere UI. Su host aarch64 le build Compose sono pesanti.
- **Compose su watch**: Material3 per Wear evolve in fretta; fissare le versioni in Fase 0 e non
  aggiornarle di passaggio.
- **Batteria e dati (Q7)**: con gli originali non c'è tetto di bitrate: un FLAC 24/96 in streaming
  su LTE è il caso peggiore per batteria e traffico. Se la misura in Fase 4 è insoddisfacente, la
  transcodifica va reintrodotta come preferenza (retrocompatibile con l'architettura) o si limita lo
  streaming ai formati compressi.
- **ALAC con gli originali (Q7)**: senza FFmpeg l'ALAC non è riproducibile. Va rilevato dal formato del
  brano e comunicato nella UI, non lasciato fallire in silenzio.
- **Storage**: 32 GB condivisi con il sistema; con originali e tetto 8 GB il margine è ~24 GB, ma un
  solo album in FLAC può pesare centinaia di MB: il contatore di spazio in impostazioni non è un
  dettaglio estetico.
- **Import file locali (Q6)**: SAF sul watch è scomodo e i file copiati via `adb` non hanno un
  proprietario chiaro: l'app deve cancellare solo ciò che ha importato lei.
- **FGS su Wear**: download e playback in foreground service hanno limiti di durata; il download
  deve poter riprendere, non deve dipendere da un servizio infinito.
- **Nessuna verifica qui**: questo host non ha emulatore Wear né device. Tutto ciò che riguarda
  resa, audio e batteria resta **non verificato** finché non si installa sul watch.
- **Doppia manutenzione** se Q2=b: due copie del client Subsonic che divergono al primo fix.

## 9. Riferimenti

- Compose per Wear OS: <https://developer.android.com/training/wearables/compose-setup>
- Wear Compose Material 3: <https://developer.android.com/jetpack/androidx/releases/wear-compose-m3>
- Ongoing Activity (`wear-ongoing`): <https://developer.android.com/jetpack/androidx/releases/wear>
- Media3 background playback / `MediaSessionService`: <https://developer.android.com/media/media3/session/background-playback>
- Media3 download: <https://developer.android.com/media/media3/exoplayer/downloading-media>
- Debug su watch (Wi-Fi/Bluetooth): <https://developer.android.com/training/wearables/get-started/debugging>

## 10. Diario

**2026-11-30 — Piano proposto.**
- Analisi del repo: `subsonic/` = 108 file / 2.430 righe, solo `RetrofitClient.kt` e
  `utils/CacheUtil.java` importano `App`; `Child` porta annotazioni Room + Parcelize; `MusicUtil`
  (URL builder) dipende da `App`/`Preferences`.
- Decisione di impostazione: app **standalone** in Fase 1, nessuna modifica a `:app`; companion solo
  come Fase 5 opzionale.
- Nessun file di codice toccato. Documentazione: questo piano, `docs/WEAR.md`, `AGENTS.MD`,
  `docs/BUILD.md`, `docs/ARCHITECTURE.md`, `plans/README.md`.
- Aperte Q1–Q8 (§5).

**2026-11-30 — Decisioni raccolte (Q1–Q9).**
- Ibrido (standalone + companion in Fase 5), `:core` estratto, Media3 download con tetto 8 GB, Room
  + KSP, libreria v1 con Cartelle, import file locali via `adb`/MTP, nessuna transcodifica (originali),
  sideload ora e Play in futuro, identità tecnica confermata.
- Aggiornati di conseguenza: §1, §2, §3, §4 (D1–D7), §5, §6 (nuova Fase 3b), §7, §8, questo diario
  e `docs/WEAR.md`.
- Sforzo rivisto a 6–8 settimane per effetto di Q6 (import) e Q7 (download più pesanti da provare).

**2026-11-30 — Design schermate e analisi del bump.**
- Creato [`docs/WEAR-SCREENS.md`](../docs/WEAR-SCREENS.md): Home, Library, Cartelle, Player su schermo
  tondo 192 dp (shell `AppScaffold` + `ScreenScaffold`, `TransformingLazyColumn`, `EdgeButton`,
  artwork circolare con anello di progresso, seek separato), con stati, accessibilità e schizzi.
- Creato [`011-kotlin-2-bump.md`](011-kotlin-2-bump.md): finestra KGP 2.2.0–2.2.10 con AGP 8.8.0 e
  Gradle 8.10.2, rischi per i tre flavor, piano di rollback; rilevato `JAVA_HOME` su JDK 25 invece
  del 17 richiesto.

**2026-11-30 — Coda/offline e import.**
- Aggiunto a `docs/WEAR-SCREENS.md` §8.4–8.9 il comportamento di coda e riproduzione offline: coda
  unica (cap 100, taglio dal brano toccato), shuffle/repeat Media3 con flag persistito, sorgente
  locale-prima-del-remoto, due `SimpleCache`, pausa con posizione conservata se cade la rete,
  ripristino in pausa, niente autoplay al riavvio/BT, `savePlayQueue` rinviata al companion.
- Creato [`012-wear-local-import.md`](012-wear-local-import.md): import via `adb`/SAF, pipeline,
  `localId`/deduplica, `LocalFileEntity`, rimozione e sweep.
- Creato [`013-wear-playback-service.md`](013-wear-playback-service.md): `MediaSessionService` senza
  browse tree, notifica a 3 azioni, ongoing activity automatica con fallback, media button e
  `onPlaybackResumption`, stop del FGS dopo 5 minuti di pausa, wake mode per sorgente.
- Aggiunto a `docs/WEAR-SCREENS.md` §13 il design di Locale e gestione spazio: budget (8 GB download,
  import mai sfrattati, cache 256/100/20 MB, riserva sistema), soglie e sfratto LRU con pin.
- Aggiunto §14: ricerca (campo Wear + voce, debounce 400 ms, ricerca locale offline) e playlist in
  sola lettura, riusando i componenti di §9.
- Aggiunto §15 Impostazioni: gruppi Account/Audio/Download/Spazio/Companion/Info, modifiche immediate,
  chiavi `SharedPreferences` del watch, companion mostrato come opzionale se GMS o telefono mancano.
- Coda non più in sola lettura (§8.4.1): modalità Modifica con ↑/↓/✕, undo 5 s, "Svuota" sui successivi,
  riordino disabilitato con shuffle attivo, download indipendenti dalle rimozioni.
- Creato [`014-wear-companion.md`](014-wear-companion.md): Data Layer per intenzioni (credenziali via
  `MessageClient`, impostazioni e richieste download via `DataItem` con ack), `:companion` solo nei
  flavor con GMS, bridge in `main`; companion opzionale, app standalone senza GMS (piano 014 §1).

**2026-11-30 — Login e offline.** Aggiunto a `docs/WEAR-SCREENS.md` §12 il flusso completo: wizard a
un campo per schermata per la tastiera Wear, normalizzazione/validazione URL, verifica `ping` con
timeout 8/10 s e salvataggio solo a esito positivo, tabella errori (401/403/404/TLS/offline),
persistenza allineata a `SubsonicPreferences` (`p/t/s` riletti dalla request, `enc:hex` per i server
`low_security`), offline come stato di prima classe e logout con scelta sui download.
