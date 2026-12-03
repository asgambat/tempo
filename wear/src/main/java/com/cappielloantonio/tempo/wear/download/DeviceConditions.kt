package com.cappielloantonio.tempo.wear.download

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager

/**
 * Stato del dispositivo per decidere se un download può partire (piano 010 Fase 4).
 *
 * Le letture sono sincrone e senza permessi speciali: `ACCESS_NETWORK_STATE` per la rete, il sticky
 * broadcast `ACTION_BATTERY_CHANGED` per la batteria (nessun receiver registrato a lungo termine,
 * quindi nessuna energia spesa in background).
 */
object DeviceConditions {

    fun isOnline(context: Context): Boolean {
        val capabilities = capabilities(context) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Rete a consumo (LTE del watch o hotspot): avviso sopra la soglia dei download grandi. */
    fun isMetered(context: Context): Boolean {
        val capabilities = capabilities(context) ?: return false
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun batteryLevel(context: Context): Int? {
        val status = batteryIntent(context) ?: return null
        val level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null

        return level * 100 / scale
    }

    fun isCharging(context: Context): Boolean {
        val status = batteryIntent(context) ?: return false
        val state = status.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return state == BatteryManager.BATTERY_STATUS_CHARGING || state == BatteryManager.BATTERY_STATUS_FULL
    }

    /** Sotto il 15% e non in carica i download si mettono in pausa, non si annullano. */
    fun shouldPauseForBattery(context: Context): Boolean =
        (batteryLevel(context) ?: 100) < LOW_BATTERY_PERCENT && !isCharging(context)

    private fun capabilities(context: Context): NetworkCapabilities? {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val network = manager.activeNetwork ?: return null
        return manager.getNetworkCapabilities(network)
    }

    private fun batteryIntent(context: Context): Intent? = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    private const val LOW_BATTERY_PERCENT = 15
}
