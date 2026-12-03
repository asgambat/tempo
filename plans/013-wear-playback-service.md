# Plan 013 — Servizio di riproduzione del watch (MediaSessionService)

**Base commit:** `develop` @ 2026-11-30 · **Categoria:** feature (modulo `:wear`, Fase 2 del piano 010) · **Sforzo:** M (4–6 giorni) · **Rischio:** medio
**Stato:** IMPLEMENTATO (2026-11-30) — `:wear` con servizio, notifica, ripresa e coda persistita; prove su device da fare

## Risposta breve

`WearMediaService : MediaSessionService` con `ExoPlayer` (Media3 1.5.1), **non** `MediaLibraryService`:
sul watch non c'è un albero di browse da esporre (niente Android Auto), la UI parla direttamente con
un `MediaController`. La notifica è quella standard di Media3 (play/pause, precedente, successivo);
Wear crea **automaticamente** l'ongoing activity dalle notifiche media, quindi non serve costruirla a
mano — serve però una `sessionActivity` valida e un artwork raggiungibile via `content://`.

La ripresa dopo chiusura del processo o riavvio passa da `MediaButtonReceiver` +
`onPlaybackResumption`, che restituisce coda, indice e posizione da Room. All'avvio dell'app la coda
si ripristina **in pausa**; la riproduzione parte solo se l'utente preme play (sul watch o sulle
cuffie).

## 1. Perimetro

**Dentro**

- Servizio media in foreground (`mediaPlayback`), sessione, comandi, media button.
- Notifica media con artwork, canale dedicato, azioni precedente/play-pausa/successivo.
- Ripresa da processo morto/riavvio, con posizione, shuffle e repeat.
- Audio focus, becoming noisy, wake lock per tipo di sorgente.
- Mappatura errori di riproduzione verso messaggi azionabili.
- Persistenza di coda, indice, posizione (debounce 2 s) e flush alla distruzione.

**Fuori**

- `MediaLibraryService` e browse tree: il telefono li ha per Android Auto, il watch no.
- Cast, selettore di dispositivi Bluetooth, UI del volume, equalizzatore, ReplayGain (v1).
- Sincronizzazione `savePlayQueue` col server (rimandata al companion, v. piano 010).
- Scrobble offline (v. `WEAR-SCREENS.md` §8.8).
- Player video, HLS, download in corso dentro il servizio (sono `DownloadService`).

## 2. Componenti

| Componente | Responsabilità |
|---|---|
| `WearMediaService : MediaSessionService` | ciclo di vita, canale, player, sessione, stop su pausa prolungata |
| `WearSessionCallback : MediaSession.Callback` | `onPlaybackResumption`, log dei controller connessi |
| `PlaybackStateStore` | coda e stato del player su Room (`QueueEntity` + riga di stato) |
| `QueueItemResolver` | da `QueueItem` a `MediaItem` con URI locale o remota (v. §5) |
| `PlayerConnection` | `MediaController` connesso in `onStart`, rilasciato in `onStop` |
| `WearPlaybackNotification` | provider della notifica (default Media3 + canale + icona) |
| `WearArtworkProvider` | `ContentProvider` read-only per le copertine nella notifica |
| `PlaybackErrorMapper` | `PlaybackException` → messaggio, azione, retry |

Il servizio non parla mai con la UI e la UI non tocca mai `ExoPlayer`: l'unico ponte è
`MediaController`, come `MediaManager`/`MediaBrowser` sul telefono.

## 3. Manifest

```xml
<service
    android:name=".playback.WearMediaService"
    android:exported="true"
    android:foregroundServiceType="mediaPlayback">
    <intent-filter>
        <action android:name="androidx.media3.session.MediaSessionService" />
    </intent-filter>
</service>

<receiver
    android:name="androidx.media3.session.MediaButtonReceiver"
    android:exported="true">
    <intent-filter>
        <action android:name="android.intent.action.MEDIA_BUTTON" />
    </intent-filter>
</receiver>
```

Permessi: `INTERNET`, `ACCESS_NETWORK_STATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE`,
`FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`.
`BLUETOOTH_CONNECT` **non** serve: il routing A2DP è di sistema e i tasti arrivano alla sessione.

Nota: il `MediaButtonReceiver` di Media3 va dichiarato **solo** insieme a
`onPlaybackResumption`; senza il receiver la ripresa da processo morto non funziona, senza il callback
il receiver è un errore. Non aggiungere un `BroadcastReceiver` proprio per i media button: ruberebbe
gli eventi alla sessione.

## 4. Ciclo di vita del servizio

| Momento | Cosa succede |
|---|---|
| `onCreate` | canale notifica, `ExoPlayer`, `MediaSession` con `sessionActivity`, provider notifica, `setPlayer` |
| `onGetSession` | restituisce l'unica sessione |
| Play | Media3 porta il servizio in foreground (`mediaPlayback`); gestire `ForegroundServiceStartNotAllowedException` con pausa e log, mai crash |
| `onTaskRemoved` | se non sta suonando o la coda è vuota → `stopSelf()`; se sta suonando → resta |
| Pausa > 5 min | flush dello stato e `stopSelf()`: niente foreground service infinito per un player fermo; la notifica sparisce e la ripresa resta possibile |
| `onDestroy` | flush finale, `player.release()`, `session.release()` |
| Errore di rete | nessuno stop automatico: pausa con posizione conservata, il servizio resta finché l'utente non decide |

Il canale (`media_playback`) è creato in `onCreate`, importanza **LOW**, senza suono né vibrazione,
badge disattivato: una notifica di riproduzione che suona è un bug.

## 5. MediaItem e sorgente

`QueueItemResolver` costruisce il `MediaItem` una volta, con la sorgente già risolta:

```kotlin
MediaItem.Builder()
    .setMediaId(queueItem.mediaId)                    // stabile: è la chiave della coda
    .setUri(resolvedUri)                              // cache://, file:// o https://…/rest/stream
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title).setArtist(artist).setAlbumTitle(album)
            .setArtworkUri(artworkUri)                 // content://, mai un Bitmap
            .setDurationMs(durationMs)
            .setIsBrowsable(false).setIsPlayable(true)
            .build()
    )
    .build()
```

- **Niente credenziali nei metadati**: l'URL di streaming contiene `u`/`t`/`s`; la notifica e il
  sistema non devono riceverlo. Nel `MediaItem` resta `mediaId` + URI risolto, e per i remoti l'URI
  viene ricostruito al momento, non serializzato nella notifica.
- Artwork: `content://<applicationId>.artwork/<coverArtId>` tramite `WearArtworkProvider` (stesso
  schema del telefono, `exported=false`, `grantUriPermissions`), con fallback su file locale per
  download e import.
- Download: `CacheDataSource` sopra la `SimpleCache` dei download; file importati: `file://`.

## 6. Sessione e comandi

```kotlin
session = MediaSession.Builder(this, player)
    .setSessionActivity(openAppPendingIntent)   // obbligatorio: ongoing activity e notifica
    .setCallback(WearSessionCallback(stateStore))
    .build()
```

- Comandi esposti: play/pause, stop, next/previous, seek ±10 s
  (`setSeekBackIncrementMs(10_000)` / `setSeekForwardIncrementMs(10_000)`), shuffle, repeat.
  Media3 calcola i comandi disponibili dallo stato della coda: non forzarli.
- **Tasti delle cuffie**: play/pause toggle, next, previous, stop arrivano alla sessione senza codice;
  le mappature (doppio tap = next, ecc.) le fa l'OEM. Non intercettare i tasti volume.
- **Bluetooth**: il routing speaker/A2DP è di sistema. Alla disconnessione `handleAudioBecomingNoisy`
  mette in pausa; alla riconnessione **non** si riprende da soli. La notifica mostra lo stato in pausa
  e l'utente riprende da lì.
- **Audio focus**: `AudioAttributes` usage `MEDIA`, content type `MUSIC`, `handleAudioFocus = true`.
  Perdita transitoria → pausa e ripresa automatica; perdita permanente → pausa; chiamate e notifiche
  gestite dal sistema.
- `setWakeMode(C.WAKE_MODE_NETWORK)` alla costruzione e **`player.setWakeMode(C.WAKE_MODE_LOCAL)`**
  quando l'item corrente è locale, per non tenere il Wi-Fi lock durante l'offline.

## 7. Notifica

- `DefaultMediaNotificationProvider` con `setChannelId("media_playback")`,
  `setNotificationId(1001)` e icona piccola dedicata; `setMediaNotificationProvider(provider)` sul
  servizio.
- Azioni: **precedente, play/pausa, successivo** (le tre che stanno nella vista compatta Wear).
  Seek e stop restano disponibili via sessione, non nella notifica.
- Artwork via `content://`: una notifica non può trasportare un `Bitmap`, e il sistema la carica da
  solo. Senza provider l'artwork sparisce nella notifica e sull'ongoing.
- Aggiornamenti: li gestisce Media3 sugli eventi del player; nessun polling e nessun aggiornamento a
  ogni tick del progresso (batteria).
- `POST_NOTIFICATIONS`: dichiarato e gestito se negato. Le notifiche di sessione media hanno un
  trattamento particolare da parte del sistema, ma **non darlo per scontato**: verificare sul watch
  con permesso negato che i controlli restino raggiungibili.

## 8. OngoingActivity

La documentazione Wear attuale dice che per le app media **il sistema crea automaticamente**
l'ongoing activity dalla notifica media; i requisiti sono la notifica pubblicata (la fa Media3) e la
`sessionActivity` valorizzata. Quindi in v1 **non si costruisce** un `OngoingActivity` a mano.

Fallback, solo se sul device l'icona sul quadrante non compare: provider di notifica custom che
costruisce il builder con `MediaStyleNotificationHelper.MediaStyle(session)`, poi

```kotlin
OngoingActivity.Builder(context, NOTIFICATION_ID, notificationBuilder)
    .setStaticIcon(R.drawable.ic_notification)
    .setTouchIntent(openAppPendingIntent)
    .build()
    .apply(context)
```

L'icona statica e il touch intent sono obbligatori (senza, eccezione). L'ongoing sparisce quando il
servizio si ferma: è un altro motivo per fermarlo dopo 5 minuti di pausa.

## 9. Ripresa e stato

```kotlin
override fun onPlaybackResumption(
    mediaSession: MediaSession,
    controller: MediaSession.ControllerInfo,
    isForPlayback: Boolean,
): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
    val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
    ioScope.launch {
        val restored = stateStore.restore()            // coda, indice, posizione, shuffle, repeat
        future.set(MediaSession.MediaItemsWithStartPosition(
            restored.items, restored.index, restored.positionMs
        ))
    }
    return future
}
```

- La firma a **tre parametri** (`isForPlayback`) è quella documentata oggi per Media3 1.5; in Fase 0
  si conferma sulla versione fissata (esistono esempi a due parametri per versioni precedenti).
- Il future va completato **in fretta**: la lettura da Room è una query piccola, ma va fatta su IO e
  non sul thread principale.
- Shuffle e repeat si impostano prima di completare il future, così la ripresa parte con lo stato
  giusto.
- **Autoplay**: all'apertura dell'app la coda si ferma in pausa. Se la ripresa arriva da un tasto
  delle cuffie o dal sistema (`isForPlayback = true`), la riproduzione parte; è una richiesta
  esplicita dell'utente, non un autoplay all'avvio.
- Cold start dalla UI: `setMediaItems(items, index, positionMs)`, `prepare()`, nessun `play()`.
- Flush dello stato su pausa, transizione, stop, `onDestroy`; debounce 2 s durante la riproduzione.
- **Nessuna sincronizzazione con `savePlayQueue`** in v1: il telefono è l'unico che scrive la play
  queue server-side.

## 10. Errori

| `PlaybackException` | Messaggio | Azione |
|---|---|---|
| `ERROR_CODE_IO_NETWORK_CONNECTION_FAILED`, `…TIMEOUT` | "Server non raggiungibile" | un retry dopo 3 s, poi pausa + Riprova |
| `ERROR_CODE_DECODING_FORMAT_UNSUPPORTED` | "Formato non supportato (ALAC?)" | Salta |
| `ERROR_CODE_IO_FILE_NOT_FOUND`, `…NO_PERMISSION` | "File non più disponibile" | Salta / Vai ai download |
| `ERROR_CODE_PARSING_CONTAINER_MALFORMED` | "File corrotto" | Salta, segnala il download da rifare |
| altro | "Riproduzione interrotta" | Riprova |

- Un solo retry automatico, poi decide l'utente: niente loop di riconnessione che consuma batteria.
- L'errore viene persistito nello stato (`Error(kind)`), così la card sopravvive alla riapertura
  dell'app; la notifica resta in pausa.
- `PlaybackErrorMapper` è l'unico punto in cui si traducono i codici Media3: nessun messaggio tecnico
  in UI.

## 11. Batteria

- Wake mode per tipo di sorgente (NETWORK solo per i remoti), nessun wake lock in pausa.
- Preload 3 brani (`DefaultLoadControl` con buffer ridotti), non i 15 del telefono.
- Nessun aggiornamento di notifica a ogni secondo, nessun prefetch di artwork, nessun visualizer.
- Stop del foreground service dopo 5 minuti di pausa; la coda resta in Room.
- Misura obbligatoria in Fase 4: 30 min streaming (BT), 30 min locale (speaker), schermo spento.

## 12. UI ↔ servizio

```kotlin
val token = SessionToken(context, ComponentName(context, WearMediaService::class.java))
val future = MediaController.Builder(context, token).buildAsync()
future.addListener({ controller = future.get() }, ContextCompat.getMainExecutor(context))
// onStop
MediaController.releaseFuture(future)
```

- Connessione in `onStart`, rilascio in `onStop`: stesso ciclo del telefono, altrimenti il playback
  remoto si disallinea.
- `PlayerUiState` derivato dai callback del controller (`onEvents`, `onMediaMetadataChanged`,
  `onPlaybackStateChanged`), mai polling.
- I comandi passano da un `PlayerController` che incapsula il `MediaController`: la UI non vede
  `ExoPlayer` né `MediaSession`.

## 13. Sicurezza e privacy

- Nessuna credenziale, URL con `p/t/s` o token nei `MediaMetadata`, negli extra della sessione o
  nella notifica.
- `WearArtworkProvider`: `exported=false`, `grantUriPermissions=true`, path con `coverArtId`
  sanificato; nessun accesso a file arbitrari.
- I log del servizio non stampano URL completi (regola `AGENTS.MD` §8, valida anche in `:wear`).
- La notifica mostra titolo/artwork per scelta: è il comportamento atteso di un player.

## 14. Verifica

```bash
# sessione e comandi
adb shell dumpsys media_session | sed -n '/tempo/,+25p'
adb shell cmd notification list | grep -i tempo

# media button senza aprire l'app
adb shell input keyevent KEYCODE_MEDIA_PLAY_PAUSE
adb shell input keyevent KEYCODE_MEDIA_NEXT

# ripresa dopo morte del processo
adb shell am force-stop com.cappielloantonio.tempo.wear
adb shell input keyevent KEYCODE_MEDIA_PLAY_PAUSE
```

Checklist manuale:

- [ ] Play da UI → notifica con artwork, titolo e 3 azioni; pausa e next funzionano da notifica.
- [ ] Tasti delle cuffie BT: play/pause, next, previous; doppio tap come da OEM.
- [ ] Disconnessione BT in riproduzione → pausa; riconnessione → nessun autoplay.
- [ ] Chiamata in arrivo / assistente → pausa e ripresa corretta (audio focus).
- [ ] Schermo spento 30 min in streaming e 30 in locale: nessun taglio, consumo annotato.
- [ ] Swipe via dell'app dalla lista recente mentre suona → la musica continua.
- [ ] Pausa per 5 min → servizio fermo, notifica sparita; play dalle cuffie → riprende da lì.
- [ ] `force-stop` + play dalle cuffie → `onPlaybackResumption`, brano e posizione giusti.
- [ ] Riavvio del watch + play dalle cuffie → stessa cosa, senza aprire l'app.
- [ ] Icona ongoing sul quadrante con tap che apre il Player; sparisce a servizio fermo.
- [ ] Modalità aereo: brani locali senza errori; remoti con card e "Salta".
- [ ] ALAC: messaggio "Formato non supportato", nessun crash.

## 15. Rischi

- **Firma di `onPlaybackResumption`**: due o tre parametri a seconda della versione Media3; si
  verifica in Fase 0 sulla 1.5.1 fissata.
- **Ongoing activity automatica**: la documentazione la descrive per le app media, ma il
  comportamento va visto sul Pixel Watch; il fallback con provider custom è pronto (§8) e costa
  mezza giornata.
- **Foreground service**: avvio da background (tasto cuffie) può lanciare
  `ForegroundServiceStartNotAllowedException`; va gestito, non nascosto.
- **Permesso notifiche negato**: i controlli media possono restare raggiungibili lo stesso, ma non
  assumerlo; provare con permesso negato.
- **Batteria**: streaming + BT + schermo spento è il caso peggiore; senza misura non si dichiara
  "accettabile".
- **Nessun device qui**: tutto ciò che riguarda notifica, ongoing, tasti e consumo resta **non
  verificato** finché non si installa sul watch.

## 16. Riferimenti

- Background playback con `MediaSessionService` (incl. `onPlaybackResumption`):
  <https://developer.android.com/media/media3/session/background-playback>
- `MediaButtonReceiver`: <https://developer.android.com/reference/androidx/media3/session/MediaButtonReceiver>
- Notifiche media e ongoing activity su Wear:
  <https://developer.android.com/training/wearables/notifications/ongoing-activity>
- `MediaStyleNotificationHelper.MediaStyle`:
  <https://developer.android.com/reference/androidx/media3/session/MediaStyleNotificationHelper.MediaStyle>
- `ExoPlayer.setWakeMode`: <https://developer.android.com/reference/androidx/media3/exoplayer/ExoPlayer>
- Servizio del telefono come riferimento: `app/src/notquitemy/java/.../service/MediaService.kt`
- Design di coda e offline: [`../docs/WEAR-SCREENS.md`](../docs/WEAR-SCREENS.md) §8

## 17. Diario

**2026-11-30 — Implementato.**
- `WearPlaybackService` con `sessionActivity`, `MediaButtonReceiver` e `onPlaybackResumption` a
  **due parametri**: in Media3 1.5.1 la variante con `isForPlayback` non esiste (arriva dopo), il
  comportamento "riprendi e riproduci" è quindi l'unico disponibile.
- Stato in Room: `queue_item` (ordine + metadati), `playback_state` (indice, posizione, shuffle,
  repeat), `recent_play` (ascoltati di recente). Snapshot sul thread main, scrittura su IO con
  debounce 2 s, flush bloccante (timeout 3 s) in `onDestroy`.
- Notifica: provider **di default** di Media3 (canale e importanza li crea lui, LOW), niente channel
  custom e niente `OngoingActivity` costruita a mano: la UI resta una sola notifica media con
  artwork servito da `WearArtworkProvider` (`content://`, cache su disco, nessuna credenziale).
- Seek: barra a tap + pulsanti ±10 s (`seekTo`, non `seekBack/seekForward`, così gli incrementi non
  dipendono dalla sessione); shuffle e repeat con stato persistito.
- Scrobble: `submission=false` al cambio brano, `submission=true` a metà brano o 4 minuti, una sola
  volta; nessuna coda offline. "Ascoltati di recente" in Home (5 voci).
- Verifiche: `:wear:compileDebugKotlin` e `:wear:assembleDebug` verdi su host aarch64; checklist §14
  **non eseguita** (nessun device collegato in questa sessione).

**2026-11-30 — Piano proposto.**
- `MediaSessionService` (non `MediaLibraryService`): niente browse tree sul watch, UI via
  `MediaController` con lo stesso ciclo onStart/onStop del telefono.
- Ripresa con `MediaButtonReceiver` + `onPlaybackResumption` (firma a 3 parametri in Media3 1.5),
  stato da Room, coda ripristinata in pausa; autoplay solo su richiesta esplicita (tasto cuffie).
- Notifica default Media3 con 3 azioni e artwork via `content://`; ongoing activity lasciata al
  sistema, con fallback documentato.
- Stop del foreground service dopo 5 minuti di pausa, wake mode per sorgente, un solo retry sugli
  errori di rete.
- Nessuna build né prova su device: la checklist §16 di `WEAR-SCREENS.md` resta da eseguire.
