# Wear OS — modulo `:wear`

> **Stato: Fasi 0–5 implementate** (2026-12-01): Fasi 0–4 verificate in compilazione, Fase 5 (companion) compilata ma mai provata su telefono + watch; resta la misura batteria. Il **tile del quadrante** (piano [`016`](../plans/016-wear-tile.md)) è implementato e compilato, da provare sul watch (§10). Il modulo `:wear` compila
> (`:wear:assembleDebug`) con setup/login, navigazione della libreria, ricerca, impostazioni,
> sessione media con notifica e artwork, seek, shuffle/repeat, coda persistita in Room con ripresa
> in pausa, scrobble, **download offline** (Media3 `DownloadManager`, tetto configurabile, cache
> condivisa col player) e **import di file locali** (`adb`/SAF, Room v2, riproduzione `file://`). Il piano esecutivo, le opzioni e le decisioni (Q1–Q9) sono in
> [`plans/010-wear-os-module.md`](../plans/010-wear-os-module.md) §5.0, il servizio in
> [`plans/013-wear-playback-service.md`](../plans/013-wear-playback-service.md); il design delle
> schermate in [`WEAR-SCREENS.md`](WEAR-SCREENS.md). Import locali, companion (Fase 5) e rifiniture
> sono implementati; restano la misura batteria e la prova su telefono + watch reali. Le regole di
> [`AGENTS.MD`](../AGENTS.MD) valgono per `:app`, con le eccezioni documentate per `:wear`.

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
| Kotlin | **2.2.0** + plugin `org.jetbrains.kotlin.plugin.compose` 2.2.0 | Bump condiviso nel build root (commit `gradle:`); `:app` e `:core` compilano con `-Xmetadata-version=2.0.0` per Room/Glide |
| `minSdk` / `targetSdk` / `compileSdk` | 34 / 35 / 35 | Wear OS 5+; nessun supporto Wear OS 2/3 |
| ABI | `armeabi-v7a` + `arm64-v8a` | Molti watch Wear OS 5 hanno userspace 32-bit: con il solo arm64 l'installazione fallisce (`INSTALL_FAILED_NO_MATCHING_ABIS`) |
| `jvmTarget` | 11 | `:app` resta a 8: sono moduli distinti |
| `applicationId` | `com.cappielloantonio.tempo` | **Uguale al flavor `tempo` del telefono**: il Wearable Data Layer consegna messaggi e data item solo tra app con lo stesso package name e la stessa firma. Il namespace resta `...tempo.wear`, nessun flavor |
| GMS | nessuna per l'app standalone; `play-services-wearable` solo per il companion (Fase 5) | Il companion è opzionale e si disattiva senza GMS: l'app resta completa (piano 014 §1) |
| Playback | Media3 `ExoPlayer` + `MediaSessionService` | Come `MediaService` del telefono |
| Download | Media3 `DownloadManager`/`DownloadService` | **File originali** (nessuna transcodifica), tetto 8 GB configurabile e LRU: il telefono non ha tetto |
| File locali | Import da `adb`/MTP o da cartella scelta (SAF) | Metadati dai tag; `LocalFileEntity` in Room, stesso player dei download |
| Persistenza | Room v2 (coda, stato player, ascolti recenti, file locali importati) + KSP; i download vivono nell'indice di Media3 (Fase 3) | Eccezione alla regola "niente KSP" di `AGENTS.MD` §9, limitata a `:wear`; KSP gira in **modalità 1** (`ksp.useKSP2=false`) perché Room 2.6.1 non supporta KSP2, e serve `room-ktx` per i DAO `suspend` |
| Threading | coroutine/`StateFlow` nel modulo | Il divieto di `:app` non si estende a `:wear` |

Versioni fissate in Fase 0: Wear Material3 **1.6.2** (la 1.7 richiede AGP 9.1), Compose via `activity-compose` 1.9.3, KSP 2.2.0-2.0.2 per Room. Media3 resta da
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
  `core/src/main/java/com/cappielloantonio/tempo/subsonic/`, package invariati) — **fatto in Fase 0**,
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
- **Cartelle**: cartelle vere del server, quando il server le espone (gonic sì: tiene l'albero
  completo; navidrome **no**, organizza solo per tag). Il primo livello sono le music folder
  (`getMusicFolders`, la sezione cartelle di `LibraryFragment`); se il server ne dichiara **una
  sola** il livello si salta e si mostra direttamente il suo contenuto (nessun nome è cablato:
  dipende solo dal numero di folder). Il contenuto si legge con `getMusicDirectory` sulla folder e,
  se è vuoto, con le voci `children` di `getIndexes` per la stessa folder — la via che usa la
  sezione cartelle del telefono. Ogni sottocartella si apre con `getMusicDirectory`, come
  `DirectoryFragment`. Se anche l'indice non ha cartelle si mostrano gli artisti (navidrome): mai una
  riga unica "nome della music folder" da riaprire, che è solo un livello in più. Gli id sono
  codificati nel percorso di navigazione (`Uri.encode`/`Uri.decode`).
- Nessuna sincronizzazione con il telefono in Fase 1: DB e download del watch sono indipendenti. Il
  companion (Wearable Data Layer) è Fase 5 e non deve diventare un prerequisito per configurare il
  watch né per qualsiasi altra funzione.

## 5. Riproduzione

- `WearMediaService : MediaSessionService` con `ExoPlayer`: `AudioAttributes` `USAGE_MEDIA` +
  `AUDIO_CONTENT_TYPE_MUSIC` con audio focus, `setHandleAudioBecomingNoisy(true)`,
  `setWakeMode(C.WAKE_MODE_NETWORK)`.
- **Uscita audio**: nessun codice di routing. Lo speaker del watch è il default; con cuffie
  Bluetooth connesse il sistema instrada su A2DP e i tasti multimediali arrivano alla
  `MediaSession`. La disconnessione BT mette in pausa (`becoming noisy`).
- **Indicatore cuffie**: `playback/AudioRouteMonitor` legge le uscite da `AudioManager.getDevices`
  (tipi A2DP, SCO e LE Audio) e il Player mostra "🎧 <nome>" quando una è collegata. Tipo e
  connessione **non richiedono permessi**, quindi l'indicatore funziona sempre; il **nome** richiede
  `BLUETOOTH_CONNECT` (Android 12+) e la richiesta parte una volta sola per processo, solo quando
  una cuffia risulta collegata. Senza permesso resta l'etichetta generica "Cuffie Bluetooth" (o
  una `SecurityException` viene ignorata): nome e indirizzo non vengono mai loggati. Il callback è
  registrato in `onStart` e rimosso in `onStop`: a UI chiusa non resta nessun listener, e il
  routing resta comunque al sistema.
- **Ongoing activity**: per le app media Wear la crea il sistema dalla notifica media; serve una
  `sessionActivity` valida e l'artwork via `content://`. Fallback esplicito con
  `androidx.wear:wear-ongoing` in [`../plans/013-wear-playback-service.md`](../plans/013-wear-playback-service.md) §8.
- **Ripresa** dopo processo morto o riavvio: `MediaButtonReceiver` +
  `onPlaybackResumption` legge coda e posizione da Room; in pausa all'apertura, in play solo su
  richiesta esplicita (tasto cuffie).
- UI: `MediaController` connesso in `onStart` e rilasciato in `onStop` (stesso ciclo del telefono).
- **Stato e ripresa (Fase 2)**: coda, indice, posizione, shuffle e repeat in Room; snapshot del
  player sul thread main e scrittura su IO con debounce 2 s. All'apertura la coda si ripristina in
  **pausa**; `onPlaybackResumption` (due parametri in Media3 1.5.1) copre `force-stop` e riavvio.
- **Controlli**: barra di progresso a tap e pulsanti ±10 s (`seekTo`), prev/play-next, shuffle e
  repeat con stato; gli errori diventano card azionabili (rete, formato, file, danneggiato).
- **Notifica**: notifica media standard di Media3, artwork servito da `content://`
  (`WearArtworkProvider`, cache su disco): nessun URL con `u`/`t`/`s` arriva al sistema. L'ongoing
  activity la crea Wear dalla notifica.
- **Ascolti**: "ascoltati di recente" locali in Room (5 voci in Home) e scrobble
  `submission=false` all'avvio + `submission=true` a metà brano o 4 minuti, una volta per brano,
  solo online.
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

**Implementati in Fase 3 (2026-12-01).**

- `WearDownloadService : DownloadService` (`foregroundServiceType="dataSync"`) con la notifica di
  avanzamento di `DownloadNotificationHelper` (canale `wear_downloads`) e **nessuno scheduler**: i
  download non ripartono da soli dopo un riavvio, riprendono quando l'app torna in primo piano
  (`resumeDownloads()`). Un solo download alla volta, per non scaldare il watch senza guadagno.
- `DownloadRepository`: l'indice di Media3 è l'unica fonte di verità per stato, dimensione e
  progresso; la UI osserva uno `StateFlow` aggiornato da `DownloadManager.Listener`, l'indice si
  legge su `Dispatchers.IO`.
- Metadati per l'offline in `DownloadRequest.data` (`DownloadMeta`, campi URL-encoded): album,
  titolo, artista, copertina, durata e indice del brano. Nessuna entità Room nuova, quindi
  **nessuna migrazione**; in cambio quei campi sono opachi per Media3.
- Due cache in `WearDownloadUtil`: `filesDir/downloads` con `NoOpCacheEvictor` (lo sfratto lo decide
  il repository) e `cacheDir/streaming_cache` LRU 256 MB. Il player legge prima i download, poi la
  cache di streaming, poi la rete: un album scaricato si riproduce in modalità aereo.
- **Chiave di cache = `id` del brano** (`CacheKeyFactory` sull'URL di `stream`, `customCacheKey` sul
  `DownloadRequest`): gli URL contengono `u`/`t`/`s` e cambiano a ogni token, quindi non possono
  essere la chiave né finire su disco.
- Tetto configurabile **2/4/6/8 GB** (default 8, `WearPreferences`) e riserva di sistema
  `max(1,5 GB, 5%)`: spazio utile = `libero − riserva`, tetto effettivo = `min(tetto, usato +
  utile)`. Prima di partire: stima dai `size` dei brani (fallback 5 MB a brano) più 200 MB di
  margine, altrimenti il download non parte.
- **Sfratto LRU** solo oltre il tetto e solo su album completati: mai quelli con pin, in coda o in
  riproduzione (la coda corrente arriva dal servizio al cambio brano). L'ultimo ascolto per album lo
  registra `markPlayed` in `WearPreferences`, con fallback al timestamp del download.
- UI: schermata **Download** (spazio usato/libero, in corso con percentuale, scaricati con
  dimensione, riproduzione offline da lì, rimozione con conferma e rimozione totale), chip
  **Scarica/Rimuovi/Mantieni** e badge ⤓ nel dettaglio album, **spazio usato e tetto** in
  Impostazioni. Design: [`WEAR-SCREENS.md`](WEAR-SCREENS.md) §13.
- **Rete e batteria (Fase 4)**: `DeviceConditions` legge le network capabilities e il broadcast
  sticky della batteria senza permessi extra. Il download non parte senza rete, con "Solo Wi-Fi"
  attivo su rete a consumo o con batteria sotto il 15% e non in carica; sopra i 200 MB stimati su
  rete a consumo chiede conferma ("Scarica comunque"), i download già in coda si mettono in pausa
  all'avvio a batteria bassa. Impostazioni: switch **Solo Wi-Fi**, tetto 2/4/6/8 GB, spazio usato;
  la schermata Download mostra anche importati e cache di streaming per far tornare i conti.
- **Companion opzionale (Fase 5)**: `CompanionListenerService` (`WearableListenerService`, action
  `BIND_LISTENER`) riceve dal telefono le credenziali come **messaggio** (mai persistite nel Data
  Layer), impostazioni di download e richieste di album come **data item**. `CompanionBridge`
  applica l'account (se il watch ne ha già uno diverso chiede conferma con notifica
  "Sostituisci"/"Ignora"), aggiorna tetto/solo Wi-Fi/sfratto, accoda i download con
  `DownloadRepository` e scrive esito e valori correnti in `/tempo/status`, che il telefono legge
  nella categoria **Wear OS** delle impostazioni. Il watch resta standalone: senza GMS il servizio
  non esiste e tutto si configura a mano.
  **Collegamento**: parte solo dal telefono — *Impostazioni → Wear OS → “Invia account
  all'orologio”* (oppure il menu della pagina dei server). Il watch non ha un pulsante “collega”:
  riceve l'account, lo applica e mostra l'esito in *Impostazioni → Dal telefono*. Perché il Data
  Layer consegni qualcosa, i due APK devono avere lo **stesso `applicationId`** (`tempo`, cioè
  `com.cappielloantonio.tempo`) e la **stessa firma**: telefono e watch devono essere accoppiati (app
  Wear OS del produttore) e il companion non esiste sui flavor `play`/`notquitemy`.
  **Diagnostica**: `Result.SENT` dice solo che la scrittura locale è riuscita, non che il watch ha
  ricevuto. Per questo la categoria Wear OS ha **Verifica collegamento** (`checkConnection`), che
  riporta Play Services, orologio raggiungibile e se uno stato è mai arrivato. Sul watch la riga
  *Dal telefono* mostra anche l'ora dell'ultimo stato (un rifiuto vecchio non si confonde con un
  invio appena fatto) e un account rifiutato dice **quale** dato manca (indirizzo, utente,
  password/token). **All'avvio** l'app riscrive `/tempo/status` (`CompanionBridge.publishStatus`,
  thread separato, fallimento silenzioso senza GMS): così il telefono distingue un canale mai usato
  da un canale rotto, senza dover inviare nulla. Se lo stato esiste già si conservano esito e
  messaggio; il primo scritto in assoluto ha stato `alive`.
  **Lo stato viaggia anche come messaggio.** Gli item del Data Layer possono restare fermi
  (sincronizzazione differita, account o firma), mentre i messaggi arrivano subito: `CompanionBridge`
  invia lo stesso JSON a `MessageClient` e sul telefono `WearStatusListenerService` (in `:companion`,
  dichiarato solo nei manifest dei flavor `tempo` e `play`) lo salva in `WearStatusStore`, che
  `fetchStatus` legge quando nessun item è disponibile. Il telefono chiede lo stato con un messaggio
  su `/tempo/status` prima di leggere, e il watch risponde pubblicandolo: così *Verifica
  collegamento* misura il canale nel momento in cui la si apre.
- **File locali** (Q6, **implementati in Fase 3b**): ingresso `getExternalFilesDir("import")` per
  `adb push` (nessun permesso, nessun root) più selettore SAF multi-file; copia obbligatoria in
  `filesDir/local` con `localId = "local:" + SHA-256(primi 64 KiB + size)`, tag da
  `MediaMetadataRetriever`, artwork 512 px in `filesDir/local-artwork`. Room v2 (`local_file`,
  migrazione manuale 1→2, ora v3 con la cache della libreria) e coda con `local_path`, così un import sopravvive al riavvio e si
  riproduce da `file://` in modalità aereo. Sweep all'avvio di tmp vecchi, righe orfane (rimosse) e
  file senza riga (spostati in `quarantine/`, mai cancellati). La rimozione tocca **solo** le copie
  dell'app: gli originali dell'utente non vengono mai spostati né cancellati.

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
<!-- Solo per il nome dell'uscita audio nel Player; senza permesso l'indicatore funziona -->
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
```

`usesCleartextTraffic` + `network_security_config` sono necessari per i server HTTP self-hosted,
come in `:app`.

Il **tile** aggiunge un `<service>` (`.tile.TempoTileService`, `exported=true`, permesso
`com.google.android.wearable.permission.BIND_TILE_PROVIDER`, intent-filter
`androidx.wear.tiles.action.BIND_TILE_PROVIDER`) e un'`<activity>` trasparente
`.tile.TileActionActivity`: `ActionBuilders.launchAction` accetta **solo** un'Activity, quindi i
comandi media del tile passano dal trampolino, che inoltra al `WearPlaybackService` e chiude subito.
Nessun permesso nuovo: bastano `INTERNET` e `ACCESS_NETWORK_STATE` già dichiarati.

Il servizio del companion dichiara gli intent-filter specifici `MESSAGE_RECEIVED` e `DATA_CHANGED`
con `android:pathPrefix="/tempo"` (i payload usano tutti quel prefisso), non il vecchio
`com.google.android.gms.wearable.BIND_LISTENER`: è deprecato e il lint lo segnala come errore,
bloccando `:wear:assembleRelease`.

## 8. Sideload

Il watch non ha Play Store in fase 1: si installa l'APK debug.

```bash
# 1. watch in modalità sviluppatore + debug wireless (Impostazioni → Sistema → Informazioni)
adb pair <ip>:<porta-pairing>
adb connect <ip>:<porta-debug>

# 2. build e installazione
bash ./gradlew :wear:assembleDebug
adb install -r wear/build/outputs/apk/debug/wear-debug.apk

# 3. avvio con setup precompilato (facoltativo, per test e script)
adb shell am start -n com.cappielloantonio.tempo/com.cappielloantonio.tempo.wear.MainActivity \
  --es server https://music.example.com --es user nome
```

Gli extra `server`/`user` precompilano solo i primi due passi del wizard; la password si digita
sempre sul watch (non passa mai da `adb` o dalla riga di comando) e l'account viene salvato solo
dopo un `ping` riuscito.

Su host aarch64 (Raspberry Pi 4) vale `docs/BUILD.md` §1.1: AAPT2 è un binario x86-64 e richiede
`QEMU_LD_PREFIX` (anche l'`adb` dell'SDK è x86-64: `export QEMU_LD_PREFIX=/usr/x86_64-linux-gnu`
prima di usarlo). Le build Compose sono pesanti: meglio sulla macchina dell'utente o in CI.

## 9. Limiti dichiarati

- Integrazione col telefono **opzionale** (Fase 5, [`../plans/014-wear-companion.md`](../plans/014-wear-companion.md)):
  credenziali, un sottoinsieme di impostazioni e richieste di download via Data Layer. Usa GMS se
  presente e `play-services-wearable` in `:app` solo per `tempo`/`play`; senza GMS o senza companion
  il watch resta completo e configurabile a mano.
- Solo Wear OS 5+ (`minSdk 34`), ABI `armeabi-v7a` e `arm64-v8a`. I watch con Wear OS 3/4 restano fuori.
- Nessuna transcodifica: lo streaming usa gli originali, quindi più dati e batteria rispetto al
  telefono (dove la transcodifica è configurabile). È reversibile: reintrodurla come preferenza non
  cambia l'architettura.
- Scrobble **solo online** nella v1: nessuna coda di eventi offline da inviare dopo (il "recenti"
  locale funziona, le statistiche del server no).
- Coda non sincronizzata col server (`savePlayQueue` fuori v1, v. §5).
- Import file locali: implementato come Fase 3b del piano 010 (dettagli in
  [`../plans/012-wear-local-import.md`](../plans/012-wear-local-import.md)). La schermata Download
  mostra due sezioni (Scaricati, Importati); manca il badge di sorgente per singola riga e la
  schermata Gestisci separata.
- Nessun decoder FFmpeg in Fase 1: ALAC non è riproducibile, né offline né in streaming, senza l'AAR
  (AAR solo arm64: utilizzabile solo sui watch con userspace 64-bit).
- Nessuna pubblicazione su Play nella v1: un'app watch su Play richiede un companion o un track
  dedicato. L'architettura (standalone + companion in Fase 5) la lascia aperta.
- Notifica: canale e importanza sono quelli di default di Media3, nessuna `OngoingActivity`
  costruita a mano. Se sul watch l'icona non comparisse, il fallback `wear-ongoing` è nel piano 013 §8.
- Download: un solo flusso alla volta e nessuno scheduler (niente ripresa al boot dell'orologio).
  La schermata è una sola: il design Locale + Gestisci di §13 è ridotto a Download (spazio, in corso,
  scaricati, importati, rimozione). La pausa sotto il 15% è verificata all'avvio e prima di accodare,
  non in continuo: un download già in corso arriva a termine.
- Offline: la schermata Download funziona sempre; quando l'ultima chiamata al server fallisce per
  rete/TLS (`MusicRepository.reachable`) **Home** mostra la card "Server non raggiungibile" con
  Riprova, tiene i "recenti" dalla cache e aggiunge la sezione **Disponibile offline** (album
  scaricati e file importati, riproduzione diretta), mentre **Library** mette in cima l'avviso e la
  voce Download.
- **Cache della libreria (Room v3)**: artisti, righe delle liste album e dettaglio album con brani
  si salvano a ogni risposta riuscita (`cached_artist`, `cached_album_entry`, `cached_album`,
  `cached_album_track`), così artisti, album, "album di un artista" e dettaglio album si sfogliano
  anche senza server; il sort casuale non viene persistito e viene servito mescolando la lista
  alfabetica. Tetti: 200 righe per ordinamento/artista e 80 dettagli album (i più vecchi si
  scartano con i loro brani). Al logout la cache viene svuotata: è legata all'account. Playlist,
  preferiti e ricerca restano **solo online** (mostrano la card di errore).
- `WearArtworkProvider` è `exported=true` in sola lettura: le copertine sono pubbliche sul server e
  il sistema (notifica, ongoing) deve poterle aprire, come fa il telefono per Android Auto.
- **Coda (schermata implementata)**: `ui/QueueScreen.kt` elenca la coda della sessione
  (`PlayerUiState.queue`), con tap per saltare al brano e pulsanti ⤒/⤓/✕ per riordino e rimozione,
  tutti via `MediaController` (`moveMediaItem`/`removeMediaItem`/`seekTo`). I pulsanti sostituiscono
  il trascinamento, poco affidabile su 1.4". Le azioni sono locali alla sessione: nessuna
  sincronizzazione con `savePlayQueue`.
- Verifica: il repo non ha test; la verifica minima è la compilazione, quella funzionale è manuale
  sul dispositivo (audio, batteria, download).
- Navigazione: con `compose-navigation` 1.6.2 il grafo del `SwipeDismissableNavHost` va costruito
  con `androidx.wear.compose.navigation.composable` (destinazioni `WearNavigator`); usando il
  `composable` di `androidx.navigation.compose` la back stack del `WearNavigator` resta vuota e
  l'host non disegna nulla (schermata nera). Il controller va creato con `remember`, non con
  `rememberSwipeDismissableNavController()`: il `WearNavigator` non implementa
  `onSaveState`/`onRestoreState`, quindi una ricreazione dell'Activity lascerebbe di nuovo la back
  stack vuota.

## 10. Tile del quadrante

Implementato nel piano [`016-wear-tile.md`](../plans/016-wear-tile.md) (fasi F0–F5, 2026-12-01): un
solo tile Material3 (`Material3TileService`, `androidx.wear.tiles:tiles:1.6.2` +
`protolayout-material3:1.4.2`), senza bump di SDK/AGP/Kotlin.

**Il tile non fa ping e non chiama la libreria.** Decide lo stato da sessione, `ConnectivityManager`,
snapshot del player in memoria e coda persistita in Room (`PlaybackStateStore.peek()`).

| Stato | Contenuto | Azioni |
|---|---|---|
| In riproduzione / in pausa | copertina con anello di progresso, titolo (max 2 righe), artista, stato, prev/play-pausa/next | comandi al player; tap sul contenuto → Player |
| Inattivo con coda salvata | ultimo brano in pausa + scorciatoie Album/Cerca/Download | "Riprendi" avvia subito la coda salvata; tap scorciatoia → schermata |
| Inattivo senza coda | "Nessuna riproduzione" + scorciatoie | "Apri Tempo"; tap scorciatoia → schermata |
| Non configurato | "Configura il server" | apre l'app (il wizard compare da solo) |
| Offline | "Offline", ultimo brano se presente | "Riprendi" solo se il brano corrente è già sul watch; altrimenti "Apri Tempo" |

Regole e vincoli:

- **Copertina**: `ImageResource` accetta solo res id Android o byte inline, mai `content://`. La
  richiesta del tile legge **solo cache** (memoria, ultime 8 copertine; disco
  `cacheDir/tile-artwork/*.webp`, 7 giorni); il download avviene in background nel servizio
  (`TileArtwork.prefetch`) e al termine forza un aggiornamento. L'immagine viaggia come WebP
  compresso (2–5 KB), non ARGB grezzo (~36 KB).
- **Push**: `TileUpdater.request(force = …)` con throttle di 10 s; `force = true` su cambio brano,
  play/pausa, fine coda, errore, seek, login/logout e cambi di rete; il solo progresso del ticker usa
  il percorso throttled. `freshness` 60 s mentre suona, `null` in pausa (nessun refresh a vuoto).
- **Sessione**: `AppContainer.refreshSession()` e `logout()` forzano un update; il logout azzera
  snapshot e cache artwork, così il tile torna subito a "Configura".
- **Rete**: `TileNetworkMonitor` registra `registerDefaultNetworkCallback` all'avvio del processo e
  forza un update (debounce 5 s) quando la rete appare o sparisce. Non tiene sveglio il dispositivo.
- **Progresso**: anello `circularProgressIndicator` attorno alla copertina; la frazione è avanzata
  con `snapshot.updatedAt`, quindi resta coerente anche tra un push e l'altro.
- **Azioni**: `launchAction` avvia solo Activity → `TileActionActivity` trasparente per
  prev/play-pausa/next/riprendi; `MainActivity` per aprire Player o una scorciatoia.
- **Navigazione**: `MainActivity.EXTRA_OPEN_ROUTE` con valori `albums`, `search`, `downloads`,
  `player` (`WearRoutes.SHORTCUTS`); `EXTRA_OPEN_PLAYER` resta supportato. `singleTask` invariato.
- **Accessibilità**: ogni icona ha `contentDescription`; titolo max 2 righe con ellissi; bottoni a
  ≥ 48 dp centrati.
- **Spazio verticale**: su un quadrante da 192 dp header ed EdgeButton lasciano ~90 dp al contenuto;
  il layout inattivo è quindi adattivo (una riga di testo sotto il breakpoint Wear di 225 dp, due
  righe più artista sopra) e la riga di scorciatoie resta sempre da 48 dp.
- **Limiti**: nessuna preview statica del tile (`METADATA_PREVIEW_KEY`), nessun aggiornamento a
  processo morto (lo stato viene rivalutato alla richiesta successiva), un solo tile per app.

Verifica rapida:

```bash
# rotte percorse anche dalle scorciatoie del tile (utili senza watch)
adb shell am start -n com.cappielloantonio.tempo/com.cappielloantonio.tempo.wear.MainActivity --es open-route albums
adb shell am start -n com.cappielloantonio.tempo/com.cappielloantonio.tempo.wear.MainActivity --es open-route search
adb shell am start -n com.cappielloantonio.tempo/com.cappielloantonio.tempo.wear.MainActivity --es open-route downloads

adb logcat -s TempoTileService TileArtwork TileNetworkMonitor WearPlaybackService
adb shell dumpsys activity service com.cappielloantonio.tempo/com.cappielloantonio.tempo.wear.tile.TempoTileService
```
