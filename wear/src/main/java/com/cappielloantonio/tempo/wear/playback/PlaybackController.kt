package com.cappielloantonio.tempo.wear.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.cappielloantonio.tempo.subsonic.models.Child
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Riga della coda: indice come chiave, `current` per il brano in riproduzione. */
data class QueueEntry(
    val index: Int,
    val title: String,
    val artist: String?,
    val current: Boolean,
)

/** Stato immutabile del player: è l'unica cosa che le schermate Compose osservano. */
data class PlayerUiState(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val coverUrl: String? = null,
    val mediaId: String? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val queueSize: Int = 0,
    val queue: List<QueueEntry> = emptyList(),
    val error: PlaybackFailure? = null,
)

/**
 * Ponte tra UI Compose e `WearPlaybackService`.
 *
 * Connesso in `MainActivity.onStart`, rilasciato in `onStop`: quando lo schermo si spegne il
 * servizio continua a suonare e la UI si riconnette al ritorno. Al primo collegamento, se il player
 * è vuoto, ripristina la coda salvata **in pausa** (mai autoplay all'apertura).
 */
class PlaybackController(
    context: Context,
    private val resolver: QueueItemResolver,
    private val store: PlaybackStateStore,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = kotlinx.coroutines.flow.MutableStateFlow(PlayerUiState())
    val state: kotlinx.coroutines.flow.StateFlow<PlayerUiState> = _state

    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var tickerJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }
    }

    fun connect() {
        if (future != null) return

        val token = SessionToken(appContext, ComponentName(appContext, WearPlaybackService::class.java))
        val pending = MediaController.Builder(appContext, token).buildAsync()
        future = pending

        pending.addListener({
            val connectedController = runCatching { pending.get() }.getOrNull()
            if (connectedController == null) {
                future = null
                return@addListener
            }
            controller = connectedController
            connectedController.addListener(listener)
            publish(connectedController)
            restoreIfEmpty(connectedController)
        }, ContextCompat.getMainExecutor(appContext))
    }

    fun release() {
        val pending = future ?: return
        stopTicker()
        controller?.removeListener(listener)
        MediaController.releaseFuture(pending)
        controller = null
        future = null
        _state.value = PlayerUiState()
    }

    fun playQueue(songs: List<Child>, startIndex: Int) {
        playTracks(songs.map(QueueTrack::from), startIndex)
    }

    fun playTracks(tracks: List<QueueTrack>, startIndex: Int) {
        val player = controller ?: return
        val items = tracks.mapNotNull(resolver::toMediaItem)
        if (items.isEmpty()) return

        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
        player.prepare()
        player.play()
    }

    fun togglePlayPause() {
        val player = controller ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.seekToPreviousMediaItem()
    }

    fun seekTo(positionMs: Long) {
        val player = controller ?: return
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        val target = if (duration != null) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        player.seekTo(target)
        publish(player)
    }

    fun seekBy(deltaMs: Long) {
        val player = controller ?: return
        seekTo(player.currentPosition + deltaMs)
    }

    fun seekToFraction(fraction: Float) {
        val player = controller ?: return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0L) return
        seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
    }

    fun toggleShuffle() {
        val player = controller ?: return
        player.shuffleModeEnabled = !player.shuffleModeEnabled
    }

    fun cycleRepeat() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun retry() {
        controller?.prepare()
    }

    /**
     * Riordino e rimozione passano dal `MediaController`, quindi dalla sessione: è il player del
     * servizio a cambiare coda (così notifica e ripresa restano allineate). La UI si aggiorna
     * tramite il listener, non con una copia locale.
     */
    fun moveQueueItem(from: Int, to: Int) {
        val player = controller ?: return
        if (from !in 0 until player.mediaItemCount) return
        if (to !in 0 until player.mediaItemCount) return
        if (from == to) return

        player.moveMediaItem(from, to)
    }

    fun removeQueueItem(index: Int) {
        val player = controller ?: return
        if (index !in 0 until player.mediaItemCount) return

        player.removeMediaItem(index)
    }

    /** Salto diretto a una riga della coda (tap sulla riga nella schermata Coda). */
    fun playQueueItem(index: Int) {
        val player = controller ?: return
        if (index !in 0 until player.mediaItemCount) return

        player.seekTo(index, 0L)
        player.play()
    }

    private fun restoreIfEmpty(player: MediaController) {
        if (player.mediaItemCount > 0) return

        store.restoreAsync { restored ->
            if (restored == null) return@restoreAsync
            val current = controller ?: return@restoreAsync
            if (current.mediaItemCount > 0) return@restoreAsync

            current.shuffleModeEnabled = restored.shuffle
            current.repeatMode = restored.repeatMode
            current.setMediaItems(restored.items, restored.index, restored.positionMs)
            current.prepare()
        }
    }

    private fun publish(player: Player) {
        val index = player.currentMediaItemIndex
        val item: MediaItem? =
            if (player.mediaItemCount > 0 && index in 0 until player.mediaItemCount) {
                player.getMediaItemAt(index)
            } else {
                null
            }

        val duration = player.duration

        _state.value = PlayerUiState(
            connected = true,
            isPlaying = player.isPlaying,
            title = item?.mediaMetadata?.title?.toString(),
            artist = item?.mediaMetadata?.artist?.toString(),
            album = item?.mediaMetadata?.albumTitle?.toString(),
            coverUrl = item?.mediaMetadata?.artworkUri?.toString(),
            mediaId = item?.mediaId,
            hasNext = player.hasNextMediaItem(),
            hasPrevious = player.hasPreviousMediaItem(),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = if (duration == C.TIME_UNSET) 0L else duration,
            buffering = player.playbackState == Player.STATE_BUFFERING,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            queueSize = player.mediaItemCount,
            queue = queueOf(player),
            error = player.playerError?.let(PlaybackErrorMapper::map),
        )

        if (player.isPlaying) startTicker() else stopTicker()
    }

    /** Coda per la schermata Coda: al massimo `PLAYABLE_MEDIA_LIMIT` elementi, come sul telefono. */
    private fun queueOf(player: Player): List<QueueEntry> {
        val currentIndex = player.currentMediaItemIndex

        return (0 until player.mediaItemCount).map { index ->
            val metadata = player.getMediaItemAt(index).mediaMetadata
            QueueEntry(
                index = index,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString(),
                current = index == currentIndex,
            )
        }
    }

    /** Aggiorna solo il progresso: un secondo di risoluzione basta per la barra della UI. */
    private fun publishPosition(player: Player) {
        val current = _state.value
        val duration = player.duration

        _state.value = current.copy(
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = if (duration == C.TIME_UNSET) current.durationMs else duration,
            buffering = player.playbackState == Player.STATE_BUFFERING,
        )
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return

        tickerJob = scope.launch {
            while (isActive) {
                delay(PROGRESS_TICK_MS)
                controller?.let { publishPosition(it) }
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private companion object {
        const val PROGRESS_TICK_MS = 1_000L
    }
}
