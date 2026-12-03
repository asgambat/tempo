package com.cappielloantonio.tempo.wear.tile

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import android.util.Log

/**
 * Push del tile sui cambi di connettività (piano 016, F4).
 *
 * Il tile decide "Offline" o meno leggendo `ConnectivityManager` **al momento della richiesta**.
 * Senza un push, un passaggio rete → aereo resterebbe invisibile finché il sistema non richiede il
 * tile (magari ore dopo). Il callback viene registrato una volta dal processo dell'app: non tiene
 * sveglio il dispositivo e non fa rete. Se il processo è morto nessuno aggiorna il tile, ma la
 * prossima richiesta rivaluta comunque la connettività e mostra lo stato corretto.
 */
object TileNetworkMonitor {

    @Volatile
    private var started = false

    private var lastRequestAt = 0L

    fun start(context: Context) {
        if (started) return

        val appContext = context.applicationContext
        val manager = appContext.getSystemService(ConnectivityManager::class.java)
        if (manager == null) {
            Log.w(TAG, "ConnectivityManager unavailable")
            return
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refresh(appContext)

            override fun onLost(network: Network) = refresh(appContext)
        }

        started = runCatching { manager.registerDefaultNetworkCallback(callback) }
            .onFailure { Log.w(TAG, "Unable to register network callback", it) }
            .isSuccess
    }

    /**
     * Rete che "sfarfalla" (Wi-Fi che cade e LTE che subentra) produce due callback ravvicinati:
     * si aggiorna al massimo una volta ogni [DEBOUNCE_MS] per non tempestare il launcher.
     */
    private fun refresh(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRequestAt < DEBOUNCE_MS) return

        lastRequestAt = now
        TileUpdater.request(context, force = true)
    }

    private const val TAG = "TileNetworkMonitor"
    private const val DEBOUNCE_MS = 5_000L
}
