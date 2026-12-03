package com.cappielloantonio.tempo.wear.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import com.cappielloantonio.tempo.wear.AppContainer
import com.cappielloantonio.tempo.wear.download.DownloadsUiState
import com.cappielloantonio.tempo.wear.local.LocalLibraryState
import kotlinx.coroutines.flow.StateFlow

class DownloadsViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<DownloadsUiState> = container.downloads.state

    /** File importati (`adb`/SAF): sezione "Importati" della stessa schermata. */
    val local: StateFlow<LocalLibraryState> = container.local.state

    fun refresh() = container.downloads.refresh()

    fun clearNotice() = container.downloads.clearNotice()

    fun playAlbum(albumId: String): Boolean {
        val tracks = container.downloads.tracks(albumId)
        if (tracks.isEmpty()) return false

        container.playback.playTracks(tracks, 0)
        return true
    }

    fun removeAlbum(albumId: String) = container.downloads.removeAlbum(albumId)

    fun removeAll() = container.downloads.removeAll()

    fun togglePause() {
        if (container.downloads.state.value.activePaused) {
            container.downloads.resumeAll()
        } else {
            container.downloads.pauseAll()
        }
    }

    fun refreshLocal() = container.local.refresh()

    /** Conferma del download grande su rete a consumo (avviso sopra i 200 MB). */
    fun confirmMeteredDownload() = container.downloads.confirmMeteredDownload()

    fun importFromAdb() = container.local.importFromAdb()

    fun importUris(uris: List<Uri>) = container.local.importUris(uris)

    fun clearImportSummary() = container.local.clearSummary()

    fun playLocalAlbum(album: String): Boolean {
        val tracks = container.local.tracks(album)
        if (tracks.isEmpty()) return false

        container.playback.playTracks(tracks, 0)
        return true
    }

    fun removeLocalAlbum(album: String) = container.local.removeAlbum(album)

    fun removeAllImports() = container.local.removeAllImports()
}
