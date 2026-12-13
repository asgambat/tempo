# Plan 016 — Tile Wear OS per `:wear`

**Base commit:** `develop` @ 2026-12-01 · **Categoria:** feature (superficie Wear OS) · **Sforzo:** M (≈1,5–2 giorni + prove sul watch) · **Rischio:** medio-basso
**Stato:** COMPLETATO (F0–F5) — tutte le fasi implementate e compilate; resta la verifica funzionale sul watch (§7)

## Risposta breve

Un **solo tile** Material3, costruito con `Material3TileService` di `androidx.wear.tiles:tiles:1.6.2`
(stessa release della Compose Wear già in uso, `minCompileSdk 35`, nessun bump di SDK).

Comportamento:

- **In riproduzione**: copertina, titolo/artista, indicatore di progresso, controlli
  precedente / play-pausa / successivo; il tap sul contenuto apre il Player.
- **In pausa con coda salvata**: stesso layout con icona play; il tap su play riprende subito.
- **Inattivo senza coda**: scorciatoie Album / Cerca / Download e "Apri Tempo".
- **Non configurato**: "Configura" apre il wizard.
- **Offline**: stato "Offline" e accesso a Download/Player; "Riprendi" solo se il brano corrente è
  locale o la rete è disponibile.

L'azione del tile può lanciare **solo un'Activity**: per play/pausa/next/prev senza aprire l'app
serve una piccola `TileActionActivity` invisibile che inoltra il comando al
`WearPlaybackService`. La copertina non può usare `content://`: va scaricata/cachata e incorporata
come byte inline (`InlineImageResource`).

## 1. Decisioni chiuse (Q1–Q6)

| # | Domanda | Scelta | Conseguenza |
|---|---|---|---|
| Q1 | Contenuto | **Player + scorciatoie se inattivo** | Due layout nello stesso tile, selezionati dallo stato |
| Q2 | Controlli | **Play/pausa + prev/next + tap apre Player** | Servono 3 azioni media e 1 launch al Player |
| Q3 | Copertina | **Sì, con cache** | Pipeline download + downscale + WebP inline + cache disco/memoria |
| Q4 | "Riprendi" | **Avvia subito la coda salvata** | Deroga esplicita alla policy "mai autoplay all'apertura dell'app"; vale solo per il tap sul tile |
| Q5 | Stati speciali | **Configura / Offline con download** | Il tile legge sessione + connettività, senza ping al server |
| Q6 | Aggiornamento | **Push sugli eventi del player** | `requestUpdate` da `WearPlaybackService`, con throttle; niente polling |

## 2. Perimetro

**Dentro**

- Tile singolo, aggiungibile dal carosello del quadrante; label/descrizione localizzate.
- Stati: in riproduzione, in pausa, inattivo con coda, inattivo senza coda, non configurato, offline.
- Comandi media dal tile senza aprire l'app (prev, play/pausa, next) e ripresa della coda salvata.
- Scorciatoie: Album, Cerca, Download, Player.
- Copertina con cache (memoria + disco) e fallback a icona musicale.
- Aggiornamento push su play/pausa/cambio brano/fine coda + refresh di sistema mentre è visibile.
- Stringhe `values` + `values-it`, content description per TalkBack.

**Fuori**

- Secondo tile (scorciatoie separate) o tile configurabili.
- Coda, shuffle/repeat, volume, rating, seek dal tile.
- Controlli nei Quick Settings / media controls di sistema (già coperti dalla notifica Media3).
- Download o chiamate di libreria dal tile: solo navigazione e comandi al player.
- Preview statica del tile nel picker (`androidx.wear.tiles.PREVIEW`): opzionale, rimandata.
- Modifiche a `:app` o `:core`.

## 3. Architettura

```
TempoTileService : Material3TileService
├── TileStateResolver        legge sessione, rete, snapshot, coda persistita
├── TileArtwork              cache + download + downscale + WebP inline
└── TileActions              nomi azione/extras condivisi col resto del modulo

TileActionActivity (invisibile, noHistory)
└── startService(WearPlaybackService, ACTION_*)

WearPlaybackService
├── onStartCommand(action)   prev / toggle / next / resume (restore se coda vuota)
├── playerListener + ticker  → PlaybackSnapshotStore
└── PlaybackSnapshotStore    → TileService.getUpdater(...).requestUpdate(...)

MainActivity
└── EXTRA_OPEN_ROUTE         apre Album / Cerca / Download / Player
                              (senza sessione il wizard compare da solo)
```

### 3.1 File nuovi

| File | Contenuto |
|---|---|
| `wear/src/main/java/.../tile/TempoTileService.kt` | `Material3TileService`, `tileResponse` per stato, `setFreshnessIntervalMillis` |
| `wear/src/main/java/.../tile/TileState.kt` | `sealed interface TileState` + `TileStateResolver` (sessione, rete, snapshot, coda) |
| `wear/src/main/java/.../tile/TileActions.kt` | costanti `ACTION_*`, chiavi extra, helper `launchAction` |
| `wear/src/main/java/.../tile/TileActionActivity.kt` | trampolino trasparente, allowlist azioni, `startService`, `finish()` |
| `wear/src/main/java/.../tile/TileArtwork.kt` | cache disco/memoria, download con timeout, downscale, WebP, fallback |
| `wear/src/main/java/.../tile/TileUpdater.kt` | `requestUpdate` con throttle 10 s, `force` sugli eventi visibili |
| `wear/src/main/java/.../tile/TileNetworkMonitor.kt` | callback di rete con debounce 5 s → push del tile Offline/Online |
| `wear/src/main/java/.../wear/WearRoutes.kt` | nomi delle rotte condivisi da grafo e tile (`EXTRA_OPEN_ROUTE`) |
| `wear/src/main/java/.../playback/PlaybackSnapshotStore.kt` | snapshot volatile del player + throttle `requestUpdate` |
| `wear/src/main/res/drawable/ic_tile_*.xml` | play, pause, next, previous, albums, search, downloads, music (fallback) |

### 3.2 File modificati

| File | Modifica |
|---|---|
| `wear/build.gradle` | `implementation 'androidx.wear.tiles:tiles:1.6.2'` |
| `wear/src/main/AndroidManifest.xml` | `<service>` tile con permesso/intent filter, `<activity>` trampolino |
| `wear/src/main/res/values/themes.xml` | tema trasparente `Theme.Tempo.TileAction` |
| `wear/src/main/res/values{,-it}/strings.xml` | label tile, stati, azioni, content description |
| `wear/src/main/java/.../playback/WearPlaybackService.kt` | `onStartCommand`, pubblicazione snapshot, update tile, restore condiviso |
| `wear/src/main/java/.../playback/PlaybackStateStore.kt` | `peek()` leggero per il tile (senza risolvere URL) |
| `wear/src/main/java/.../playback/PlaybackController.kt` | pubblica lo snapshot anche quando la UI è aperta |
| `wear/src/main/java/.../MainActivity.kt` | `EXTRA_OPEN_ROUTE` → `pendingRoute` con token; `EXTRA_OPEN_PLAYER` ricondotto a `player`; alias `WearRoutes` |
| `wear/src/main/java/.../WearApplication.kt` | `TileArtwork.clear()` e snapshot azzerato in `logout()`, push su `refreshSession()`, avvio di `TileNetworkMonitor` |
| `docs/WEAR.md`, `docs/WEAR-SCREENS.md` | sezione Tile: stati, vincoli, verifica |

## 4. Comportamento per stato

| Stato | Contenuto | Azioni |
|---|---|---|
| **In riproduzione** | copertina, titolo (max 2 righe), artista, progresso, icone prev/play-pausa/next | comandi al player; tap su copertina/titolo → Player |
| **In pausa, coda presente** | come sopra, icona play | play riprende subito; tap → Player |
| **Inattivo, coda salvata** | "Riprendi ascolto" + ultimo brano, scorciatoie | Riprendi = restore + play; tap scorciatoia → schermata |
| **Inattivo, nessuna coda** | "Apri Tempo" + scorciatoie Album/Cerca/Download | solo navigazione |
| **Non configurato** | icona + "Configura il server" | apre l'app (il wizard compare da solo) |
| **Offline** | chip "Offline", ultimo brano se presente | Download/Player sempre; Riprendi solo se brano locale o rete disponibile |

Regole:

- Il tile **non fa ping** e **non chiama la libreria**: usa sessione, `ConnectivityManager` e stato
  persistito. L'unica rete ammessa è il download della copertina, eseguito **in background dal
  servizio** (`TileArtwork.prefetch`) e **mai dentro la richiesta del tile**: il launcher non deve
  mai aspettare la rete (né rischiare un tile vuoto se il DNS è lento).
- Se il processo è morto, `PlaybackSnapshotStore` è vuoto: il tile mostra l'ultimo brano da Room in
  pausa (uno stato "in riproduzione" senza processo sarebbe comunque falso).
- Dopo `logout` il tile torna a "Configura" e la cache artwork viene svuotata.

## 5. Dettagli tecnici

### 5.1 Dipendenza e compatibilità

- `androidx.wear.tiles:tiles:1.6.2` porta con sé `protolayout:1.4.2`,
  `protolayout-material3:1.4.2` e `protolayout-expression:1.4.2`.
- `aar-metadata`: `minCompileSdk=35`, `minAndroidGradlePluginVersion=8.6.0` → compatibile con
  `compileSdk 35` e AGP 8.8 già usati.
- La libreria dichiara `kotlin-stdlib 2.1.20`; il progetto usa Kotlin 2.2.0, compatibile.
- **Nessun bump** di Compose Wear, Kotlin, SDK o AGP. Un solo build online per scaricare gli
  artefatti; poi `--offline` torna a funzionare.

### 5.2 Layout Material3

- Root: `primaryLayout(...)` di `androidx.wear.protolayout.material3`, con `titleSlot` "Tempo".
- Controlli: `buttonGroup` + `iconButton` (tre elementi, come da linee guida Wear).
- Azione principale inattiva: `textEdgeButton` "Riprendi" / "Apri Tempo" / "Configura".
- Progresso: `circularProgressIndicator` con frazione statica aggiornata a ogni refresh; niente
  testo di tempo, per non mostrare numeri palesemente fermi tra un refresh e l'altro.
- Icone: `icon(ImageResource.Builder().setAndroidResourceByResId(...).build())`; servono i vector
  drawable elencati in §3.1.
- Tap sul contenuto: `ModifiersBuilders.Clickable` con `launchAction(ComponentName(context, MainActivity::class.java), extras)`.

### 5.3 Copertina inline

Vincolo verificato in ProtoLayout 1.4.2: `ImageResource` supporta **res id Android** o **byte
inline**; niente `content://`. I byte inline possono essere:
**compressi** (WebP/PNG, formato non specificato → `BitmapFactory`/`ImageDecoder`) oppure
**pixel grezzi** (`IMAGE_FORMAT_ARGB_8888`/`RGB_565`, con dimensioni obbligatorie). Pipeline:

1. `coverArtId` o `localArtworkPath` dallo snapshot/coda.
2. Cache memoria (ultime 8 copertine) → cache disco `cacheDir/tile-artwork/<hash>.webp`.
3. Miss: prefetch in background dal servizio, `WearSubsonic.coverUrl(id, 320)`, timeout 3 s,
   redirect; nessun log di URL o credenziali. Al termine `requestUpdate(force = true)`.
4. Decode con `inJustDecodeBounds` + `inSampleSize`, lato massimo 96 px, ricompressione **WebP**
   qualità 85 (~2–5 KB). Il tile incorpora il WebP compresso, non l'ARGB grezzo (~36 KB).
5. La richiesta del tile legge **solo memoria/disco**: cache miss → `ic_tile_music` come res id,
   senza bloccare il layout. Il prefetch successivo aggiorna il tile.
6. Cache invalidata al logout; età massima 7 giorni come `WearArtworkProvider`.

### 5.4 Azioni e trampolino

`ActionBuilders.launchAction` accetta solo `ComponentName` di un'**Activity**. Quindi:

```xml
<activity
    android:name=".tile.TileActionActivity"
    android:exported="true"
    android:excludeFromRecents="true"
    android:noHistory="true"
    android:taskAffinity=""
    android:theme="@style/Theme.Tempo.TileAction" />
```

- Tema trasparente, nessuna `setContentView`, `finish()` immediato dopo `startService`.
- Extra ammesso: solo `action` in allowlist (`toggle`, `next`, `previous`, `resume`). Qualsiasi altro
  valore viene ignorato. Nessun dato sensibile, nessuna credenziale.
- `WearPlaybackService.onStartCommand` (non final in Media3 1.5.1) intercetta le azioni prima di
  `super.onStartCommand`, che resta il percorso dei media button:

```kotlin
override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
        TileActions.TOGGLE -> { togglePlayPause(); return START_NOT_STICKY }
        TileActions.NEXT -> { next(); return START_NOT_STICKY }
        TileActions.PREVIOUS -> { previous(); return START_NOT_STICKY }
        TileActions.RESUME -> { resumeSavedQueue(); return START_NOT_STICKY }
    }
    return super.onStartCommand(intent, flags, startId)
}
```

- `resumeSavedQueue()`: se il player è vuoto, `container.playbackState.restore()` e
  `setMediaItems(...)`, `prepare()`, `play()`; se ha già elementi, `play()`.
- `toggle`: player vuoto → equivale a `resume`; altrimenti play/pausa.
- `next`/`previous`: player vuoto → restore, poi spostamento e play.
- Il servizio chiama `startForeground` tramite Media3 quando parte la riproduzione; il trampolino
  è un'attività avviata dall'utente, quindi non ricade nelle restrizioni di avvio FGS da background.
- Verifica esplicita su API 36 (Wear OS 6) di: avvio da tile a processo morto, pausa, ripresa.

### 5.5 Snapshot e aggiornamenti

`PlaybackSnapshotStore` (oggetto di processo, `@Volatile`):

```kotlin
data class Snapshot(
    val mediaId: String?, val title: String?, val artist: String?,
    val coverArtId: String?, val localArtworkPath: String?,
    val isPlaying: Boolean, val positionMs: Long, val durationMs: Long,
    val hasNext: Boolean, val hasPrevious: Boolean,
    val updatedAt: Long,
)
```

- Aggiornato da `WearPlaybackService` (listener + ticker già esistente) e da `PlaybackController`
  quando la UI è in primo piano.
- `requestUpdate` con throttle: immediato su play/pausa/cambio brano/fine coda, al massimo una
  richiesta ogni 10 s durante la riproduzione; nessun aggiornamento a ogni tick.
- `setFreshnessIntervalMillis(60_000)` mentre suona, `0` in pausa: è il sistema a decidere quando
  aggiornare il tile visibile; i push coprono gli eventi.
- `TileStateResolver` usa lo snapshot se `updatedAt` è recente; altrimenti `PlaybackStateStore.peek()`
  (nuovo metodo: legge `queueDao().items()` + `playbackStateDao().state()` e restituisce
  `QueueTrack`/indice/posizione **senza** risolvere gli URL di streaming).

### 5.6 Navigazione dal tile

- Nuovo extra `MainActivity.EXTRA_OPEN_ROUTE` con valori `albums`, `search`, `downloads`, `player`.
- In `onCreate`/`onNewIntent` il valore diventa uno stato `pendingRoute` con token crescente
  (stesso schema di `openPlayerRequests`, per non ricreare il grafo).
- In `WearNav`, un `LaunchedEffect(pendingRouteToken)` naviga verso la rotta; `EXTRA_OPEN_PLAYER`
  resta supportato e viene ricondotto a `player`.
- `singleTask` invariato: nessuna nuova activity nel flusso di navigazione.

### 5.7 Manifest del tile

```xml
<service
    android:name=".tile.TempoTileService"
    android:exported="true"
    android:label="@string/tile_label"
    android:description="@string/tile_description"
    android:permission="com.google.android.wearable.permission.BIND_TILE_PROVIDER">
    <intent-filter>
        <action android:name="androidx.wear.tiles.action.BIND_TILE_PROVIDER" />
    </intent-filter>
</service>
```

- `TileService.METADATA_PREVIEW_KEY` (`androidx.wear.tiles.PREVIEW`) è opzionale: rimandato.
- Nessun nuovo permesso: `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`
  sono già dichiarati.

### 5.8 Accessibilità e localizzazione

- Ogni icona ha `contentDescription` ("Precedente", "Riproduci", "Pausa", "Successivo", "Album",
  "Cerca", "Download").
- Titolo/artista su una o due righe con ellissi, come nelle schermate esistenti.
- Stringhe in `values/strings.xml` e `values-it/strings.xml`; label del tile corta ("Tempo") e
  descrizione di una riga.

### 5.9 Correzioni post-F3 (prova sul watch)

Tre problemi osservati dopo l'installazione di F3, corretti prima di F4:

1. **Controlli non centrati.** `buttonGroup(width = expand())` allinea i figli a sinistra quando
   hanno larghezza fissa. Il gruppo è ora a larghezza naturale (`wrap()`) dentro un `box`
   `expand()` con `HORIZONTAL_ALIGN_CENTER`.
2. **Icona play e brano non aggiornati dopo pausa + next.** `TileUpdater` scarta le richieste entro
   10 s e `publishSnapshot` usava sempre il percorso throttled. Ora i cambi di stato visibili
   (transizione brano, play/pausa, fine brano, errore) usano `publishSnapshot(..., force = true)`;
   solo il progresso del ticker resta throttled.
3. **Tile nero dopo aver aperto l'app.** Due cause: (a) il download della copertina avveniva dentro
   `tileResponse`, quindi una rete/DNS lenta poteva far fallire o svuotare la risposta; (b) il tile
   non aveva un background proprio e con un tema dinamico chiaro i testi diventavano invisibili.
   Ora la richiesta tile legge **solo cache**, il download avviene in background nel servizio e
   forza un update al termine; il layout è avvolto in un `box` con `colorScheme.background`; ogni
   eccezione di stato/layout produce un layout di emergenza leggibile invece di un tile vuoto.
   L'immagine inline è passata da ARGB grezzo (~36 KB) a **WebP compresso** (~2–5 KB).

### 5.10 Push, sessione e connettività (F4)

- **Eventi del player**: `WearPlaybackService` pubblica lo snapshot e chiama
  `TileUpdater.request(force = true)` su cambio brano, play/pausa, fine coda, errore e seek manuale;
  il solo progresso del ticker passa dal percorso throttled (10 s).
- **Sessione**: `AppContainer.refreshSession()` (login dal wizard, account inviato dal telefono) e
  `logout()` forzano un aggiornamento immediato. `logout()` azzera **prima** lo snapshot e poi
  chiede l'update: il tile torna a "Configura" senza mostrare l'ultimo brano di un'altra sessione.
- **Connettività**: `TileNetworkMonitor` registra `registerDefaultNetworkCallback` in
  `WearApplication.onCreate` e su `onAvailable`/`onLost` forza un update con debounce di 5 s (evita
  raffiche quando Wi-Fi e LTE si alternano). Il callback non tiene sveglio il dispositivo e non fa
  rete; se il processo è morto, la prima richiesta del tile rivaluta comunque `ConnectivityManager`.
- **Progresso**: `TileState.NowPlaying.progress` è calcolato in `TileStateResolver` avanzando
  `positionMs` del tempo trascorso da `snapshot.updatedAt` (solo mentre suona), così l'indicatore è
  coerente anche se la richiesta arriva 40–60 s dopo l'ultimo push. L'anello
  (`circularProgressIndicator`, 56 dp, stroke 4 dp, colori tonali) vive **attorno alla copertina** e
  non consuma spazio orizzontale.
- **Offline**: "Riprendi" compare solo se il brano corrente ha `localPath` (la coda salvata riparte
  senza rete); con un brano remoto il fondo mostra "Apri Tempo", dove Download e Player restano
  disponibili.
- **Freshness**: `null` in pausa (nessun refresh periodico a vuoto), 60 s mentre suona.

### 5.11 Navigazione e scorciatoie (F5)

- **`WearRoutes`** (nuovo file, package radice): nomi delle rotte pubblici, condivisi dal grafo e dal
  tile. In `MainActivity.kt` i `ROUTE_*` restano come alias brevi delle costanti di `WearRoutes`: un
  solo elenco di valori, nessuna possibilità di divergenza tra tile e destinazioni.
- **`MainActivity.EXTRA_OPEN_ROUTE`** (`"open-route"`): il valore è **il nome della destinazione**;
  sono ammessi solo `albums`, `search`, `downloads`, `player` (`WearRoutes.SHORTCUTS`). Qualsiasi
  altro valore viene ignorato, così un intent di terzi non può portare il grafo su rotte arbitrarie.
  `EXTRA_OPEN_PLAYER` resta supportato e viene ricondotto a `player` (notifica e ongoing activity).
- **Meccanismo**: in `onCreate`/`onNewIntent` l'extra diventa `pendingRoute = RouteRequest(route,
  token)` (stato Compose dell'Activity); in `WearNav` un `LaunchedEffect(pendingRoute)` naviga solo se
  la destinazione corrente è diversa. Il token crescente permette di ripetere la stessa richiesta
  (due tap sulla stessa scorciatoia) senza ricreare il grafo: `singleTask` invariato.
- **Tile inattivo**: colonna centrata con brano/ultimo ascolto + `buttonGroup` di tre `iconButton`
  (Album, Cerca, Download) e "Riprendi" / "Apri Tempo" nel `bottomSlot`. Ogni icona ha
  `contentDescription`; le icone sono `ic_tile_albums`, `ic_tile_search`, `ic_tile_downloads`.
  Layout **adattivo**: header (icona + titolo) e EdgeButton lasciano ~90 dp di main slot su 192 dp,
  quindi sotto il breakpoint Wear (225 dp) il testo è di una riga e senza artista; sopra compaiono
  due righe di titolo e l'artista. La riga di scorciatoie (48 dp) è sempre presente.
- **Offline senza scorciatoie**: il fondo porta all'app, dove Download e Player restano funzionanti;
  aggiungere tre pulsanti che aprirebbero schermate vuote sarebbe un vicolo cieco.
- **Verifica** (anche senza watch, per le rotte):
  `adb shell am start -n com.cappielloantonio.tempo/com.cappielloantonio.tempo.wear.MainActivity --es open-route albums`.

## 6. Fasi di implementazione

| Fase | Contenuto | Verifica |
|---|---|---|
| **F0 — Scheletro** ✅ | dipendenza, manifest, `TempoTileService` con layout "Tempo", `TileActionActivity` vuota, tema | `:wear:compileDebugKotlin`; tile visibile e apribile sul watch |
| **F1 — Stato** ✅ | `PlaybackSnapshotStore`, `PlaybackStateStore.peek()`, `TileStateResolver`, layout playing/idle senza artwork | compilazione; tile cambia stato con play/pausa |
| **F2 — Comandi** ✅ | azioni nel servizio, restore+play, trampolino, allowlist | play/pausa/next dal tile senza aprire l'app; prova a processo morto |
| **F3 — Copertina** ✅ | `TileArtwork`, cache, downscale, fallback | copertina corretta al cambio brano; offline usa cache o icona |
| **F4 — Push e stati speciali** ✅ | `requestUpdate` con throttle, freshness, sessione, connettività, progresso, setup/offline | tile aggiornato entro pochi secondi dagli eventi; logout → Configura; aereo → Offline |
| **F5 — Navigazione e rifiniture** ✅ | `EXTRA_OPEN_ROUTE`, scorciatoie, stringhe, content description, doc | tap su ogni scorciatoia; TalkBack; `docs/WEAR.md` aggiornato |

Regola di build: dopo ogni fase solo `:wear:compileDebugKotlin`; `:wear:assembleDebug` **una volta**
a fine F5 con la procedura a basso consumo di `docs/BUILD.md` (`--no-daemon`, `--max-workers=1`,
`-Xmx1400m`, Kotlin in-process, `QEMU_LD_PREFIX` su aarch64) e `task cleanup` finale.

## 7. Verifica manuale sul watch

1. Installazione pulita, nessuna sessione → tile "Configura"; tap → wizard.
2. Sessione valida, niente in riproduzione → scorciatoie; Album/Cerca/Download aprono la schermata giusta.
3. Riproduzione avviata dall'app, app chiusa dai recenti → tile con copertina e titolo; play/pausa,
   next e previous funzionano senza aprire l'app.
4. `adb shell am force-stop com.cappielloantonio.tempo` → tile mostra l'ultimo brano in pausa;
   tap play → il servizio riparte e riprende la coda.
5. Modalità aereo → stato Offline; un brano scaricato riparte; un brano remoto mostra l'errore nell'app.
6. Logout → tile torna a "Configura" e la cache artwork è vuota.
7. Batteria: `adb shell dumpsys batterystats` prima/dopo ~1 h con tile inattivo; nessuna richiesta di
   rete oltre al cambio brano.
8. Rotazione del quadrante e tile in primo piano: nessun testo tagliato sul display tondo.

Comandi utili:

```bash
adb logcat -s TempoTile WearPlaybackService
adb shell dumpsys activity service com.cappielloantonio.tempo/com.cappielloantonio.tempo.wear.tile.TempoTileService
adb install -r wear/build/outputs/apk/debug/wear-debug.apk
```

## 8. Rischi e mitigazioni

| Rischio | Mitigazione |
|---|---|
| Il sistema limita/throttla `requestUpdate` | push solo su eventi + `freshnessIntervalMillis`; nessun polling |
| Copertina troppo grande per le risorse del tile | downscale a 96 px + WebP (~2–5 KB), cache disco, fallback icona; la richiesta del tile non fa rete |
| Download artwork lento o assente | timeout 3 s, cache disco, fallback immediato; mai bloccare il tile |
| Tile "in riproduzione" stantio dopo morte processo | snapshot con timestamp + fallback Room in pausa |
| Trampolino esportato | allowlist rigida, nessun extra, `noHistory`, tema trasparente |
| Avvio servizio da background su API 36 | azione utente + attività visibile; test esplicito a processo morto |
| Ricreazione del grafo di navigazione | `pendingRoute` con token e `rememberUpdatedState`, come per il Player |
| Tile API 1.6.x ancora giovane | versione pinnata; nessun uso di API sperimentali oltre `Material3TileService` |

## 9. Stima

- F0–F1: ~0,5 giorno
- F2: ~0,5 giorno
- F3–F4: ~0,5 giorno
- F5 + prove sul watch: ~0,5–1 giorno

Totale ~2 giorni part-time, di cui almeno mezza giornata di verifica su Pixel Watch 5 (nessun
emulatore disponibile).
