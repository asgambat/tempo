package com.cappielloantonio.tempo.wear.playback

/**
 * Snapshot del player condiviso con il tile (piano 016).
 *
 * Vive nel processo dell'app: se il servizio non è mai partito, è stato fermato dopo l'inattività
 * o il processo è morto, `current` è `null` e il tile ricade sulla coda persistita in Room (mostrata
 * in pausa). Non contiene URL né credenziali.
 */
object PlaybackSnapshotStore {

    data class Snapshot(
        val track: QueueTrack?,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val hasNext: Boolean,
        val hasPrevious: Boolean,
        val updatedAt: Long,
    )

    @Volatile
    var current: Snapshot? = null
        private set

    fun publish(snapshot: Snapshot) {
        current = snapshot
    }

    fun clear() {
        current = null
    }
}
