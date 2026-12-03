package com.cappielloantonio.tempo.wear.playback

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.cappielloantonio.tempo.wear.MainActivity
import com.cappielloantonio.tempo.wear.WearApplication
import com.cappielloantonio.tempo.wear.download.WearDownloadUtil
import com.cappielloantonio.tempo.wear.tile.TileActions
import com.cappielloantonio.tempo.wear.tile.TileArtwork
import com.cappielloantonio.tempo.wear.tile.TileUpdater
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Servizio di riproduzione del watch.
 *
 * Niente `MediaLibraryService` né browse tree: la UI conosce già album e brani e parla con la
 * sessione tramite `MediaController`. La notifica è quella standard di Media3 (Wear crea da sola
 * l'ongoing activity dalla notifica media), con `sessionActivity` verso il Player.
 *
 * Ciclo: flush dello stato su transizione/pausa/stop, `stopSelf` dopo [IDLE_STOP_DELAY_MS] di pausa,
 * ripresa da processo morto via `MediaButtonReceiver` + `onPlaybackResumption`.
 */
@OptIn(UnstableApi::class)
class WearPlaybackService : MediaSessionService() {

    private val container by lazy { (application as WearApplication).container }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private var tickerJob: Job? = null
    private var idleStopJob: Job? = null

    override fun onCreate() {
        super.onCreate()

        val exoPlayer = ExoPlayer.Builder(this)
            // Prima il download (sola lettura), poi la cache di streaming, poi la rete: un brano
            // scaricato si riproduce anche in modalità aereo.
            .setMediaSourceFactory(WearDownloadUtil.mediaSourceFactory(this))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, BUFFER_FOR_PLAYBACK_MS, BUFFER_AFTER_REBUFFER_MS)
                    .build()
            )
            .build()

        player = exoPlayer
        exoPlayer.addListener(playerListener)

        session = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(openPlayerIntent())
            .setCallback(SessionCallback())
            .build()

        startTicker()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * Comandi del tile (piano 016, F2). Il trampolino li consegna come azioni del servizio; tutto
     * il resto (media button, avvio della sessione) continua a passare da [MediaSessionService].
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            TileActions.TOGGLE -> {
                togglePlayback()
                scheduleIdleStop()
                return START_NOT_STICKY
            }

            TileActions.NEXT -> {
                skipToNext()
                scheduleIdleStop()
                return START_NOT_STICKY
            }

            TileActions.PREVIOUS -> {
                skipToPrevious()
                scheduleIdleStop()
                return START_NOT_STICKY
            }

            TileActions.RESUME -> {
                resumeSavedQueue()
                scheduleIdleStop()
                return START_NOT_STICKY
            }
        }

        return super.onStartCommand(intent, flags, startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exoPlayer = player
        if (exoPlayer == null || !exoPlayer.isPlaying) {
            exoPlayer?.let { container.playbackState.saveNow(it) }
            stopSelf()
        }
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        idleStopJob?.cancel()

        player?.let { container.playbackState.saveBlocking(it) }

        // Il processo può restare vivo: senza servizio lo snapshot non è più vero, quindi il tile
        // deve ricadere subito sulla coda persistita (mostrata in pausa).
        PlaybackSnapshotStore.clear()
        TileUpdater.request(this, force = true)

        session?.release()
        session = null
        player?.release()
        player = null
        serviceScope.cancel()

        super.onDestroy()
    }

    private val playerListener = object : Player.Listener {

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val exoPlayer = player ?: return
            applyWakeMode(mediaItem)
            val track = container.resolver.toTrack(mediaItem)
            container.listeningEvents.onTrackStarted(track)
            container.downloads.markPlayed(mediaItem?.mediaId)
            container.downloads.evictIfNeeded(queueMediaIds(exoPlayer))
            container.playbackState.scheduleSave(exoPlayer)
            // Copertina in background: la richiesta del tile non fa mai rete. Al termine il
            // prefetch forza un aggiornamento del tile.
            track?.let { TileArtwork.prefetch(this@WearPlaybackService, it) }
            publishSnapshot(exoPlayer, force = true)
            cancelIdleStop()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val exoPlayer = player ?: return
            if (isPlaying) cancelIdleStop() else scheduleIdleStop()
            container.playbackState.scheduleSave(exoPlayer)
            publishSnapshot(exoPlayer, force = true)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val exoPlayer = player ?: return

            when (playbackState) {
                Player.STATE_ENDED -> {
                    container.playbackState.saveNow(exoPlayer)
                    publishSnapshot(exoPlayer, force = true)
                    scheduleIdleStop()
                }

                Player.STATE_READY -> {
                    container.playbackState.scheduleSave(exoPlayer)
                    publishSnapshot(exoPlayer, force = true)
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val exoPlayer = player ?: return
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) return
            container.playbackState.saveNow(exoPlayer)
            publishSnapshot(exoPlayer, force = true)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            player?.let { container.playbackState.saveNow(it) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            player?.let { container.playbackState.saveNow(it) }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            // Posizione e coda restano: la card di errore vive nella UI, la notifica va in pausa.
            Log.w(TAG, "Playback error ${error.errorCodeName}")
            player?.let {
                container.playbackState.saveNow(it)
                publishSnapshot(it, force = true)
            }
        }
    }

    /**
     * Salva la posizione ogni due secondi e controlla la soglia di scrobble. Gira solo quando il
     * player suona: nessun tick in pausa, nessuna scrittura a ogni frame.
     */
    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                delay(PROGRESS_TICK_MS)
                val exoPlayer = player ?: continue
                if (!exoPlayer.isPlaying) continue

                val duration = exoPlayer.duration
                container.listeningEvents.onProgress(
                    mediaId = exoPlayer.currentMediaItem?.mediaId,
                    positionMs = exoPlayer.currentPosition,
                    durationMs = if (duration == C.TIME_UNSET) 0L else duration,
                )
                container.playbackState.scheduleSave(exoPlayer)
                // Il tile riceve il progresso, ma la richiesta è limitata da TileUpdater.
                publishSnapshot(exoPlayer)
            }
        }
    }

    private fun scheduleIdleStop() {
        idleStopJob?.cancel()
        idleStopJob = serviceScope.launch {
            delay(IDLE_STOP_DELAY_MS)
            val exoPlayer = player ?: return@launch
            if (exoPlayer.isPlaying) return@launch
            container.playbackState.saveNow(exoPlayer)
            stopSelf()
        }
    }

    private fun cancelIdleStop() {
        idleStopJob?.cancel()
        idleStopJob = null
    }

    /** Play/pausa dal tile; con player vuoto equivale a "Riprendi". */
    private fun togglePlayback() {
        val exoPlayer = player ?: return
        if (exoPlayer.mediaItemCount == 0) {
            resumeSavedQueue()
            return
        }

        when {
            exoPlayer.playbackState == Player.STATE_ENDED -> {
                exoPlayer.seekToDefaultPosition()
                exoPlayer.prepare()
                exoPlayer.play()
            }

            exoPlayer.playWhenReady -> exoPlayer.pause()

            else -> {
                if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
                exoPlayer.play()
            }
        }
    }

    /** Riprende subito la coda salvata: deroga concordata alla policy "niente autoplay". */
    private fun resumeSavedQueue() {
        val exoPlayer = player ?: return
        if (exoPlayer.mediaItemCount > 0) {
            if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
            exoPlayer.play()
            return
        }

        restoreSavedQueue { current -> current.play() }
    }

    private fun skipToNext() {
        val exoPlayer = player ?: return
        if (exoPlayer.mediaItemCount == 0) {
            restoreSavedQueue { current ->
                if (current.hasNextMediaItem()) current.seekToNextMediaItem()
                current.play()
            }
            return
        }

        if (exoPlayer.hasNextMediaItem()) exoPlayer.seekToNextMediaItem()
        if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
        exoPlayer.play()
    }

    private fun skipToPrevious() {
        val exoPlayer = player ?: return
        if (exoPlayer.mediaItemCount == 0) {
            restoreSavedQueue { current ->
                if (current.hasPreviousMediaItem()) current.seekToPreviousMediaItem()
                current.play()
            }
            return
        }

        if (exoPlayer.hasPreviousMediaItem()) exoPlayer.seekToPreviousMediaItem()
        if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
        exoPlayer.play()
    }

    /** Carica la coda persistita se il player è vuoto, poi esegue [onRestored] sul thread main. */
    private fun restoreSavedQueue(onRestored: (Player) -> Unit) {
        container.playbackState.restoreAsync { restored ->
            val current = player ?: return@restoreAsync
            if (restored == null) return@restoreAsync

            if (current.mediaItemCount == 0) {
                current.shuffleModeEnabled = restored.shuffle
                current.repeatMode = restored.repeatMode
                current.setMediaItems(restored.items, restored.index, restored.positionMs)
                current.prepare()
            }

            onRestored(current)
        }
    }

    /**
     * Pubblica lo stato del player per il tile (piano 016, F1). Senza brano corrente azzera lo
     * snapshot: il tile mostra la coda persistita in pausa. Lo snapshot non contiene URL.
     *
     * [force] salta il throttle di [TileUpdater]: va usato per i cambi di stato visibili (brano,
     * play/pausa, fine brano), non per il progresso del ticker. Senza, un `next` subito dopo una
     * pausa resterebbe invisibile per il limite di una richiesta ogni 10 secondi.
     */
    private fun publishSnapshot(exoPlayer: Player, force: Boolean = false) {
        val track = container.resolver.toTrack(exoPlayer.currentMediaItem)
        if (track == null) {
            PlaybackSnapshotStore.clear()
            TileUpdater.request(this, force = true)
            return
        }

        val duration = exoPlayer.duration
        PlaybackSnapshotStore.publish(
            PlaybackSnapshotStore.Snapshot(
                track = track,
                isPlaying = exoPlayer.isPlaying,
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                durationMs = if (duration == C.TIME_UNSET) track.durationMs else duration,
                hasNext = exoPlayer.hasNextMediaItem(),
                hasPrevious = exoPlayer.hasPreviousMediaItem(),
                updatedAt = System.currentTimeMillis(),
            )
        )
        TileUpdater.request(this, force = force)
    }

    /** Brani in coda: sono protetti dallo sfratto LRU insieme all'album in riproduzione. */
    private fun queueMediaIds(exoPlayer: Player): Set<String> =
        (0 until exoPlayer.mediaItemCount)
            .mapNotNull { index -> exoPlayer.getMediaItemAt(index).mediaId.takeIf { it.isNotEmpty() } }
            .toSet()

    private fun applyWakeMode(mediaItem: MediaItem?) {
        val exoPlayer = player ?: return
        val remote = container.resolver.isRemote(mediaItem)
        exoPlayer.setWakeMode(if (remote) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
    }

    private fun openPlayerIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            // MainActivity è `singleTask`: con CLEAR_TOP l'istanza esistente riceve
            // `onNewIntent` (o viene ricreata da zero, mai da uno stato parziale).
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
        }

        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private inner class SessionCallback : MediaSession.Callback {

        @OptIn(UnstableApi::class)
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()

            container.playbackState.restoreAsync { restored ->
                val exoPlayer = player
                if (restored != null && exoPlayer != null) {
                    // Shuffle e repeat vanno impostati prima di completare il future.
                    exoPlayer.shuffleModeEnabled = restored.shuffle
                    exoPlayer.repeatMode = restored.repeatMode
                }

                future.set(
                    if (restored == null) {
                        MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
                    } else {
                        MediaSession.MediaItemsWithStartPosition(
                            restored.items,
                            restored.index,
                            restored.positionMs,
                        )
                    }
                )
            }

            return future
        }
    }

    private companion object {
        const val TAG = "WearPlaybackService"

        const val PROGRESS_TICK_MS = 1_000L
        const val IDLE_STOP_DELAY_MS = 5 * 60 * 1000L

        const val MIN_BUFFER_MS = 30_000
        const val MAX_BUFFER_MS = 60_000
        const val BUFFER_FOR_PLAYBACK_MS = 1_500
        const val BUFFER_AFTER_REBUFFER_MS = 3_000
    }
}
