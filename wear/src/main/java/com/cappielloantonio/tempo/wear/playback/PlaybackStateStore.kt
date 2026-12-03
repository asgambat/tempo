package com.cappielloantonio.tempo.wear.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.cappielloantonio.tempo.wear.db.PlaybackStateEntity
import com.cappielloantonio.tempo.wear.db.QueueItemEntity
import com.cappielloantonio.tempo.wear.db.WearDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Persistenza di coda, indice, posizione, shuffle e repeat.
 *
 * Regola di threading: i getter di `Player`/`ExoPlayer` si leggono **solo sul thread main**, il
 * salvataggio su Room avviene su IO. Per questo si salva uno snapshot preso sul main e non il
 * `Player` stesso (Media3 lancia `Player is accessed on the wrong thread` altrimenti).
 */
class PlaybackStateStore(
    private val database: WearDatabase,
    private val resolver: QueueItemResolver,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var saveJob: Job? = null

    data class Snapshot(
        val tracks: List<QueueTrack>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean,
        val repeatMode: Int,
    )

    data class RestoredQueue(
        val items: List<MediaItem>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean,
        val repeatMode: Int,
    )

    /**
     * Coda persistita per il tile: nessun [MediaItem] e nessun URL di streaming, quindi è una
     * lettura leggera che non risolve la sorgente e non tocca la rete.
     */
    data class PersistedPlayback(
        val tracks: List<QueueTrack>,
        val index: Int,
        val positionMs: Long,
    )

    /** Deve essere chiamato sul thread main. */
    fun snapshot(player: Player): Snapshot {
        val tracks = (0 until player.mediaItemCount).mapNotNull { position ->
            resolver.toTrack(player.getMediaItemAt(position))
        }

        return Snapshot(
            tracks = tracks,
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
    }

    /**
     * Scrittura differita: se un salvataggio è già in coda non ne aggiunge un altro, così il ticker
     * del player può chiamarla ogni secondo e Room riceve una scrittura ogni [SAVE_DEBOUNCE_MS].
     */
    fun scheduleSave(player: Player, debounceMs: Long = SAVE_DEBOUNCE_MS) {
        if (saveJob?.isActive == true) return
        val pending = snapshot(player)

        saveJob = scope.launch {
            delay(debounceMs)
            withContext(Dispatchers.IO) { persist(pending) }
        }
    }

    /** Salvataggio immediato (pausa, fine brano, stop del servizio). */
    fun saveNow(player: Player) {
        saveJob?.cancel()
        val pending = snapshot(player)

        saveJob = scope.launch {
            withContext(Dispatchers.IO) { persist(pending) }
        }
    }

    /** Flush finale in `onDestroy`: il processo può morire subito dopo, quindi si attende. */
    fun saveBlocking(player: Player) {
        saveJob?.cancel()
        val pending = snapshot(player)

        runBlocking {
            withTimeoutOrNull(BLOCKING_TIMEOUT_MS) {
                withContext(Dispatchers.IO) { persist(pending) }
            }
        }
    }

    fun clear() {
        saveJob?.cancel()
        scope.launch { withContext(Dispatchers.IO) { clearPersisted() } }
    }

    suspend fun restore(): RestoredQueue? {
        val entities = database.queueDao().items()
        if (entities.isEmpty()) return null

        val items = entities.map { entity -> resolver.toMediaItem(entity) ?: return null }
        if (items.isEmpty()) return null

        val state = database.playbackStateDao().state()
        val index = (state?.itemIndex ?: 0).coerceIn(0, items.lastIndex)

        return RestoredQueue(
            items = items,
            index = index,
            positionMs = state?.positionMs ?: 0L,
            shuffle = state?.shuffle ?: false,
            repeatMode = state?.repeatMode ?: Player.REPEAT_MODE_OFF,
        )
    }

    fun restoreAsync(onResult: (RestoredQueue?) -> Unit) {
        scope.launch {
            val restored = runCatching { restore() }.getOrNull()
            onResult(restored)
        }
    }

    /**
     * Stato salvato senza costruire i [MediaItem] (piano 016, F1): il tile mostra l'ultimo brano
     * anche quando il servizio non è attivo, senza risolvere URL né fare rete.
     */
    suspend fun peek(): PersistedPlayback? = withContext(Dispatchers.IO) {
        val entities = database.queueDao().items()
        if (entities.isEmpty()) return@withContext null

        val tracks = entities.map { QueueTrack.from(it) }
        val state = database.playbackStateDao().state()

        PersistedPlayback(
            tracks = tracks,
            index = (state?.itemIndex ?: 0).coerceIn(0, tracks.lastIndex),
            positionMs = state?.positionMs ?: 0L,
        )
    }

    private suspend fun persist(snapshot: Snapshot) {
        // Coda vuota: non si cancella lo stato salvato. È il caso del servizio appena creato, prima
        // che la UI ripristini la coda; sovrascriverlo perderebbe la ripresa.
        if (snapshot.tracks.isEmpty()) return

        database.queueDao().replace(
            snapshot.tracks.mapIndexed { position, track ->
                QueueItemEntity(
                    position = position,
                    mediaId = track.mediaId,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    coverArtId = track.coverArtId,
                    durationMs = track.durationMs,
                    localPath = track.localPath,
                    localArtworkPath = track.localArtworkPath,
                )
            }
        )

        database.playbackStateDao().save(
            PlaybackStateEntity(
                mediaId = snapshot.tracks.getOrNull(snapshot.index)?.mediaId,
                itemIndex = snapshot.index,
                positionMs = snapshot.positionMs,
                shuffle = snapshot.shuffle,
                repeatMode = snapshot.repeatMode,
            )
        )
    }

    private suspend fun clearPersisted() {
        database.queueDao().clear()
    }

    fun hasPendingSave(): Boolean = saveJob?.isActive == true

    private companion object {
        const val SAVE_DEBOUNCE_MS = 2_000L
        const val BLOCKING_TIMEOUT_MS = 3_000L
    }
}
