package com.cappielloantonio.tempo.wear.data

import android.content.Context

/**
 * Preferenze del watch, separate dalla sessione (`SessionStore`).
 *
 * Contengono solo lo stato dei download: il tetto di spazio (2/4/6/8 GB, piano 010 Q3), i pin che
 * impediscono lo sfratto e l'ultimo ascolto per album usato dalla LRU. Niente credenziali qui.
 */
class WearPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var downloadLimitGb: Int
        get() = prefs.getInt(KEY_DOWNLOAD_LIMIT_GB, DEFAULT_LIMIT_GB)
        set(value) {
            prefs.edit().putInt(KEY_DOWNLOAD_LIMIT_GB, value).apply()
        }

    val downloadLimitBytes: Long
        get() = downloadLimitGb * GB

    var autoEvict: Boolean
        get() = prefs.getBoolean(KEY_AUTO_EVICT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_EVICT, value).apply()
        }

    /** Con il watch su LTE i download non partono: impostazione utente, default aperto a tutto. */
    var wifiOnly: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, false)
        set(value) {
            prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply()
        }

    fun isPinned(albumId: String): Boolean =
        prefs.getStringSet(KEY_PINNED, emptySet()).orEmpty().contains(albumId)

    fun setPinned(albumId: String, pinned: Boolean) {
        val current = prefs.getStringSet(KEY_PINNED, emptySet()).orEmpty().toMutableSet()
        if (pinned) current.add(albumId) else current.remove(albumId)
        prefs.edit().putStringSet(KEY_PINNED, current).apply()
    }

    fun lastUsed(albumId: String): Long? =
        prefs.getLong(KEY_LAST_USED_PREFIX + albumId, 0L).takeIf { it > 0L }

    fun setLastUsed(albumId: String, timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_USED_PREFIX + albumId, timestamp).apply()
    }

    fun clearLastUsed(albumId: String) {
        prefs.edit().remove(KEY_LAST_USED_PREFIX + albumId).apply()
    }

    fun clearDownloadState() {
        val editor = prefs.edit().remove(KEY_PINNED)
        prefs.all.keys
            .filter { it.startsWith(KEY_LAST_USED_PREFIX) }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    companion object {
        const val DEFAULT_LIMIT_GB = 8
        val LIMIT_OPTIONS = intArrayOf(2, 4, 6, 8)
        val GB = 1024L * 1024L * 1024L
        val DEFAULT_LIMIT_BYTES = DEFAULT_LIMIT_GB * GB

        private const val NAME = "wear_preferences"
        private const val KEY_DOWNLOAD_LIMIT_GB = "download_limit_gb"
        private const val KEY_AUTO_EVICT = "download_auto_evict"
        private const val KEY_WIFI_ONLY = "download_wifi_only"
        private const val KEY_PINNED = "download_pinned_albums"
        private const val KEY_LAST_USED_PREFIX = "download_last_used_"
    }
}
