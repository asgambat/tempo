package com.cappielloantonio.tempo.subsonic

import android.content.Context
import android.content.pm.ApplicationInfo
import java.io.File

/**
 * Configurazione che il client Subsonic non può ricavare da solo.
 * Va inizializzata una volta dall'Application ospite (`App.onCreate` in `:app`).
 */
object SubsonicEnvironment {
    @Volatile
    private var context: Context? = null

    @Volatile
    var cacheDir: File? = null
        private set

    @JvmStatic
    fun init(applicationContext: Context) {
        val appContext = applicationContext.applicationContext
        context = appContext
        cacheDir = appContext.cacheDir
    }

    @JvmStatic
    fun getApplicationContext(): Context? = context

    /** Livello BODY del logging solo nelle build debuggabili (le URL contengono p/t/s). */
    val debuggable: Boolean
        get() {
            val appInfo = context?.applicationInfo ?: return false
            return appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        }
}
