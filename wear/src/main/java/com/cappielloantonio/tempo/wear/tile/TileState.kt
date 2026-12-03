package com.cappielloantonio.tempo.wear.tile

import android.content.Context
import com.cappielloantonio.tempo.wear.container
import com.cappielloantonio.tempo.wear.download.DeviceConditions
import com.cappielloantonio.tempo.wear.playback.PlaybackSnapshotStore
import com.cappielloantonio.tempo.wear.playback.QueueTrack

/**
 * Stato mostrato dal tile (piano 016).
 *
 * Il tile non fa ping al server: decide lo stato da sessione, connettività, snapshot del player e
 * coda persistita. Se il processo è morto lo snapshot non c'è, quindi si ricade su [Idle] con
 * l'ultimo brano in pausa.
 */
sealed interface TileState {

    /** Player attivo (in riproduzione o in pausa) con un brano corrente. */
    data class NowPlaying(
        val track: QueueTrack,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val hasNext: Boolean,
        val hasPrevious: Boolean,
        /** Frazione 0..1 del brano, già avanzata dal momento dell'ultimo snapshot. */
        val progress: Float,
    ) : TileState

    /** Nessun player attivo: c'è solo l'ultima coda salvata, oppure niente. */
    data class Idle(val track: QueueTrack?) : TileState

    /** Server non raggiungibile: restano accessibili download e player. */
    data class Offline(val track: QueueTrack?) : TileState

    /** Nessuna sessione: il tap porta al wizard. */
    data object NotConfigured : TileState
}

/** Risolve [TileState] leggendo solo stato locale (nessuna chiamata di libreria). */
class TileStateResolver(private val context: Context) {

    suspend fun resolve(): TileState {
        val container = context.container()
        if (!container.isConfigured) return TileState.NotConfigured

        PlaybackSnapshotStore.current?.let { snapshot ->
            val track = snapshot.track ?: return@let
            return TileState.NowPlaying(
                track = track,
                isPlaying = snapshot.isPlaying,
                positionMs = snapshot.positionMs,
                durationMs = snapshot.durationMs,
                hasNext = snapshot.hasNext,
                hasPrevious = snapshot.hasPrevious,
                progress = progressOf(snapshot),
            )
        }

        val persisted = runCatching { container.playbackState.peek() }.getOrNull()
        val lastTrack = persisted?.let { it.tracks.getOrNull(it.index) }

        if (!DeviceConditions.isOnline(context)) return TileState.Offline(lastTrack)

        return TileState.Idle(lastTrack)
    }

    /**
     * Tra un push e l'altro il tile può essere richiesto dopo decine di secondi (freshness 60 s,
     * throttle 10 s): la posizione va avanzata con il tempo trascorso dallo snapshot, altrimenti
     * l'indicatore di progresso resterebbe fermo all'ultimo evento.
     */
    private fun progressOf(snapshot: PlaybackSnapshotStore.Snapshot): Float {
        val duration = snapshot.durationMs
        if (duration <= 0L) return 0f

        val elapsed = if (snapshot.isPlaying) {
            (System.currentTimeMillis() - snapshot.updatedAt).coerceAtLeast(0L)
        } else {
            0L
        }
        val position = snapshot.positionMs + elapsed
        return (position.toFloat() / duration).coerceIn(0f, 1f)
    }
}
