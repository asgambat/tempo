package com.cappielloantonio.tempo.wear.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Uscita audio Bluetooth collegata (cuffie/auricolari A2DP, SCO o LE Audio).
 *
 * Serve alla sola UI: il routing resta al sistema (`MediaSession` + audio focus), quindi qui non si
 * tocca né `setPreferredDevice` né `startBluetoothSco`.
 *
 * `AudioManager.getDevices` espone tipo e connessione di ogni uscita **senza permessi**, quindi
 * l'indicatore "cuffie collegate" funziona sempre. Il **nome** dell'uscita invece richiede
 * `BLUETOOTH_CONNECT` (Android 12+): senza permesso resta `null` e la UI mostra l'etichetta
 * generica. Il nome non viene mai loggato.
 */
class AudioRouteMonitor(context: Context) {

    private val appContext = context.applicationContext

    private val audioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _bluetoothOutput = MutableStateFlow(false)
    val bluetoothOutput: StateFlow<Boolean> = _bluetoothOutput.asStateFlow()

    private val _bluetoothName = MutableStateFlow<String?>(null)
    val bluetoothName: StateFlow<String?> = _bluetoothName.asStateFlow()

    private var registered = false

    /** La richiesta di permesso parte una volta sola per processo, non a ogni visita del Player. */
    private var permissionRequested = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    /** Chiamato in `MainActivity.onStart`: a UI chiusa non resta nessun listener registrato. */
    fun start() {
        if (registered) return
        registered = true
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        refresh()
    }

    fun stop() {
        if (!registered) return
        registered = false
        audioManager.unregisterAudioDeviceCallback(callback)
    }

    fun hasBluetoothPermission(): Boolean =
        appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    /** `true` se ha senso chiedere il permesso adesso: non ancora chiesto e non concesso. */
    fun shouldRequestNamePermission(): Boolean =
        !permissionRequested && !hasBluetoothPermission()

    fun markNamePermissionRequested() {
        permissionRequested = true
    }

    /** Rilegge le uscite: anche dopo la risposta alla richiesta di permesso, per ottenere il nome. */
    fun refresh() {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type in BLUETOOTH_OUTPUT_TYPES }

        _bluetoothOutput.value = devices.isNotEmpty()
        // Preferisce l'uscita musicale (A2DP/LE Audio) al profilo telefono, quando entrambe ci sono.
        val preferred = devices.firstOrNull { it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            ?: devices.firstOrNull()
        _bluetoothName.value = preferred?.let(::nameOf)
    }

    private fun nameOf(device: AudioDeviceInfo): String? {
        if (!hasBluetoothPermission()) return null

        return runCatching { device.productName?.toString()?.trim() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    private companion object {
        /** Cuffie e speaker Bluetooth, inclusi gli auricolari LE Audio (API 31+, `minSdk 34`). */
        val BLUETOOTH_OUTPUT_TYPES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
        )
    }
}
