package com.cappielloantonio.tempo.wear

import android.app.Application
import android.content.Context
import android.util.Log
import com.cappielloantonio.tempo.subsonic.SubsonicEnvironment
import com.cappielloantonio.tempo.wear.companion.CompanionBridge
import com.cappielloantonio.tempo.wear.companion.CompanionStore
import com.cappielloantonio.tempo.wear.data.MusicRepository
import com.cappielloantonio.tempo.wear.data.SessionStore
import com.cappielloantonio.tempo.wear.data.WearPreferences
import com.cappielloantonio.tempo.wear.data.WearSubsonic
import com.cappielloantonio.tempo.wear.db.WearDatabase
import com.cappielloantonio.tempo.wear.download.DownloadRepository
import com.cappielloantonio.tempo.wear.local.LocalRepository
import com.cappielloantonio.tempo.wear.playback.AudioRouteMonitor
import com.cappielloantonio.tempo.wear.playback.ListeningEvents
import com.cappielloantonio.tempo.wear.playback.PlaybackController
import com.cappielloantonio.tempo.wear.playback.PlaybackSnapshotStore
import com.cappielloantonio.tempo.wear.playback.PlaybackStateStore
import com.cappielloantonio.tempo.wear.playback.QueueItemResolver
import com.cappielloantonio.tempo.wear.tile.TileArtwork
import com.cappielloantonio.tempo.wear.tile.TileNetworkMonitor
import com.cappielloantonio.tempo.wear.tile.TileUpdater

class WearApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        SubsonicEnvironment.init(this)
        container = AppContainer(this)
        // Import locali: sweep di tmp e righe orfane, poi caricamento dell'elenco (su IO).
        container.local.start()
        // Il tile deve reagire a "aereo" / rete che torna senza aspettare una richiesta del sistema.
        TileNetworkMonitor.start(this)

        // Prova di vita del companion: lo stato viene riscritto a ogni avvio, così il telefono sa
        // che il canale funziona anche senza inviare nulla. Fuori dal thread principale e senza
        // GMS la scrittura fallisce in silenzio: nessuna attesa all'avvio.
        Thread {
            runCatching { CompanionBridge(this).publishStatus() }
                .onFailure { Log.i(TAG, "Companion status not published", it) }
        }.start()
    }

    companion object {
        private const val TAG = "WearApplication"
    }
}

/** Service locator esplicito: niente framework DI, come il resto del progetto. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val sessionStore = SessionStore(appContext)
    val companion = CompanionStore(appContext)
    val preferences = WearPreferences(appContext)
    val database = WearDatabase.get(appContext)
    val subsonic = WearSubsonic(sessionStore)

    /** Include la cache su disco della libreria remota (artisti, album, dettaglio). */
    val music = MusicRepository(subsonic, database)

    /** Download offline (Media3) e spazio occupato: vive anche senza sessione valida. */
    val downloads = DownloadRepository(appContext, subsonic, preferences)

    val local = LocalRepository(appContext, database)
    val resolver = QueueItemResolver(subsonic, appContext.packageName)
    val playbackState = PlaybackStateStore(database, resolver)
    val listeningEvents = ListeningEvents(this, database.recentDao())
    val playback = PlaybackController(appContext, resolver, playbackState)

    /** Uscita Bluetooth collegata: solo per l'indicatore nel Player, nessun routing. */
    val audioRoutes = AudioRouteMonitor(appContext)

    val isConfigured: Boolean
        get() = sessionStore.session() != null

    /**
     * La sessione è cambiata (login dal wizard o account arrivato dal telefono): il tile deve
     * passare subito da "Configura" allo stato reale, senza aspettare una richiesta del launcher.
     */
    fun refreshSession() {
        subsonic.refresh()
        music.clearCaches()
        TileUpdater.request(appContext, force = true)
    }

    fun logout() {
        playback.release()
        music.clearPersistedCaches()
        sessionStore.clear()
        subsonic.refresh()
        music.clearCaches()
        TileArtwork.clear(appContext)
        // Lo snapshot è di un'altra sessione: va azzerato prima del push, altrimenti il tile
        // resterebbe con l'ultimo brano invece di tornare a "Configura".
        PlaybackSnapshotStore.clear()
        TileUpdater.request(appContext, force = true)
        listeningEvents.reset()
    }
}

fun Context.container(): AppContainer =
    (applicationContext as WearApplication).container
