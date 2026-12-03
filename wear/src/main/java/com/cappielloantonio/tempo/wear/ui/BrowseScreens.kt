package com.cappielloantonio.tempo.wear.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.PlaylistWithSongs
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.download.DownloadError
import com.cappielloantonio.tempo.wear.container
import com.cappielloantonio.tempo.wear.data.AlbumSort
import com.cappielloantonio.tempo.wear.viewmodel.AlbumDetailViewModel
import com.cappielloantonio.tempo.wear.viewmodel.AlbumsViewModel
import com.cappielloantonio.tempo.wear.viewmodel.ArtistDetailViewModel
import com.cappielloantonio.tempo.wear.viewmodel.ArtistsViewModel
import com.cappielloantonio.tempo.wear.viewmodel.FavoritesViewModel
import com.cappielloantonio.tempo.wear.viewmodel.FoldersViewModel
import com.cappielloantonio.tempo.wear.viewmodel.HomeViewModel
import com.cappielloantonio.tempo.wear.viewmodel.PlaylistDetailViewModel
import com.cappielloantonio.tempo.wear.viewmodel.PlaylistsViewModel
import com.cappielloantonio.tempo.wear.viewmodel.WearViewModelFactory
import java.util.Calendar

@Composable
private fun coverUrl(coverArtId: String?): String? =
    LocalContext.current.container().subsonic.coverUrl(coverArtId, size = 200)

private fun albumSubtitle(album: AlbumID3): String =
    listOfNotNull(album.artist, album.year.takeIf { it > 0 }?.toString()).joinToString(" · ")

private fun trackSubtitle(child: Child): String? =
    child.artist ?: child.album

private fun durationLabel(seconds: Int?): String {
    val total = seconds ?: return ""
    val minutes = total / 60
    val secs = total % 60
    return "%d:%02d".format(minutes, secs)
}

@Composable
fun HomeScreen(
    factory: WearViewModelFactory,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenAlbum: (String) -> Unit,
) {
    val viewModel: HomeViewModel = viewModel(factory = factory)
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
    val player by viewModel.playerState.collectAsStateWithLifecycle()
    val reachable by viewModel.serverReachable.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val localLibrary by viewModel.localLibrary.collectAsStateWithLifecycle()

    // Server irraggiungibile: la Home ripiega su download e file importati. Per riempire quelle
    // liste serve un giro di refresh, che senza rete non costa nulla (legge solo stato locale).
    val offline = !reachable

    LaunchedEffect(Unit) { viewModel.refreshRecentPlays() }
    LaunchedEffect(offline) { if (offline) viewModel.refreshOfflineContent() }

    WearList {
        item {
            Text(
                text = greeting(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        if (player.title != null) {
            item {
                Card(onClick = onOpenPlayer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(url = player.coverUrl, size = 36.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.home_resume),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = player.title.orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = player.artist.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        if (recentPlays.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.home_recent_plays)) }

            items(recentPlays, key = { "recent-${it.mediaId}" }) { play ->
                TrackRow(
                    title = play.title ?: play.mediaId,
                    subtitle = play.artist.orEmpty(),
                    isPlaying = play.mediaId == player.mediaId,
                    onClick = {
                        viewModel.playRecentPlay(play.mediaId)
                        onOpenPlayer()
                    },
                )
            }
        }

        item { SectionHeader(stringResource(R.string.home_recent)) }

        // Con la cache su disco "recenti" resta popolato anche senza server: la card avvisa solo che
        // i dati possono essere vecchi e offre un riprova esplicito.
        if (offline) item { OfflineCard(onRetry = { viewModel.loadRecent(refresh = true) }) }

        when {
            recent.data != null -> items(recent.data.orEmpty(), key = { it.id ?: it.name.orEmpty() }) { album ->
                AlbumRow(
                    coverUrl = coverUrl(album.coverArtId),
                    title = album.name.orEmpty(),
                    subtitle = albumSubtitle(album),
                    onClick = { album.id?.let(onOpenAlbum) },
                )
            }

            recent.loading -> item { LoadingRows() }
            offline -> Unit
            else -> item {
                ErrorCard(error = recent.error, onRetry = { viewModel.loadRecent(refresh = true) })
            }
        }

        if (offline) {
            val localAlbums = localLibrary.files.groupBy { it.album }.entries.toList()

            if (downloads.albums.isNotEmpty() || localAlbums.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.offline_title)) }
            }

            items(downloads.albums, key = { "offline-download-${it.albumId}" }) { album ->
                AlbumRow(
                    coverUrl = coverUrl(album.coverArtId),
                    title = album.title,
                    subtitle = stringResource(R.string.offline_track_count, album.trackCount),
                    onClick = { if (viewModel.playDownloadedAlbum(album.albumId)) onOpenPlayer() },
                )
            }

            items(localAlbums, key = { "offline-local-${it.key}" }) { entry ->
                AlbumRow(
                    coverUrl = entry.value.firstNotNullOfOrNull { it.artworkPath }
                        ?.let { java.io.File(it).toURI().toString() },
                    title = entry.key,
                    subtitle = stringResource(R.string.offline_local_track_count, entry.value.size),
                    onClick = { if (viewModel.playLocalAlbum(entry.key)) onOpenPlayer() },
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            MenuRow(label = stringResource(R.string.home_library), onClick = onOpenLibrary)
        }
        item { MenuRow(label = stringResource(R.string.home_search), onClick = onOpenSearch) }
        item { MenuRow(label = stringResource(R.string.home_settings), onClick = onOpenSettings) }
    }
}

@Composable
private fun OfflineCard(onRetry: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.offline_server_unreachable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(onClick = onRetry, label = { Text(stringResource(R.string.common_retry)) })
        }
    }
}

@Composable
private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return stringResource(
        when (hour) {
            in 5..11 -> R.string.home_greeting_morning
            in 12..17 -> R.string.home_greeting_afternoon
            else -> R.string.home_greeting_evening
        }
    )
}

@Composable
fun LibraryMenuScreen(
    onArtists: () -> Unit,
    onAlbums: () -> Unit,
    onFolders: () -> Unit,
    onPlaylists: () -> Unit,
    onFavorites: () -> Unit,
    onDownloads: () -> Unit,
) {
    // Lettura locale alla destinazione: un `collectAsState` nel NavHost ricostruirebbe il grafo a
    // ogni cambio di connettività (back stack azzerata).
    val reachable by LocalContext.current.container().music.reachable.collectAsStateWithLifecycle()

    WearList {
        item {
            Text(
                text = stringResource(R.string.library_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }
        // Senza server il primo posto va ai contenuti locali: il resto delle voci resta (può
        // tornare utile appena la rete rientra) ma non è più la strada principale.
        if (!reachable) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.offline_library_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                    )
                }
            }
            item { MenuRow(stringResource(R.string.library_downloads), onDownloads) }
        }

        item { MenuRow(stringResource(R.string.library_artists), onArtists) }
        item { MenuRow(stringResource(R.string.library_albums), onAlbums) }
        item { MenuRow(stringResource(R.string.library_folders), onFolders) }
        item { MenuRow(stringResource(R.string.library_playlists), onPlaylists) }
        item { MenuRow(stringResource(R.string.library_favorites), onFavorites) }
        if (reachable) item { MenuRow(stringResource(R.string.library_downloads), onDownloads) }
        // Ricerca e Impostazioni vivono solo a livello Home: qui sarebbero una seconda copia
        // degli stessi accessi, che sul quadrante tondo allunga la lista senza aggiungere nulla.
    }
}

@Composable
fun ArtistsScreen(
    factory: WearViewModelFactory,
    onOpenArtist: (String) -> Unit,
) {
    val viewModel: ArtistsViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    WearList {
        item {
            Text(
                text = stringResource(R.string.artists_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        when {
            state.data == null && state.loading -> item { LoadingRows() }
            state.data == null -> item {
                ErrorCard(error = state.error, onRetry = { viewModel.load(refresh = true) })
            }

            else -> state.data.orEmpty().forEach { group ->
                item(key = "header-${group.name}") { SectionHeader(group.name ?: "#") }
                items(group.artists.orEmpty(), key = { it.id ?: it.name.orEmpty() }) { artist ->
                    ArtistRow(name = artist.name.orEmpty()) {
                        artist.id?.let(onOpenArtist)
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumsScreen(
    factory: WearViewModelFactory,
    onOpenAlbum: (String) -> Unit,
) {
    val viewModel: AlbumsViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    WearList {
        item {
            Text(
                text = stringResource(R.string.albums_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        item {
            Button(
                onClick = {
                    val next = when (state.sort) {
                        AlbumSort.RECENT -> AlbumSort.ALPHABETICAL
                        AlbumSort.ALPHABETICAL -> AlbumSort.RANDOM
                        AlbumSort.RANDOM -> AlbumSort.RECENT
                    }
                    viewModel.setSort(next)
                },
                label = {
                    Text(
                        stringResource(
                            R.string.albums_sort,
                            stringResource(state.sort.labelRes()),
                        )
                    )
                },
            )
        }

        when {
            state.albums.isEmpty() && state.loading -> item { LoadingRows() }
            state.albums.isEmpty() && state.error != null -> item {
                ErrorCard(error = state.error, onRetry = { viewModel.load(refresh = true) })
            }

            state.albums.isEmpty() -> item { EmptyState(stringResource(R.string.common_empty)) }
            else -> {
                items(state.albums, key = { it.id ?: it.name.orEmpty() }) { album ->
                    AlbumRow(
                        coverUrl = coverUrl(album.coverArtId),
                        title = album.name.orEmpty(),
                        subtitle = albumSubtitle(album),
                        onClick = { album.id?.let(onOpenAlbum) },
                    )
                }

                if (state.canLoadMore) {
                    item {
                        Button(
                            onClick = viewModel::loadMore,
                            enabled = !state.loadingMore,
                            label = {
                                Text(
                                    stringResource(
                                        if (state.loadingMore) R.string.common_loading else R.string.albums_load_more
                                    )
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun AlbumSort.labelRes(): Int = when (this) {
    AlbumSort.RECENT -> R.string.albums_recent
    AlbumSort.ALPHABETICAL -> R.string.albums_alphabetical
    AlbumSort.RANDOM -> R.string.albums_random
}

@Composable
fun ArtistDetailScreen(
    factory: WearViewModelFactory,
    artistId: String,
    onOpenAlbum: (String) -> Unit,
) {
    val viewModel: ArtistDetailViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(artistId) {
        viewModel.load(artistId)
    }

    WearList {
        item {
            Text(
                text = state.data?.name ?: stringResource(R.string.artists_title),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        when {
            state.data == null && state.loading -> item { LoadingRows() }
            state.data == null -> item {
                ErrorCard(error = state.error, onRetry = { viewModel.load(artistId, refresh = true) })
            }

            else -> {
                val albums = state.data?.albums.orEmpty()
                if (albums.isEmpty()) item { EmptyState(stringResource(R.string.common_empty)) }
                items(albums, key = { it.id ?: it.name.orEmpty() }) { album ->
                    AlbumRow(
                        coverUrl = coverUrl(album.coverArtId),
                        title = album.name.orEmpty(),
                        subtitle = albumSubtitle(album),
                        onClick = { album.id?.let(onOpenAlbum) },
                    )
                }
            }
        }
    }
}

@Composable
fun AlbumDetailScreen(
    factory: WearViewModelFactory,
    albumId: String,
    currentMediaId: String?,
    onOpenPlayer: () -> Unit,
) {
    val viewModel: AlbumDetailViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val downloadNotice by viewModel.downloadNotice.collectAsStateWithLifecycle()
    val pendingDownloads by viewModel.pendingDownloads.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(albumId) {
        viewModel.load(albumId)
    }

    WearList {
        val album = state.data
        if (album == null) {
            if (state.loading) item { LoadingRows() } else item {
                ErrorCard(error = state.error, onRetry = { viewModel.load(albumId, refresh = true) })
            }
            return@WearList
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Artwork(url = coverUrl(album.coverArtId), size = 72.dp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = album.name.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = albumSubtitle(album),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.album_track_count, album.songCount ?: 0),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            Button(
                onClick = {
                    viewModel.play(album, 0)
                    onOpenPlayer()
                },
                label = { Text(stringResource(R.string.album_play)) },
            )
        }

        val downloadedAlbum = downloads.albums.firstOrNull { album.id != null && it.albumId == album.id }
        val activeDownload = downloads.active.firstOrNull { album.id != null && it.albumId == album.id }
        val queued = album.id != null && album.id in pendingDownloads

        // Feedback immediato: fra il tap e il primo aggiornamento del DownloadManager passano
        // alcuni istanti in cui il pulsante restava "Scarica album" e sembrava non essere successo
        // nulla. Ora mostra subito coda, percentuale, pausa o errore.
        item {
            when {
                activeDownload?.failed == true -> Button(
                    onClick = { viewModel.download(album) },
                    label = { Text(stringResource(R.string.download_album_retry)) },
                )

                activeDownload != null -> Button(
                    onClick = {},
                    enabled = false,
                    label = {
                        Text(
                            stringResource(
                                if (activeDownload.paused) R.string.download_album_paused else R.string.download_album_progress,
                                activeDownload.percent,
                            )
                        )
                    },
                )

                downloadedAlbum != null -> Button(
                    onClick = { viewModel.removeDownload(downloadedAlbum.albumId) },
                    label = { Text(stringResource(R.string.download_album_remove)) },
                )

                queued -> Button(
                    onClick = {},
                    enabled = false,
                    label = { Text(stringResource(R.string.download_album_queued)) },
                )

                else -> Button(
                    onClick = { viewModel.download(album) },
                    label = { Text(stringResource(R.string.download_album_action)) },
                )
            }
        }

        // Senza questo avviso ogni blocco (rete, batteria, spazio, solo Wi-Fi) sembrava un tap
        // senza effetto: il download veniva rifiutato in silenzio.
        downloadNotice?.let { notice ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(notice.messageRes()),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (notice == DownloadError.LARGE_ON_MOBILE) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (notice == DownloadError.LARGE_ON_MOBILE) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = { viewModel.confirmMeteredDownload() },
                                label = { Text(stringResource(R.string.download_confirm_mobile)) },
                            )
                        }
                    }
                }
            }
        }

        if (downloadedAlbum != null) {
            item {
                Button(
                    onClick = { viewModel.setPinned(downloadedAlbum.albumId, !downloadedAlbum.pinned) },
                    label = {
                        Text(
                            stringResource(
                                if (downloadedAlbum.pinned) R.string.download_unpin else R.string.download_keep
                            )
                        )
                    },
                )
            }
        }

        items(album.songs.orEmpty(), key = { it.id }) { song ->
            TrackRow(
                title = song.title.orEmpty(),
                subtitle = listOfNotNull(trackSubtitle(song), durationLabel(song.duration))
                    .joinToString(" · "),
                isPlaying = song.id == currentMediaId,
                isDownloaded = downloads.downloadedMediaIds.contains(song.id),
                onClick = {
                    val index = album.songs.orEmpty().indexOfFirst { it.id == song.id }
                    viewModel.play(album, index.coerceAtLeast(0))
                    onOpenPlayer()
                },
            )
        }
    }
}

@Composable
fun FoldersScreen(
    factory: WearViewModelFactory,
    directoryId: String,
    currentMediaId: String?,
    onOpenFolder: (String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val viewModel: FoldersViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(directoryId) {
        viewModel.load(directoryId)
    }

    val children = state.data?.children.orEmpty()
    val folders = children.filter { it.isDir }
    val songs = children.filter { !it.isDir }

    WearList {
        item {
            Text(
                text = state.data?.name ?: stringResource(R.string.folders_title),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        when {
            state.data == null && state.loading -> item { LoadingRows() }
            state.data == null -> item {
                ErrorCard(error = state.error, onRetry = { viewModel.load(directoryId, refresh = true) })
            }

            else -> {
                items(folders, key = { it.id }) { folder ->
                    MenuRow(label = folder.title ?: folder.id.orEmpty()) {
                        onOpenFolder(folder.id)
                    }
                }
                items(songs, key = { it.id }) { song ->
                    TrackRow(
                        title = song.title.orEmpty(),
                        subtitle = listOfNotNull(song.artist, durationLabel(song.duration))
                            .joinToString(" · "),
                        isPlaying = song.id == currentMediaId,
                        onClick = {
                            val index = songs.indexOfFirst { it.id == song.id }
                            viewModel.play(children, index.coerceAtLeast(0))
                            onOpenPlayer()
                        },
                    )
                }
                if (children.isEmpty()) item { EmptyState(stringResource(R.string.common_empty)) }
            }
        }
    }
}

@Composable
fun PlaylistsScreen(
    factory: WearViewModelFactory,
    onOpenPlaylist: (String) -> Unit,
) {
    val viewModel: PlaylistsViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    WearList {
        item {
            Text(
                text = stringResource(R.string.playlists_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        when {
            state.data == null && state.loading -> item { LoadingRows() }
            state.data == null -> item {
                ErrorCard(error = state.error, onRetry = { viewModel.load(refresh = true) })
            }

            state.data.isNullOrEmpty() -> item { EmptyState(stringResource(R.string.common_empty)) }
            else -> items(state.data.orEmpty(), key = { it.id }) { playlist ->
                PlaylistRow(
                    name = playlist.name.orEmpty(),
                    count = playlist.songCount,
                    onClick = { onOpenPlaylist(playlist.id) },
                )
            }
        }
    }
}

@Composable
fun PlaylistDetailScreen(
    factory: WearViewModelFactory,
    playlistId: String,
    currentMediaId: String?,
    onOpenPlayer: () -> Unit,
) {
    val viewModel: PlaylistDetailViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(playlistId) {
        viewModel.load(playlistId)
    }

    WearList {
        val playlist: PlaylistWithSongs? = state.data
        if (playlist == null) {
            if (state.loading) item { LoadingRows() } else item {
                ErrorCard(error = state.error, onRetry = { viewModel.load(playlistId, refresh = true) })
            }
            return@WearList
        }

        item {
            Text(
                text = playlist.name.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        item {
            Button(
                onClick = {
                    viewModel.play(playlist, 0)
                    onOpenPlayer()
                },
                label = { Text(stringResource(R.string.album_play)) },
            )
        }

        items(playlist.entries.orEmpty(), key = { it.id }) { song ->
            TrackRow(
                title = song.title.orEmpty(),
                subtitle = listOfNotNull(trackSubtitle(song), durationLabel(song.duration))
                    .joinToString(" · "),
                isPlaying = song.id == currentMediaId,
                onClick = {
                    val index = playlist.entries.orEmpty().indexOfFirst { it.id == song.id }
                    viewModel.play(playlist, index.coerceAtLeast(0))
                    onOpenPlayer()
                },
            )
        }
    }
}

@Composable
fun FavoritesScreen(
    factory: WearViewModelFactory,
    currentMediaId: String?,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val viewModel: FavoritesViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    WearList {
        item {
            Text(
                text = stringResource(R.string.favorites_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        val starred = state.data
        if (starred == null) {
            if (state.loading) item { LoadingRows() } else item {
                ErrorCard(error = state.error, onRetry = { viewModel.load(refresh = true) })
            }
            return@WearList
        }

        val songs = starred.songs.orEmpty()
        if (songs.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.favorites_songs)) }
            items(songs, key = { "song-${it.id}" }) { song ->
                TrackRow(
                    title = song.title.orEmpty(),
                    subtitle = listOfNotNull(trackSubtitle(song), durationLabel(song.duration))
                        .joinToString(" · "),
                    isPlaying = song.id == currentMediaId,
                    onClick = {
                        val index = songs.indexOfFirst { it.id == song.id }
                        viewModel.play(songs, index.coerceAtLeast(0))
                        onOpenPlayer()
                    },
                )
            }
        }

        val albums = starred.albums.orEmpty()
        if (albums.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.favorites_albums)) }
            items(albums, key = { "album-${it.id}" }) { album ->
                AlbumRow(
                    coverUrl = coverUrl(album.coverArtId),
                    title = album.name.orEmpty(),
                    subtitle = albumSubtitle(album),
                    onClick = { album.id?.let(onOpenAlbum) },
                )
            }
        }

        val artists = starred.artists.orEmpty()
        if (artists.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.favorites_artists)) }
            items(artists, key = { "artist-${it.id}" }) { artist ->
                ArtistRow(name = artist.name.orEmpty()) {
                    artist.id?.let(onOpenArtist)
                }
            }
        }

        if (songs.isEmpty() && albums.isEmpty() && artists.isEmpty()) {
            item { EmptyState(stringResource(R.string.common_empty)) }
        }
    }
}

