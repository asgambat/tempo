package com.cappielloantonio.tempo.service

import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaItem.SubtitleConfiguration
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaSession
import com.cappielloantonio.tempo.App
import com.cappielloantonio.tempo.R
import com.cappielloantonio.tempo.repository.AutomotiveRepository
import com.cappielloantonio.tempo.util.Preferences
import com.cappielloantonio.tempo.util.Preferences.getServerId
import com.google.common.base.Function
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import java.util.Locale

object MediaBrowserTree {

    private lateinit var automotiveRepository: AutomotiveRepository

    private var treeNodes: MutableMap<String, MediaItemNode> = mutableMapOf()

    private var isInitialized = false

    // Ultime raccolte servite all'host (directory, album, playlist, download, cartella musicale).
    // Android Auto, al tap su un singolo brano, chiede la riproduzione del solo item toccato:
    // la lista da cui proviene viene memorizzata qui per accodare il resto della raccolta,
    // nello stesso ordine mostrato a video (e senza una nuova richiesta al server).
    private const val BROWSED_COLLECTIONS_LIMIT = 12

    private val browsedCollections = LinkedHashMap<String, ImmutableList<MediaItem>>()

    // La ricerca dell'host arriva in due chiamate (onSearch per il conteggio, poi
    // onGetSearchResult per la pagina): la query si esegue una volta sola e l'esito resta qui,
    // altrimenti ogni ricerca produceva due richieste identiche a search3.
    private const val SEARCH_CACHE_LIMIT = 4

    private val searchCache = LinkedHashMap<String, ImmutableList<MediaItem>>()

    // Server con cui sono state popolate le due cache qui sopra: dopo un cambio server o un
    // logout gli item memorizzati portano mediaId ed extras di un altro catalogo.
    private var cachedServerId: String? = null

    // Root
    private const val ROOT_ID = "[rootID]"

    // Shown when no server has been configured yet
    private const val NOT_CONFIGURED_ID = "[notConfiguredID]"

    private const val TAG = "MediaBrowserTree"

    // Content style hint (stessi valori di androidx.media.utils.MediaConstants): nel ramo Cartelle
    // si forza la lista, così l'host di Android Auto non passa alla griglia, che non ha l'indice A-Z
    // nella barra di scorrimento.
    private const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
    private const val CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
    private const val CONTENT_STYLE_LIST_ITEM = 1

    // First level
    private const val HOME_ID = "[homeID]"
    private const val LIBRARY_ID = "[libraryID]"
    private const val DOWNLOADS_ID = "[downloadsID]"

    // Second level HOME_ID
    private const val MOST_PLAYED_ID = "[mostPlayedID]"
    private const val LAST_PLAYED_ID = "[lastPlayedID]"
    private const val RECENTLY_ADDED_ID = "[recentlyAddedID]"
    private const val RECENT_SONGS_ID = "[recentSongsID]"
    private const val STARRED_TRACKS_ID = "[starredTracksID]"
    private const val STARRED_ALBUMS_ID = "[starredAlbumsID]"
    private const val STARRED_ARTISTS_ID = "[starredArtistsID]"
    private const val RANDOM_ID = "[randomID]"

    // Second level LIBRARY_ID
    private const val FOLDER_ID = "[folderID]"
    private const val INDEX_ID = "[indexID]"
    private const val DIRECTORY_ID = "[directoryID]"
    private const val PLAYLIST_ID = "[playlistID]"

    // Podcast e radio (dentro LIBRARY_ID)
    private const val PODCAST_ID = "[podcastID]"
    private const val RADIO_ID = "[radioID]"

    private const val ALBUM_ID = "[albumID]"
    private const val ARTIST_ID = "[artistID]"

    // Azioni in testa a ogni cartella: accodano i brani della cartella e delle sottocartelle
    private const val PLAY_ALL_ID = "[playAllID]"
    private const val SHUFFLE_ALL_ID = "[shuffleAllID]"

    private class MediaItemNode(val item: MediaItem) {
        private val children: MutableList<MediaItem> = ArrayList()

        fun addChild(childID: String) {
            this.children.add(treeNodes[childID]!!.item)
        }

        fun getChildren(): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val listenableFuture = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            val libraryResult = LibraryResult.ofItemList(children, null)

            listenableFuture.set(libraryResult)

            return listenableFuture
        }
    }

    private fun buildMediaItem(
        title: String,
        mediaId: String,
        isPlayable: Boolean,
        isBrowsable: Boolean,
        mediaType: @MediaMetadata.MediaType Int,
        subtitleConfigurations: List<SubtitleConfiguration> = mutableListOf(),
        album: String? = null,
        artist: String? = null,
        genre: String? = null,
        sourceUri: Uri? = null,
        imageUri: Uri? = null,
        extras: Bundle? = null
    ): MediaItem {
        val metadata =
            MediaMetadata.Builder()
                .setAlbumTitle(album)
                .setTitle(title)
                .setArtist(artist)
                .setGenre(genre)
                .setIsBrowsable(isBrowsable)
                .setIsPlayable(isPlayable)
                .setArtworkUri(imageUri)
                .setMediaType(mediaType)
                .setExtras(extras)
                .build()

        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setSubtitleConfigurations(subtitleConfigurations)
            .setMediaMetadata(metadata)
            .setUri(sourceUri)
            .build()
    }

    fun initialize(automotiveRepository: AutomotiveRepository) {
        this.automotiveRepository = automotiveRepository

        if (isInitialized) return

        isInitialized = true

        // Root level

        treeNodes[ROOT_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.app_name),
                    mediaId = ROOT_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                )
            )

        // First level

        treeNodes[HOME_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_home),
                    mediaId = HOME_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                )
            )

        treeNodes[LIBRARY_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_library),
                    mediaId = LIBRARY_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                )
            )

        treeNodes[DOWNLOADS_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_downloads),
                    mediaId = DOWNLOADS_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                )
            )

        treeNodes[ROOT_ID]!!.addChild(HOME_ID)
        treeNodes[ROOT_ID]!!.addChild(LIBRARY_ID)
        treeNodes[ROOT_ID]!!.addChild(DOWNLOADS_ID)

        // Second level HOME_ID

        treeNodes[MOST_PLAYED_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_most_played),
                    mediaId = MOST_PLAYED_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
                )
            )

        treeNodes[LAST_PLAYED_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_last_played),
                    mediaId = LAST_PLAYED_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
                )
            )

        treeNodes[RECENTLY_ADDED_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_recently_added),
                    mediaId = RECENTLY_ADDED_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
                )
            )

        treeNodes[RECENT_SONGS_ID] =
                MediaItemNode(
                        buildMediaItem(
                                title = App.getContext().getString(R.string.auto_recent_songs),
                                mediaId = RECENT_SONGS_ID,
                                isPlayable = false,
                                isBrowsable = true,
                                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                        )
                )

        treeNodes[STARRED_TRACKS_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_starred_tracks),
                    mediaId = STARRED_TRACKS_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                )
            )

        treeNodes[STARRED_ALBUMS_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_starred_albums),
                    mediaId = STARRED_ALBUMS_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
                )
            )

        treeNodes[STARRED_ARTISTS_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_starred_artists),
                    mediaId = STARRED_ARTISTS_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
                )
            )

        treeNodes[RANDOM_ID] =
                MediaItemNode(
                        buildMediaItem(
                                title = App.getContext().getString(R.string.auto_random),
                                mediaId = RANDOM_ID,
                                isPlayable = false,
                                isBrowsable = true,
                                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
                        )
                )

        treeNodes[HOME_ID]!!.addChild(MOST_PLAYED_ID)
        treeNodes[HOME_ID]!!.addChild(LAST_PLAYED_ID)
        treeNodes[HOME_ID]!!.addChild(RECENTLY_ADDED_ID)
        treeNodes[HOME_ID]!!.addChild(RECENT_SONGS_ID)
        treeNodes[HOME_ID]!!.addChild(STARRED_TRACKS_ID)
        treeNodes[HOME_ID]!!.addChild(STARRED_ALBUMS_ID)
        treeNodes[HOME_ID]!!.addChild(STARRED_ARTISTS_ID)
        treeNodes[HOME_ID]!!.addChild(RANDOM_ID)

        // Second level LIBRARY_ID

        treeNodes[FOLDER_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_folders),
                    mediaId = FOLDER_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                    extras = folderListStyle()
                )
            )

        treeNodes[PLAYLIST_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_playlists),
                    mediaId = PLAYLIST_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
                )
            )

        treeNodes[LIBRARY_ID]!!.addChild(FOLDER_ID)
        treeNodes[LIBRARY_ID]!!.addChild(PLAYLIST_ID)

        // Podcast e radio (dentro LIBRARY_ID)

        treeNodes[PODCAST_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_podcasts),
                    mediaId = PODCAST_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS
                )
            )

        treeNodes[RADIO_ID] =
            MediaItemNode(
                buildMediaItem(
                    title = App.getContext().getString(R.string.auto_radio_stations),
                    mediaId = RADIO_ID,
                    isPlayable = false,
                    isBrowsable = true,
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS
                )
            )

        treeNodes[LIBRARY_ID]!!.addChild(PODCAST_ID)
        treeNodes[LIBRARY_ID]!!.addChild(RADIO_ID)
    }

    private fun isConfigured(): Boolean =
        !Preferences.getServerId().isNullOrEmpty() && !Preferences.getServer().isNullOrEmpty()

    private fun notConfiguredItem(): MediaItem =
        buildMediaItem(
            title = App.getContext().getString(R.string.auto_not_configured),
            mediaId = NOT_CONFIGURED_ID,
            isPlayable = false,
            isBrowsable = false,
            mediaType = MediaMetadata.MEDIA_TYPE_MIXED
        )

    fun getRootItem(): MediaItem {
        return treeNodes[ROOT_ID]!!.item
    }

    // Nodi con id fisso la cui lista dipende dal catalogo del server. Al cambio server o al logout
    // l'host (Android Auto) va avvisato di rileggerli con notifyChildrenChanged. I nodi delle
    // directory hanno id del server e non hanno senso dopo il cambio: bastano quelli fissi.
    // I Downloads restano fuori: sono locali.
    fun refreshParentIds(): List<String> =
        listOf(
            ROOT_ID,
            HOME_ID, LIBRARY_ID,
            MOST_PLAYED_ID, LAST_PLAYED_ID, RECENTLY_ADDED_ID, RECENT_SONGS_ID,
            STARRED_TRACKS_ID, STARRED_ALBUMS_ID, STARRED_ARTISTS_ID, RANDOM_ID,
            FOLDER_ID, PLAYLIST_ID, PODCAST_ID, RADIO_ID
        )

    private fun collectionActions(collectionId: String): List<MediaItem> =
        listOf(
            buildMediaItem(
                title = App.getContext().getString(R.string.auto_play_all),
                mediaId = PLAY_ALL_ID + collectionId,
                isPlayable = true,
                isBrowsable = false,
                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST
            ),
            buildMediaItem(
                title = App.getContext().getString(R.string.auto_shuffle_all),
                mediaId = SHUFFLE_ALL_ID + collectionId,
                isPlayable = true,
                isBrowsable = false,
                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST
            )
        )

    // Le due azioni stanno in testa alla raccolta (cartella, album, playlist), così l'host le
    // mostra come prime righe riproducibili. Senza brani non avrebbero nulla da accodare.
    private fun withActions(
        result: LibraryResult<ImmutableList<MediaItem>>,
        collectionId: String
    ): LibraryResult<ImmutableList<MediaItem>> {
        val items = result.value

        if (result.resultCode != LibraryResult.RESULT_SUCCESS || items.isNullOrEmpty()) return result

        return LibraryResult.ofItemList(
            ImmutableList.copyOf(collectionActions(collectionId) + items),
            result.params
        )
    }

    private fun collectionListing(
        collectionId: String,
        listing: ListenableFuture<LibraryResult<ImmutableList<MediaItem>>>
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        Futures.transform(
            listing,
            { result -> withActions(result, collectionId) },
            MoreExecutors.directExecutor()
        )

    fun isCollectionAction(mediaId: String): Boolean =
        mediaId.startsWith(PLAY_ALL_ID) || mediaId.startsWith(SHUFFLE_ALL_ID)

    // L'azione non è un brano: si espande nell'intera raccolta. L'id dell'azione porta il tipo
    // (album, playlist, altrimenti cartella), così la raccolta giusta viene richiesta qui.
    fun expandCollectionAction(item: MediaItem): ListenableFuture<List<MediaItem>> {
        val shuffle = item.mediaId.startsWith(SHUFFLE_ALL_ID)
        val collectionId = item.mediaId.removePrefix(if (shuffle) SHUFFLE_ALL_ID else PLAY_ALL_ID)

        if (collectionId.startsWith(ALBUM_ID)) {
            return shuffled(
                automotiveRepository.getAlbumTracks(collectionId.removePrefix(ALBUM_ID)),
                shuffle
            )
        }

        if (collectionId.startsWith(PLAYLIST_ID)) {
            return shuffled(
                automotiveRepository.getPlaylistSongs(collectionId.removePrefix(PLAYLIST_ID)),
                shuffle
            )
        }

        return automotiveRepository.getFolderSongs(collectionId, shuffle)
    }

    private fun shuffled(
        songs: ListenableFuture<LibraryResult<ImmutableList<MediaItem>>>,
        shuffle: Boolean
    ): ListenableFuture<List<MediaItem>> =
        Futures.transform(
            songs,
            { result ->
                val items = mutableListOf<MediaItem>()

                if (result.resultCode == LibraryResult.RESULT_SUCCESS) {
                    result.value?.let { items.addAll(it) }
                }

                if (shuffle) items.shuffle()

                items.toList()
            },
            MoreExecutors.directExecutor()
        )

    fun getPlaybackResumption(): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        automotiveRepository.getPlaybackResumption()

    private fun folderListStyle(): Bundle =
        Bundle().apply {
            putInt(CONTENT_STYLE_BROWSABLE_HINT, CONTENT_STYLE_LIST_ITEM)
            putInt(CONTENT_STYLE_PLAYABLE_HINT, CONTENT_STYLE_LIST_ITEM)
        }

    // Con una sola music folder il livello intermedio non aggiunge nulla: si mostra subito il suo
    // contenuto, così in auto la lista è quella che l'utente si aspetta (e abbastanza lunga da
    // avere l'indice A-Z che l'host disegna nella barra di scorrimento).
    private fun foldersListing(): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        Futures.transformAsync(
            automotiveRepository.getMusicFolders(FOLDER_ID),
            { result ->
                val onlyFolder = result.value?.singleOrNull()

                if (result.resultCode == LibraryResult.RESULT_SUCCESS && onlyFolder != null) {
                    // È la stessa raccolta che si apre dal livello intermedio: senza
                    // collectionListing "Riproduci tutto"/"Shuffle" sparivano proprio nel caso
                    // della music folder unica.
                    val folderId = onlyFolder.mediaId.removePrefix(FOLDER_ID)

                    // Senza prefisso, come gli altri rami: l'id finisce nelle azioni di raccolta
                    // e expandCollectionAction lo passa a getFolderSongs così com'è.
                    collectionListing(folderId, browseFolder(folderId))
                } else {
                    Futures.immediateFuture(result)
                }
            },
            MoreExecutors.directExecutor()
        )

    fun getChildren(
        id: String
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        Futures.transform(
            childrenOf(id),
            { result -> rememberCollection(id, result) },
            MoreExecutors.directExecutor()
        )

    private fun childrenOf(
        id: String
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        // I download sono locali: restano raggiungibili anche senza server configurato
        if (id == DOWNLOADS_ID) {
            return automotiveRepository.getDownloads()
        }

        if (!isConfigured()) {
            if (id == ROOT_ID) {
                return treeNodes[ROOT_ID]!!.getChildren()
            }

            Log.w(TAG, "No server configured, returning the setup hint item")
            return Futures.immediateFuture(
                LibraryResult.ofItemList(ImmutableList.of(notConfiguredItem()), null)
            )
        }

        return when (id) {
            ROOT_ID -> treeNodes[ROOT_ID]?.getChildren()!!
            HOME_ID -> treeNodes[HOME_ID]?.getChildren()!!
            LIBRARY_ID -> treeNodes[LIBRARY_ID]?.getChildren()!!

            MOST_PLAYED_ID -> automotiveRepository.getAlbums(id, "frequent", 100)
            LAST_PLAYED_ID -> automotiveRepository.getAlbums(id, "recent", 100)
            RECENTLY_ADDED_ID -> automotiveRepository.getAlbums(id, "newest", 100)
            RECENT_SONGS_ID -> automotiveRepository.getRecentlyPlayedSongs(getServerId(),100)
            STARRED_TRACKS_ID -> automotiveRepository.starredSongs
            STARRED_ALBUMS_ID -> automotiveRepository.getStarredAlbums(id)
            STARRED_ARTISTS_ID -> automotiveRepository.getStarredArtists(id)
            RANDOM_ID -> automotiveRepository.getRandomSongs(100)
            FOLDER_ID -> foldersListing()
            PLAYLIST_ID -> automotiveRepository.getPlaylists(id)
            PODCAST_ID -> automotiveRepository.getNewestPodcastEpisodes(100)
            RADIO_ID -> automotiveRepository.internetRadioStations

            else -> {
                if (id.startsWith(MOST_PLAYED_ID)) {
                    val albumId = id.removePrefix(MOST_PLAYED_ID)

                    return collectionListing(
                        ALBUM_ID + albumId,
                        automotiveRepository.getAlbumTracks(albumId)
                    )
                }

                if (id.startsWith(LAST_PLAYED_ID)) {
                    val albumId = id.removePrefix(LAST_PLAYED_ID)

                    return collectionListing(
                        ALBUM_ID + albumId,
                        automotiveRepository.getAlbumTracks(albumId)
                    )
                }

                if (id.startsWith(RECENTLY_ADDED_ID)) {
                    val albumId = id.removePrefix(RECENTLY_ADDED_ID)

                    return collectionListing(
                        ALBUM_ID + albumId,
                        automotiveRepository.getAlbumTracks(albumId)
                    )
                }

                if (id.startsWith(STARRED_ALBUMS_ID)) {
                    val albumId = id.removePrefix(STARRED_ALBUMS_ID)

                    return collectionListing(
                        ALBUM_ID + albumId,
                        automotiveRepository.getAlbumTracks(albumId)
                    )
                }

                if (id.startsWith(STARRED_ARTISTS_ID)) {
                    return automotiveRepository.getArtistAlbum(
                        STARRED_ALBUMS_ID,
                        id.removePrefix(
                            STARRED_ARTISTS_ID
                        )
                    )
                }

                if (id.startsWith(FOLDER_ID)) {
                    return collectionListing(
                        id.removePrefix(FOLDER_ID),
                        browseFolder(
                            id.removePrefix(
                                FOLDER_ID
                            )
                        )
                    )
                }

                if (id.startsWith(INDEX_ID)) {
                    return browseIndexEntry(
                        id.removePrefix(
                            INDEX_ID
                        )
                    )
                }

                if (id.startsWith(DIRECTORY_ID)) {
                    return collectionListing(
                        id.removePrefix(DIRECTORY_ID),
                        automotiveRepository.getDirectories(
                            DIRECTORY_ID,
                            id.removePrefix(
                                DIRECTORY_ID
                            )
                        )
                    )
                }

                if (id.startsWith(PLAYLIST_ID)) {
                    val playlistId = id.removePrefix(PLAYLIST_ID)

                    return collectionListing(
                        PLAYLIST_ID + playlistId,
                        automotiveRepository.getPlaylistSongs(playlistId)
                    )
                }

                if (id.startsWith(ALBUM_ID)) {
                    val albumId = id.removePrefix(ALBUM_ID)

                    return collectionListing(
                        ALBUM_ID + albumId,
                        automotiveRepository.getAlbumTracks(albumId)
                    )
                }

                if (id.startsWith(ARTIST_ID)) {
                    return automotiveRepository.getArtistAlbum(
                        ALBUM_ID,
                        id.removePrefix(
                            ARTIST_ID
                        )
                    )
                }

                return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            }
        }
    }

    // Il ramo Cartelle segue lo stesso percorso del telefono (IndexFragment -> DirectoryFragment):
    // si legge la directory reale con getMusicDirectory, così in auto compaiono le stesse
    // sottocartelle del telefono. Solo se il server non espone la directory (lista vuota o errore)
    // si ripiega sull'indice ID3 (getIndexes, poi getArtist), così una cartella non mostra
    // "nessun elemento" quando i dati ci sono.
    private fun browseFolder(
        id: String
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        Futures.transformAsync(
            automotiveRepository.getDirectories(DIRECTORY_ID, id),
            { result ->
                val items = result.value

                if (result.resultCode == LibraryResult.RESULT_SUCCESS && !items.isNullOrEmpty()) {
                    Futures.immediateFuture(result)
                } else {
                    Log.d(TAG, "No directory for music folder $id, reading it from the artists index")
                    automotiveRepository.getIndexes(INDEX_ID, DIRECTORY_ID, id)
                }
            },
            MoreExecutors.directExecutor()
        )

    private fun browseIndexEntry(
        id: String
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        Futures.transformAsync(
            automotiveRepository.getDirectories(DIRECTORY_ID, id),
            { result ->
                val items = result.value

                if (result.resultCode == LibraryResult.RESULT_SUCCESS && !items.isNullOrEmpty()) {
                    Futures.immediateFuture(result)
                } else {
                    Log.d(TAG, "No directory for index entry $id, reading its albums")
                    automotiveRepository.getArtistAlbum(ALBUM_ID, id)
                }
            },
            MoreExecutors.directExecutor()
        )

    // https://github.com/androidx/media/issues/156
    // onAddMediaItems deve restituire un item per ogni item richiesto, nello stesso ordine:
    // niente deduplica per mediaId (un brano può comparire due volte in coda o in playlist) e
    // niente coda residua della sessione (subList(index, size)), che duplicava i brani.
    fun getItems(mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
        val ids = mediaItems.map { it.mediaId }.distinct()

        val mapItems = Function<Map<String, MediaItem>, List<MediaItem>> { metadata ->
            mediaItems.map { item ->
                if (item.localConfiguration?.uri != null) {
                    item
                } else {
                    val enrichedItem = metadata[item.mediaId]

                    if (enrichedItem == null) {
                        Log.w(TAG, "No session metadata for ${item.mediaId}, keeping the original item")
                        item
                    } else {
                        enrichedItem
                    }
                }
            }
        }

        return Futures.transform(
            automotiveRepository.getSessionMediaItems(ids),
            mapItems,
            MoreExecutors.directExecutor()
        )
    }

    // Un id di raccolta contiene brani che l'utente si aspetta in coda dopo quello toccato.
    // Restano fuori gli elenchi "instabili" (ricerca, random, recenti): lì il tap resta singolo.
    // Gli album aperti dalle liste di Home usano l'id della lista come prefisso (es.
    // MOST_PLAYED_ID + albumId), ma il loro dettaglio è una raccolta come le altre.
    private fun isCollectionId(id: String): Boolean =
        id == DOWNLOADS_ID ||
            id.startsWith(FOLDER_ID) ||
            id.startsWith(DIRECTORY_ID) ||
            id.startsWith(ALBUM_ID) ||
            id.startsWith(PLAYLIST_ID) ||
            id.startsWith(MOST_PLAYED_ID) ||
            id.startsWith(LAST_PLAYED_ID) ||
            id.startsWith(RECENTLY_ADDED_ID) ||
            id.startsWith(STARRED_ALBUMS_ID)

    private fun invalidateCachesIfServerChanged() {
        val serverId = getServerId()

        if (serverId == cachedServerId) return

        synchronized(browsedCollections) { browsedCollections.clear() }
        synchronized(searchCache) { searchCache.clear() }

        cachedServerId = serverId
    }

    private fun rememberCollection(
        id: String,
        result: LibraryResult<ImmutableList<MediaItem>>
    ): LibraryResult<ImmutableList<MediaItem>> {
        val items = result.value

        if (result.resultCode != LibraryResult.RESULT_SUCCESS || items == null || !isCollectionId(id)) {
            return result
        }

        if (items.any { it.mediaMetadata.isPlayable == true }) {
            synchronized(browsedCollections) {
                browsedCollections.remove(id)
                browsedCollections[id] = items

                if (browsedCollections.size > BROWSED_COLLECTIONS_LIMIT) {
                    browsedCollections.remove(browsedCollections.keys.first())
                }
            }
        }

        return result
    }

    /**
     * Lista da accodare quando l'host chiede la riproduzione di un singolo brano: i brani
     * riproducibili della raccolta da cui proviene e la posizione del brano toccato. Null se la
     * raccolta non è nota (es. ricerca) o non contiene l'item: in quel caso resta il singolo brano.
     */
    fun expandPlayableItem(item: MediaItem): Pair<List<MediaItem>, Int>? {
        // L'host legacy (Android Auto) al tap su un brano manda solo il mediaId, senza i
        // MediaMetadata del brano: non si può filtrare per mediaType. Il confronto con la lista
        // memorizzata basta, perché le azioni di raccolta sono già escluse e i brani sono
        // riconoscibili dall'id.
        invalidateCachesIfServerChanged()

        // La raccolta appena sfogliata è l'ultima inserita: si parte da lì.
        val collections = synchronized(browsedCollections) {
            browsedCollections.values.toList().asReversed()
        }

        for (items in collections) {
            val playable = items.filter {
                it.mediaMetadata.isPlayable == true && !isCollectionAction(it.mediaId)
            }

            val index = playable.indexOfFirst { it.mediaId == item.mediaId }

            if (index >= 0) return playable to index
        }

        return null
    }

    fun search(query: String): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (!isConfigured()) {
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), null))
        }

        invalidateCachesIfServerChanged()

        synchronized(searchCache) {
            searchCache.remove(query)?.let { cached ->
                searchCache[query] = cached

                return Futures.immediateFuture(LibraryResult.ofItemList(cached, null))
            }
        }

        return Futures.transform(
            automotiveRepository.search(
                query,
                ALBUM_ID,
                ARTIST_ID
            ),
            { result -> rememberSearch(query, result) },
            MoreExecutors.directExecutor()
        )
    }

    private fun rememberSearch(
        query: String,
        result: LibraryResult<ImmutableList<MediaItem>>
    ): LibraryResult<ImmutableList<MediaItem>> {
        val items = result.value

        if (result.resultCode != LibraryResult.RESULT_SUCCESS || items == null) return result

        // Brani prima di album e artisti, e dentro ogni gruppo il titolo più vicino alla query
        // (esatto, inizio, inizio di una parola, contiene): l'host mostra questa lista e la
        // ricerca vocale prende i brani da qui.
        val ranked = ImmutableList.copyOf(
            items.sortedWith(
                compareBy<MediaItem>(
                    { searchTypePriority(it) },
                    { matchScore(it.mediaMetadata.title?.toString(), query) }
                )
            )
        )

        synchronized(searchCache) {
            searchCache.remove(query)
            searchCache[query] = ranked

            if (searchCache.size > SEARCH_CACHE_LIMIT) {
                searchCache.remove(searchCache.keys.first())
            }
        }

        return LibraryResult.ofItemList(ranked, result.params)
    }

    // ---------------------------------------------------------------------------------------------
    // Ricerca vocale (MEDIA_PLAY_FROM_SEARCH): l'host legacy traduce il comando vocale in
    // onSetMediaItems con un MediaItem vuoto e requestMetadata.searchQuery. Da qui si ricava una
    // coda vera: brano/i trovati, oppure album/playlist accodati per intero.
    // ---------------------------------------------------------------------------------------------

    data class VoicePlayback(val items: List<MediaItem>, val startIndex: Int)

    private enum class VoiceTarget { GENERIC, ALBUM, PLAYLIST }

    private data class ParsedVoiceQuery(
        val target: VoiceTarget,
        val searchText: String,
        val rawText: String,
        val fallbackText: String = rawText,
        val title: String? = null,
        val artist: String? = null
    )

    private val VOICE_VERB_REGEX = Regex(
        "^(riproduci|riprodurre|ascolta|ascoltare|metti|mettimi|play|listen to)\\s+",
        RegexOption.IGNORE_CASE
    )
    private val VOICE_ALL_TRACKS_REGEX = Regex(
        "^(tutto|tutti|tutta|all)\\s+" +
            "(?:(?:gli|il|lo|la|le|i|uno|una|un|the|a|an)\\s+)?" +
            "(?:brani|brano|canzoni|canzone|songs|song|tracks|track)\\s+" +
            "(?:di\\s+|by\\s+)?",
        RegexOption.IGNORE_CASE
    )
    // Solo davanti a un articolo o a una parola chiave: altrimenti titoli come "All I Want"
    // o "Tutto l'amore" verrebbero mutilati.
    private val VOICE_ALL_REGEX = Regex(
        "^(tutto|tutti|tutta|all)\\s+(?=(?:l['’]|gli\\s+|il\\s+|lo\\s+|la\\s+|le\\s+|i\\s+|uno\\s+|una\\s+|un\\s+|the\\s+|a\\s+|an\\s+|album\\b|playlist\\b|lista\\b))",
        RegexOption.IGNORE_CASE
    )
    private val VOICE_TARGET_REGEX = Regex(
        "^(l['’]\\s*|gli\\s+|il\\s+|lo\\s+|la\\s+|le\\s+|i\\s+|uno\\s+|una\\s+|un\\s+|the\\s+|a\\s+|an\\s+)?" +
            "(album|playlist|lista)(?:\\s+|$)",
        RegexOption.IGNORE_CASE
    )
    // Solo con un articolo davanti: "riproduci la canzone X" non deve toccare un titolo che
    // inizia per "Song" (es. "riproduci Song 2").
    private val VOICE_TRACKS_REGEX = Regex(
        "^(gli|il|lo|la|le|i|uno|una|un|the|a|an)\\s+" +
            "(brani|brano|canzoni|canzone|songs|song|tracks|track)\\s+" +
            "(?:di\\s+|by\\s+)?",
        RegexOption.IGNORE_CASE
    )

    private fun emptyVoicePlayback() = VoicePlayback(emptyList(), 0)

    private fun normalizeText(text: String?): String =
        text?.lowercase(Locale.ROOT)?.trim().orEmpty()

    /** 0 = uguale, 1 = inizio del titolo, 2 = inizio di una parola, 3 = contiene, 4 = altro. */
    private fun matchScore(title: String?, query: String): Int {
        val normalizedTitle = normalizeText(title)
        val normalizedQuery = normalizeText(query)

        if (normalizedTitle.isEmpty() || normalizedQuery.isEmpty()) return 4

        return when {
            normalizedTitle == normalizedQuery -> 0
            normalizedTitle.startsWith(normalizedQuery) -> 1
            normalizedTitle.split(' ').any {
                it.isNotEmpty() && it.startsWith(normalizedQuery)
            } -> 2
            normalizedTitle.contains(normalizedQuery) -> 3
            else -> 4
        }
    }

    private fun searchTypePriority(item: MediaItem): Int =
        when (item.mediaMetadata.mediaType) {
            MediaMetadata.MEDIA_TYPE_MUSIC -> 0
            MediaMetadata.MEDIA_TYPE_ALBUM -> 1
            MediaMetadata.MEDIA_TYPE_ARTIST -> 2
            else -> 3
        }

    private fun parseVoiceQuery(rawQuery: String): ParsedVoiceQuery {
        var text = rawQuery.trim().replace(Regex("\\s+"), " ").trimEnd('.', '?', '!')

        text = VOICE_VERB_REGEX.replace(text, "").trim()
        val fallback = text

        text = VOICE_ALL_TRACKS_REGEX.replace(text, "").trim()
        text = VOICE_ALL_REGEX.replace(text, "").trim()

        val targetMatch = VOICE_TARGET_REGEX.find(text)

        if (targetMatch != null) {
            val keyword = targetMatch.groupValues[2].lowercase(Locale.ROOT)
            val target = if (keyword == "album") VoiceTarget.ALBUM else VoiceTarget.PLAYLIST
            val name = text.substring(targetMatch.range.last + 1).trim()

            return ParsedVoiceQuery(
                target,
                name,
                rawQuery,
                fallbackText = fallback,
                title = name
            )
        }

        text = VOICE_TRACKS_REGEX.replace(text, "").trim()

        val split = splitTitleAndArtist(text)

        if (split != null) {
            val (title, artist) = split

            return ParsedVoiceQuery(
                VoiceTarget.GENERIC,
                title,
                rawQuery,
                fallbackText = fallback,
                title = title,
                artist = artist
            )
        }

        return ParsedVoiceQuery(
            VoiceTarget.GENERIC,
            text,
            rawQuery,
            fallbackText = fallback,
            title = text
        )
    }

    private fun splitTitleAndArtist(text: String): Pair<String, String>? {
        val lower = text.lowercase(Locale.ROOT)
        var separator: String? = null
        var index = -1

        for (candidate in listOf(" di ", " by ")) {
            val found = lower.lastIndexOf(candidate)

            if (found > index && found > 0) {
                index = found
                separator = candidate
            }
        }

        if (separator == null) return null

        val title = text.substring(0, index).trim()
        val artist = text.substring(index + separator.length).trim()

        return if (title.isNotEmpty() && artist.isNotEmpty()) title to artist else null
    }

    private fun ParsedVoiceQuery.asGeneric(): ParsedVoiceQuery =
        ParsedVoiceQuery(
            VoiceTarget.GENERIC,
            searchText,
            rawText,
            fallbackText = fallbackText,
            title = searchText
        )

    fun resolveVoiceSearch(rawQuery: String): ListenableFuture<VoicePlayback> {
        invalidateCachesIfServerChanged()

        val parsed = parseVoiceQuery(rawQuery)

        if (parsed.searchText.isBlank() || !isConfigured()) {
            return Futures.immediateFuture(emptyVoicePlayback())
        }

        return when (parsed.target) {
            VoiceTarget.ALBUM -> resolveVoiceAlbum(parsed)
            VoiceTarget.PLAYLIST -> resolveVoicePlaylist(parsed)
            VoiceTarget.GENERIC -> resolveVoiceTracks(parsed)
        }
    }

    private fun playableSongs(result: LibraryResult<ImmutableList<MediaItem>>): List<MediaItem> {
        val items = result.value

        if (result.resultCode != LibraryResult.RESULT_SUCCESS || items == null) return emptyList()

        return items.filter {
            it.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_MUSIC &&
                !isCollectionAction(it.mediaId)
        }
    }

    private fun rankVoiceSongs(
        songs: List<MediaItem>,
        parsed: ParsedVoiceQuery
    ): List<MediaItem> {
        val artist = parsed.artist

        if (artist.isNullOrBlank()) return songs

        val title = parsed.title ?: parsed.searchText

        return songs.sortedBy { song ->
            matchScore(song.mediaMetadata.title?.toString(), title) * 10 +
                matchScore(song.mediaMetadata.artist?.toString(), artist)
        }
    }

    private fun resolveVoiceTracks(parsed: ParsedVoiceQuery): ListenableFuture<VoicePlayback> =
        Futures.transformAsync(
            search(parsed.searchText),
            { result ->
                val songs = playableSongs(result)

                if (songs.isNotEmpty()) {
                    Futures.immediateFuture(
                        VoicePlayback(rankVoiceSongs(songs, parsed), 0)
                    )
                } else if (parsed.fallbackText.isNotBlank() && parsed.fallbackText != parsed.searchText) {
                    resolveRawVoiceTracks(parsed.fallbackText)
                } else {
                    Futures.immediateFuture(emptyVoicePlayback())
                }
            },
            MoreExecutors.directExecutor()
        )

    private fun resolveRawVoiceTracks(query: String): ListenableFuture<VoicePlayback> =
        Futures.transform(
            search(query),
            { result ->
                val songs = playableSongs(result)

                if (songs.isEmpty()) emptyVoicePlayback() else VoicePlayback(songs, 0)
            },
            MoreExecutors.directExecutor()
        )

    private fun resolveVoiceAlbum(parsed: ParsedVoiceQuery): ListenableFuture<VoicePlayback> =
        Futures.transformAsync(
            search(parsed.searchText),
            { result ->
                val items = result.value
                val albums = if (result.resultCode == LibraryResult.RESULT_SUCCESS && items != null) {
                    items.filter {
                        it.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_ALBUM &&
                            it.mediaId.startsWith(ALBUM_ID)
                    }
                } else {
                    emptyList()
                }

                val best = albums.sortedBy {
                    matchScore(it.mediaMetadata.title?.toString(), parsed.searchText)
                }.firstOrNull()

                if (best == null) {
                    resolveVoiceTracks(parsed.asGeneric())
                } else {
                    resolveAlbumTracks(best.mediaId.removePrefix(ALBUM_ID), parsed)
                }
            },
            MoreExecutors.directExecutor()
        )

    private fun resolveAlbumTracks(
        albumId: String,
        parsed: ParsedVoiceQuery
    ): ListenableFuture<VoicePlayback> =
        Futures.transformAsync(
            automotiveRepository.getAlbumTracks(albumId),
            { result ->
                val items = result.value

                if (result.resultCode == LibraryResult.RESULT_SUCCESS && items != null && items.isNotEmpty()) {
                    Futures.immediateFuture(VoicePlayback(items, 0))
                } else {
                    resolveVoiceTracks(parsed.asGeneric())
                }
            },
            MoreExecutors.directExecutor()
        )

    private fun resolveVoicePlaylist(parsed: ParsedVoiceQuery): ListenableFuture<VoicePlayback> =
        Futures.transformAsync(
            automotiveRepository.getPlaylists(PLAYLIST_ID),
            { result ->
                val items = result.value
                val playlists = if (result.resultCode == LibraryResult.RESULT_SUCCESS && items != null) {
                    items.filter {
                        it.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_PLAYLIST &&
                            it.mediaId.startsWith(PLAYLIST_ID)
                    }
                } else {
                    emptyList()
                }

                val best = playlists.sortedBy {
                    matchScore(it.mediaMetadata.title?.toString(), parsed.searchText)
                }.firstOrNull()

                if (best == null) {
                    resolveVoiceTracks(parsed.asGeneric())
                } else {
                    resolvePlaylistSongs(best.mediaId.removePrefix(PLAYLIST_ID), parsed)
                }
            },
            MoreExecutors.directExecutor()
        )

    private fun resolvePlaylistSongs(
        playlistId: String,
        parsed: ParsedVoiceQuery
    ): ListenableFuture<VoicePlayback> =
        Futures.transformAsync(
            automotiveRepository.getPlaylistSongs(playlistId),
            { result ->
                val items = result.value

                if (result.resultCode == LibraryResult.RESULT_SUCCESS && items != null && items.isNotEmpty()) {
                    Futures.immediateFuture(VoicePlayback(items, 0))
                } else {
                    resolveVoiceTracks(parsed.asGeneric())
                }
            },
            MoreExecutors.directExecutor()
        )
}
