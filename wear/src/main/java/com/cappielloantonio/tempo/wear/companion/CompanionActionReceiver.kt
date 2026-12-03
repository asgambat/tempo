package com.cappielloantonio.tempo.wear.companion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Azioni della notifica di conferma: "Sostituisci" / "Ignora" (piano 014 §5). */
class CompanionActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val bridge = CompanionBridge(context)

        when (intent.action) {
            ACTION_APPLY -> bridge.applyPending()
            ACTION_IGNORE -> bridge.ignorePending()
        }
    }

    companion object {
        const val ACTION_APPLY = "com.cappielloantonio.tempo.wear.companion.APPLY"
        const val ACTION_IGNORE = "com.cappielloantonio.tempo.wear.companion.IGNORE"
    }
}
