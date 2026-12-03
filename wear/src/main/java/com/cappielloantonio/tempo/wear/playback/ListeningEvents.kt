package com.cappielloantonio.tempo.wear.playback

import android.util.Log
import com.cappielloantonio.tempo.subsonic.base.ApiResponse
import com.cappielloantonio.tempo.wear.AppContainer
import com.cappielloantonio.tempo.wear.db.RecentPlayEntity
import com.cappielloantonio.tempo.wear.db.RecentPlayDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

/**
 * Eventi di ascolto del watch: "ascoltati di recente" locali + scrobble Subsonic.
 *
 * - "recenti" sempre, anche offline: sono una tabella Room, non una chiamata di rete.
 * - `scrobble(submission=false)` all'avvio del brano, `submission=true` a metà brano o dopo 4
 *   minuti (stessa soglia del telefono), una sola volta per brano.
 * - Nessuna coda di eventi offline: un fallimento viene solo loggato, senza URL né credenziali.
 */
class ListeningEvents(
    private val container: AppContainer,
    private val recentDao: RecentPlayDao,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var currentMediaId: String? = null
    private var submitted = false

    fun onTrackStarted(track: QueueTrack?) {
        val mediaId = track?.mediaId
        if (mediaId == null) {
            reset()
            return
        }
        if (mediaId == currentMediaId) return

        currentMediaId = mediaId
        submitted = false

        scope.launch {
            runCatching {
                recentDao.save(
                    RecentPlayEntity(
                        mediaId = track.mediaId,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        coverArtId = track.coverArtId,
                        durationMs = track.durationMs,
                        playedAt = System.currentTimeMillis(),
                    )
                )
                recentDao.trim(RecentPlayEntity.RECENT_LIMIT)
            }.onFailure { error -> Log.w(TAG, "Unable to store recent play", error) }
        }

        sendScrobble(mediaId, submission = false)
    }

    fun onProgress(mediaId: String?, positionMs: Long, durationMs: Long) {
        if (mediaId == null || mediaId != currentMediaId || submitted) return
        if (durationMs <= 0L) return

        val threshold = minOf(durationMs / 2, MAX_SUBMIT_THRESHOLD_MS)
        if (positionMs >= threshold) {
            submitted = true
            sendScrobble(mediaId, submission = true)
        }
    }

    fun reset() {
        currentMediaId = null
        submitted = false
    }

    private fun sendScrobble(mediaId: String, submission: Boolean) {
        val client = container.subsonic.client() ?: return

        client.mediaAnnotationClient.scrobble(mediaId, submission).enqueue(
            object : Callback<ApiResponse> {
                override fun onResponse(call: Call<ApiResponse>, response: Response<ApiResponse>) {
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Scrobble rejected: HTTP ${response.code()}")
                    }
                }

                override fun onFailure(call: Call<ApiResponse>, throwable: Throwable) {
                    Log.w(TAG, "Scrobble failed", throwable)
                }
            }
        )
    }

    private companion object {
        const val TAG = "WearListeningEvents"
        const val MAX_SUBMIT_THRESHOLD_MS = 4 * 60 * 1000L
    }
}
