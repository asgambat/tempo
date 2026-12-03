package com.cappielloantonio.tempo.wear.playback

import android.content.Context
import android.media.AudioManager

/**
 * Volume multimediale del watch (`STREAM_MUSIC`), condiviso da Player e tile.
 *
 * Si usa `adjustStreamVolume` senza flag: nessuna UI di sistema da mostrare, nessun permesso.
 * Un passo per tap; il sistema applica i suoi limiti (0..max) e non solleva eccezioni se il volume
 * è già al massimo o al minimo.
 */
object MediaVolume {

    fun up(context: Context): Boolean = step(context, AudioManager.ADJUST_RAISE)

    fun down(context: Context): Boolean = step(context, AudioManager.ADJUST_LOWER)

    private fun step(context: Context, direction: Int): Boolean {
        val manager = context.applicationContext.getSystemService(AudioManager::class.java)
            ?: return false

        return runCatching {
            manager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
            true
        }.getOrDefault(false)
    }
}
