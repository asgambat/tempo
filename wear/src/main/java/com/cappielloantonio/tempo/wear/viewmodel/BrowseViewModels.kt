package com.cappielloantonio.tempo.wear.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.AlbumWithSongsID3
import com.cappielloantonio.tempo.subsonic.models.ArtistWithAlbumsID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Directory
import com.cappielloantonio.tempo.subsonic.models.IndexID3
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.subsonic.models.PlaylistWithSongs
import com.cappielloantonio.tempo.subsonic.models.Starred2
import com.cappielloantonio.tempo.wear.AppContainer
import com.cappielloantonio.tempo.wear.data.AlbumSort
import com.cappielloantonio.tempo.wear.data.ErrorKind
import com.cappielloantonio.tempo.wear.data.ROOT_DIRECTORY_ID
import com.cappielloantonio.tempo.wear.data.SubsonicException
import com.cappielloantonio.tempo.wear.db.RecentPlayEntity
import com.cappielloantonio.tempo.wear.download.DownloadError
import com.cappielloantonio.tempo.wear.download.DownloadsUiState
import com.cappielloantonio.tempo.wear.local.LocalLibraryState
import com.cappielloantonio.tempo.wear.playback.PlayerUiState
import com.cappielloantonio.tempo.wear.playback.QueueTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun Throwable.toErrorKind(): ErrorKind = (this as? SubsonicException)?.kind ?: ErrorKind.UNKNOWN

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _recent = MutableStateFlow(Loadable<List<AlbumID3>>())
    val recent: StateFlow<Loadable<List<AlbumID3>>> = _recent.asStateFlow()

    /** "Ascoltati di recente" locali: restano disponibili anche offline. */
    private val _recentPlays = MutableStateFlow<List<RecentPlayEntity>>(emptyList())
    val recentPlays: StateFlow<List<RecentPlayEntity>> = _recentPlays.asStateFlow()

    val playerState: StateFlow<PlayerUiState> = container.playback.state

    /** `false` quando l'ultima chiamata al server è fallita per rete/TLS: si ripiega sul locale. */
    val serverReachable: StateFlow<Boolean> = container.music.reachable

    /** Album scaricati e file importati: l'unica roba che suona senza server. */
    val downloads: StateFlow<DownloadsUiState> = container.downloads.state
    val localLibrary: StateFlow<LocalLibraryState> = container.local.state

    init {
        loadRecent()
        refreshRecentPlays()
    }

    fun refreshRecentPlays() {
        viewModelScope.launch {
            _recentPlays.value = runCatching {
                container.database.recentDao().recent(HOME_RECENT_PLAYS)
            }.getOrDefault(emptyList())
        }
    }

    fun playRecentPlay(mediaId: String) {
        val items = _recentPlays.value
        val index = items.indexOfFirst { it.mediaId == mediaId }
        if (index < 0) return

        container.playback.playTracks(items.map(QueueTrack::from), index)
    }

    /** Ricarica download e importati: chiamato quando la Home ripiega sull'offline. */
    fun refreshOfflineContent() {
        container.downloads.refresh()
        container.local.refresh()
    }

    fun playDownloadedAlbum(albumId: String): Boolean {
        val tracks = container.downloads.tracks(albumId)
        if (tracks.isEmpty()) return false

        container.playback.playTracks(tracks, 0)
        return true
    }

    fun playLocalAlbum(album: String): Boolean {
        val tracks = container.local.tracks(album)
        if (tracks.isEmpty()) return false

        container.playback.playTracks(tracks, 0)
        return true
    }

    fun loadRecent(refresh: Boolean = false) {
        if (_recent.value.loading) return
        _recent.update { it.copy(loading = true, refreshing = it.data != null) }

        viewModelScope.launch {
            runCatching { container.music.albums(AlbumSort.RECENT, size = HOME_ALBUM_COUNT, refresh = refresh) }
                .onSuccess { albums -> _recent.value = Loadable(data = albums) }
                .onFailure { error ->
                    _recent.update { it.copy(loading = false, refreshing = false, error = error.toErrorKind()) }
                }
        }
    }

    private companion object {
        const val HOME_ALBUM_COUNT = 6
        const val HOME_RECENT_PLAYS = 5
    }
}

class ArtistsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<List<IndexID3>>())
    val state: StateFlow<Loadable<List<IndexID3>>> = _state.asStateFlow()

    init {
        load()
    }

    fun load(refresh: Boolean = false) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            runCatching { container.music.artists(refresh) }
                .onSuccess { groups -> _state.value = Loadable(data = groups) }
                .onFailure { error -> _state.update { it.copy(loading = false, error = error.toErrorKind()) } }
        }
    }
}

class AlbumsViewModel(private val container: AppContainer) : ViewModel() {

    data class UiState(
        val sort: AlbumSort = AlbumSort.RECENT,
        val albums: List<AlbumID3> = emptyList(),
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val error: ErrorKind? = null,
        val canLoadMore: Boolean = true,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun setSort(sort: AlbumSort) {
        if (_state.value.sort == sort) return
        _state.value = UiState(sort = sort, loading = true)
        load(force = true)
    }

    fun load(refresh: Boolean = false, force: Boolean = false) {
        if (_state.value.loading && !force) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            val sort = _state.value.sort
            runCatching { container.music.albums(sort, offset = 0, refresh = refresh) }
                .onSuccess { albums ->
                    _state.update {
                        it.copy(
                            albums = albums,
                            loading = false,
                            error = null,
                            canLoadMore = albums.size >= PAGE_SIZE,
                        )
                    }
                }
                .onFailure { error -> _state.update { it.copy(loading = false, error = error.toErrorKind()) } }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || !current.canLoadMore) return

        _state.update { it.copy(loadingMore = true) }

        viewModelScope.launch {
            runCatching { container.music.albums(current.sort, offset = current.albums.size) }
                .onSuccess { page ->
                    _state.update {
                        it.copy(
                            albums = it.albums + page,
                            loadingMore = false,
                            canLoadMore = page.size >= PAGE_SIZE,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(loadingMore = false, error = error.toErrorKind()) }
                }
        }
    }

    private companion object {
        const val PAGE_SIZE = 50
    }
}

class ArtistDetailViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<ArtistWithAlbumsID3>())
    val state: StateFlow<Loadable<ArtistWithAlbumsID3>> = _state.asStateFlow()

    fun load(artistId: String, refresh: Boolean = false) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            runCatching { container.music.artistAlbums(artistId, refresh) }
                .onSuccess { artist -> _state.value = Loadable(data = artist) }
                .onFailure { error -> _state.update { it.copy(loading = false, error = error.toErrorKind()) } }
        }
    }
}

class AlbumDetailViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<AlbumWithSongsID3>())
    val state: StateFlow<Loadable<AlbumWithSongsID3>> = _state.asStateFlow()

    /** Stato dei download: alimenta la chip Scarica/Rimuovi e il badge sui brani. */
    val downloads: StateFlow<DownloadsUiState> = container.downloads.state

    /** Esito dell'ultimo tentativo: senza questo la chip sembrava non fare nulla. */
    private val _downloadNotice = MutableStateFlow<DownloadError?>(null)
    val downloadNotice: StateFlow<DownloadError?> = _downloadNotice.asStateFlow()

    /** Album accodati in questa sessione: feedback immediato prima che il manager li elenchi. */
    private val _pendingDownloads = MutableStateFlow<Set<String>>(emptySet())
    val pendingDownloads: StateFlow<Set<String>> = _pendingDownloads.asStateFlow()

    fun load(albumId: String, refresh: Boolean = false) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            runCatching { container.music.album(albumId, refresh) }
                .onSuccess { album -> _state.value = Loadable(data = album) }
                .onFailure { error -> _state.update { it.copy(loading = false, error = error.toErrorKind()) } }
        }
    }

    fun play(album: AlbumWithSongsID3, index: Int) {
        val songs = album.songs.orEmpty()
        if (songs.isEmpty()) return
        container.playback.playQueue(songs, index)
    }

    fun download(album: AlbumWithSongsID3) {
        val error = container.downloads.downloadAlbum(album)
        _downloadNotice.value = error

        if (error == null) {
            album.id?.let { albumId -> _pendingDownloads.update { it + albumId } }
        }
    }

    /** "Scarica comunque": l'album bloccato dall'avviso su rete a consumo. */
    fun confirmMeteredDownload() {
        _downloadNotice.value = container.downloads.confirmMeteredDownload()
    }

    fun removeDownload(albumId: String) = container.downloads.removeAlbum(albumId)

    fun setPinned(albumId: String, pinned: Boolean) = container.downloads.setPinned(albumId, pinned)
}

class FoldersViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<Directory>())
    val state: StateFlow<Loadable<Directory>> = _state.asStateFlow()

    fun load(directoryId: String = ROOT_DIRECTORY_ID, refresh: Boolean = false) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            runCatching { container.music.directory(directoryId, refresh) }
                .onSuccess { directory -> _state.value = Loadable(data = directory) }
                .onFailure { error -> _state.update { it.copy(loading = false, error = error.toErrorKind()) } }
        }
    }

    fun play(children: List<Child>, index: Int) {
        val songs = children.filter { !it.isDir }
        if (songs.isEmpty()) return
        container.playback.playQueue(songs, index.coerceIn(0, songs.lastIndex))
    }
}

class PlaylistsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<List<Playlist>>())
    val state: StateFlow<Loadable<List<Playlist>>> = _state.asStateFlow()

    init {
        load()
    }

    fun load(refresh: Boolean = false) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            runCatching { container.music.playlists(refresh) }
                .onSuccess { playlists -> _state.value = Loadable(data = playlists) }
                .onFailure { error -> _state.update { it.copy(loading = false, error = error.toErrorKind()) } }
        }
    }
}

class PlaylistDetailViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<PlaylistWithSongs>())
    val state: StateFlow<Loadable<PlaylistWithSongs>> = _state.asStateFlow()

    fun load(playlistId: String, refresh: Boolean = false) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            runCatching { container.music.playlist(playlistId, refresh) }
                .onSuccess { playlist -> _state.value = Loadable(data = playlist) }
                .onFailure { error -> _state.update { it.copy(loading = false, error = error.toErrorKind()) } }
        }
    }

    fun play(playlist: PlaylistWithSongs, index: Int) {
        val songs = playlist.entries.orEmpty()
        if (songs.isEmpty()) return
        container.playback.playQueue(songs, index)
    }
}

class FavoritesViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(Loadable<Starred2>())
    val state: StateFlow<Loadable<Starred2>> = _state.asStateFlow()

    init {
        load()
    }

    fun load(refresh: Boolean = false) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }

        viewModelScope.launch {
            runCatching { container.music.favorites(refresh) }
                .onSuccess { starred -> _state.value = Loadable(data = starred) }
                .onFailure { error -> _state.update { it.copy(loading = false, error = error.toErrorKind()) } }
        }
    }

    fun play(songs: List<Child>, index: Int) {
        if (songs.isEmpty()) return
        container.playback.playQueue(songs, index)
    }
}
