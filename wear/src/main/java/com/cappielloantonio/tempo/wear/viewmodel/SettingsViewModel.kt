package com.cappielloantonio.tempo.wear.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cappielloantonio.tempo.wear.AppContainer
import com.cappielloantonio.tempo.wear.companion.CompanionPayloads
import com.cappielloantonio.tempo.wear.data.ErrorKind
import com.cappielloantonio.tempo.wear.data.ServerInfo
import com.cappielloantonio.tempo.wear.data.SessionStore
import com.cappielloantonio.tempo.wear.data.WearPreferences
import com.cappielloantonio.tempo.wear.download.DownloadsUiState
import com.cappielloantonio.tempo.wear.playback.PlayerUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val session: SessionStore.Session? = null,
    val info: ServerInfo? = null,
    val checking: Boolean = false,
    val error: ErrorKind? = null,
    val wifiOnly: Boolean = false,
    val autoEvict: Boolean = true,
    /** Ultimo stato ricevuto dal telefono (`null` = companion mai usato). */
    val companion: CompanionPayloads.Status? = null,
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(
        SettingsUiState(
            session = container.sessionStore.session(),
            wifiOnly = container.preferences.wifiOnly,
            autoEvict = container.preferences.autoEvict,
            companion = container.companion.lastStatus(),
        )
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    /** Spazio occupato dai download, mostrato nella sezione Download delle impostazioni. */
    val downloads: StateFlow<DownloadsUiState> = container.downloads.state

    /** Cicla il tetto dei download (2 / 4 / 6 / 8 GB) e ricalcola lo spazio. */
    fun cycleDownloadLimit() {
        val options = WearPreferences.LIMIT_OPTIONS
        val index = options.indexOf(container.preferences.downloadLimitGb).coerceAtLeast(0)
        container.preferences.downloadLimitGb = options[(index + 1) % options.size]
        container.downloads.refresh()
    }

    fun ping() {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true, error = null) }

        viewModelScope.launch {
            runCatching { container.music.pingInfo() }
                .onSuccess { info -> _state.update { it.copy(checking = false, info = info) } }
                .onFailure { error ->
                    _state.update { it.copy(checking = false, info = null, error = error.toErrorKind()) }
                }
        }
    }

    /** "Solo Wi-Fi": con il watch su LTE i download non partono finché la rete è a consumo. */
    fun setWifiOnly(enabled: Boolean) {
        container.preferences.wifiOnly = enabled
        _state.update { it.copy(wifiOnly = enabled) }
    }

    /**
     * Stessa impostazione del telefono (categoria Wear OS): a tetto pieno il watch cancella gli
     * album ascoltati meno di recente. La modifica vale subito, anche senza companion.
     */
    fun setAutoEvict(enabled: Boolean) {
        container.preferences.autoEvict = enabled
        _state.update { it.copy(autoEvict = enabled) }
    }

    fun refreshCompanion() {
        _state.update { it.copy(companion = container.companion.lastStatus()) }
    }

    /** Cancella lo stato del companion sul watch; l'account del watch resta (piano 014 §5). */
    fun forgetCompanion() {
        container.companion.clearAll()
        _state.update { it.copy(companion = null) }
    }

    fun logout() {
        container.logout()
        _state.update { it.copy(session = null, info = null, error = null) }
    }
}

class PlayerViewModel(container: AppContainer) : ViewModel() {

    val state: StateFlow<PlayerUiState> = container.playback.state
    private val playback = container.playback

    fun togglePlayPause() = playback.togglePlayPause()
    fun next() = playback.next()
    fun previous() = playback.previous()
    fun seekBy(deltaMs: Long) = playback.seekBy(deltaMs)
    fun seekToFraction(fraction: Float) = playback.seekToFraction(fraction)
    fun toggleShuffle() = playback.toggleShuffle()
    fun cycleRepeat() = playback.cycleRepeat()
    fun retry() = playback.retry()
    fun moveQueueItem(from: Int, to: Int) = playback.moveQueueItem(from, to)
    fun removeQueueItem(index: Int) = playback.removeQueueItem(index)
    fun playQueueItem(index: Int) = playback.playQueueItem(index)
}
