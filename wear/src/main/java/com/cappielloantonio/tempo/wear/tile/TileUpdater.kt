package com.cappielloantonio.tempo.wear.tile

import android.content.Context
import android.os.SystemClock
import androidx.wear.tiles.TileService

/**
 * Aggiornamenti push del tile (piano 016).
 *
 * Il sistema può limitare la frequenza delle richieste, quindi si aggiorna subito sugli eventi
 * importanti (`force`) e al massimo una volta ogni [MIN_INTERVAL_MS] per il resto (progresso).
 * Nessun polling: se non ci sono eventi non parte nessuna richiesta.
 */
object TileUpdater {

    @Volatile
    private var lastRequestAt = 0L

    fun request(context: Context, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastRequestAt < MIN_INTERVAL_MS) return

        lastRequestAt = now
        runCatching {
            TileService.getUpdater(context.applicationContext)
                .requestUpdate(TempoTileService::class.java)
        }
    }

    private const val MIN_INTERVAL_MS = 10_000L
}
