package com.cappielloantonio.tempo.wear.tile

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.cappielloantonio.tempo.wear.playback.WearPlaybackService

/**
 * Trampolino invisibile per le azioni del tile.
 *
 * `ActionBuilders.launchAction` può avviare solo un'Activity, quindi play/pausa e prev/next
 * passano da qui. L'azione è validata contro [TileActions.ALLOWED] e inoltrata al
 * `WearPlaybackService`; l'activity termina subito e non mostra UI. Nessun extra oltre
 * all'azione: niente credenziali o dati utente.
 */
class TileActionActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val action = intent?.getStringExtra(TileActions.EXTRA_ACTION)
        if (action != null && action in TileActions.ALLOWED) {
            val serviceIntent = Intent(this, WearPlaybackService::class.java).setAction(action)
            runCatching { startService(serviceIntent) }
                .onFailure { Log.w(TAG, "Unable to forward tile action $action", it) }
        }

        finish()
    }

    private companion object {
        const val TAG = "TileActionActivity"
    }
}
