package com.cappielloantonio.tempo.wear.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.SearchResult3
import com.cappielloantonio.tempo.wear.AppContainer
import com.cappielloantonio.tempo.wear.data.ErrorKind
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val results: SearchResult3? = null,
    val loading: Boolean = false,
    val error: ErrorKind? = null,
    val recent: List<String> = emptyList(),
    // Cambia a ogni riproduzione avviata dalla voce: la schermata apre il Player una sola volta.
    val playToken: Long = 0L,
)

class SearchViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState(recent = container.sessionStore.recentSearches()))
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChange(query: String) {
        searchJob?.cancel()
        _state.update {
            it.copy(
                query = query,
                error = null,
                results = if (query.isBlank()) null else it.results,
            )
        }

        if (query.trim().length < MIN_QUERY_LENGTH) return

        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MILLIS)
            performSearch(query.trim())
        }
    }

    fun submit() {
        val query = _state.value.query.trim()
        if (query.length < MIN_QUERY_LENGTH) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { performSearch(query) }
    }

    fun useRecent(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch { performSearch(query) }
    }

    /** Ricerca vocale: oltre a cercare, avvia subito il primo brano trovato. */
    fun voiceSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < MIN_QUERY_LENGTH) return
        _state.update { it.copy(query = trimmed, error = null) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch { performSearch(trimmed, autoPlay = true) }
    }

    /** Azzera il token dopo che la schermata ha aperto il Player: al ritorno non si riapre. */
    fun consumePlayToken() {
        _state.update { if (it.playToken > 0L) it.copy(playToken = 0L) else it }
    }

    fun clear() {
        searchJob?.cancel()
        _state.update { it.copy(query = "", results = null, error = null, loading = false) }
    }

    fun clearRecent() {
        container.sessionStore.clearRecentSearches()
        _state.update { it.copy(recent = emptyList()) }
    }

    fun play(songs: List<Child>, index: Int) {
        if (songs.isEmpty()) return
        container.playback.playQueue(songs, index)
    }

    private suspend fun performSearch(query: String, autoPlay: Boolean = false) {
        _state.update { it.copy(loading = true, error = null) }

        runCatching { container.music.search(query) }
            .onSuccess { result ->
                // Una risposta lenta non deve sovrascrivere una ricerca più recente.
                if (_state.value.query.trim() == query) {
                    container.sessionStore.addRecentSearch(query)
                    val songs = result.songs.orEmpty()

                    if (autoPlay && songs.isNotEmpty()) {
                        container.playback.playQueue(songs, 0)
                    }

                    _state.update {
                        it.copy(
                            results = result,
                            loading = false,
                            error = null,
                            recent = container.sessionStore.recentSearches(),
                            playToken = if (autoPlay && songs.isNotEmpty()) it.playToken + 1 else it.playToken,
                        )
                    }
                }
            }
            .onFailure { error ->
                _state.update { it.copy(loading = false, error = error.toErrorKind()) }
            }
    }

    private companion object {
        const val MIN_QUERY_LENGTH = 2
        const val DEBOUNCE_MILLIS = 400L
    }
}
