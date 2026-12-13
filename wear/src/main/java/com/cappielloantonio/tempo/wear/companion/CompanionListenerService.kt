package com.cappielloantonio.tempo.wear.companion

import android.util.Log
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Ingresso del Data Layer (piano 014 §4): credenziali come messaggi, impostazioni e richieste di
 * download come data item. Se GMS non c'è il servizio non viene mai istanziato e l'app resta
 * pienamente utilizzabile.
 */
class CompanionListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bridge by lazy { CompanionBridge(this) }

    override fun onMessageReceived(event: MessageEvent) {
        Log.i(TAG, "Message received: ${event.path}")

        when (event.path) {
            CompanionPayloads.PATH_ACCOUNT -> bridge.handleAccount(event.data)
            CompanionPayloads.PATH_REVOKE -> bridge.revoke()
            // Il telefono chiede lo stato corrente: risposta diretta al nodo che l'ha chiesta.
            CompanionPayloads.PATH_STATUS -> bridge.publishStatus(event.sourceNodeId)
        }
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        try {
            for (event in dataEvents) {
                if (event.type != DataEvent.TYPE_CHANGED) continue

                val path = event.dataItem.uri.path ?: continue

                Log.i(TAG, "Data item received: $path")

                when {
                    path == CompanionPayloads.PATH_SETTINGS -> bridge.handleSettings(event.dataItem.data)
                    path.startsWith(CompanionPayloads.PATH_DOWNLOAD_PREFIX) -> {
                        val data = event.dataItem.data ?: continue
                        scope.launch { bridge.handleDownloads(data) }
                    }
                }
            }
        } finally {
            dataEvents.release()
        }
    }

    companion object {
        private const val TAG = "CompanionListener"
    }
}
