package com.cappielloantonio.tempo.wear.data

import com.cappielloantonio.tempo.subsonic.Subsonic
import com.cappielloantonio.tempo.subsonic.SubsonicPreferences
import com.cappielloantonio.tempo.subsonic.api.system.SystemService
import com.cappielloantonio.tempo.subsonic.base.ApiResponse
import com.cappielloantonio.tempo.subsonic.models.AlbumID3
import com.cappielloantonio.tempo.subsonic.models.AlbumWithSongsID3
import com.cappielloantonio.tempo.subsonic.models.Artist
import com.cappielloantonio.tempo.subsonic.models.ArtistID3
import com.cappielloantonio.tempo.subsonic.models.ArtistWithAlbumsID3
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.subsonic.models.Directory
import com.cappielloantonio.tempo.subsonic.models.IndexID3
import com.cappielloantonio.tempo.subsonic.models.Indexes
import com.cappielloantonio.tempo.subsonic.models.MusicFolder
import com.cappielloantonio.tempo.subsonic.models.Playlist
import com.cappielloantonio.tempo.subsonic.models.PlaylistWithSongs
import com.cappielloantonio.tempo.subsonic.models.ResponseStatus
import com.cappielloantonio.tempo.subsonic.models.SearchResult3
import com.cappielloantonio.tempo.subsonic.models.Starred2
import com.cappielloantonio.tempo.subsonic.models.SubsonicResponse
import com.cappielloantonio.tempo.wear.db.CachedAlbumEntity
import com.cappielloantonio.tempo.wear.db.CachedAlbumEntryEntity
import com.cappielloantonio.tempo.wear.db.CachedAlbumTrackEntity
import com.cappielloantonio.tempo.wear.db.CachedArtistEntity
import com.cappielloantonio.tempo.wear.db.WearDatabase
import android.util.Log
import com.google.gson.GsonBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.OkHttpClient
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class ErrorKind {
    NETWORK,
    AUTH,
    FORBIDDEN,
    NOT_FOUND,
    TLS,
    SERVER,
    UNKNOWN,
}

/**
 * Id "virtuale" della radice delle cartelle: non identifica un oggetto del server, è il segnaposto
 * della lista di primo livello, che si compone da più fonti (music folder, indice, artista).
 * È un token testuale e non un numero per non scontrarsi con un id reale del server.
 */
const val ROOT_DIRECTORY_ID = "root"

class SubsonicException(
    val kind: ErrorKind,
    val code: Int? = null,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception(detail, cause)

enum class AlbumSort(val apiType: String) {
    RECENT("newest"),
    ALPHABETICAL("alphabeticalByName"),
    RANDOM("random"),
}

data class ServerInfo(
    val version: String?,
    val type: String?,
    val openSubsonic: Boolean,
)

data class VerifiedSession(
    val session: SessionStore.Session,
    val serverInfo: ServerInfo,
)

class MusicRepository(
    private val wearSubsonic: WearSubsonic,
    private val database: WearDatabase,
) {

    /** Solo per le cancellazioni della cache su disco (logout), mai per le letture. */
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var artistsCache: List<IndexID3>? = null
    private val albumListCache = mutableMapOf<String, List<AlbumID3>>()
    private val albumCache = mutableMapOf<String, AlbumWithSongsID3>()
    private var playlistsCache: List<Playlist>? = null
    private val playlistCache = mutableMapOf<String, PlaylistWithSongs>()
    private val directoryCache = mutableMapOf<String, Directory>()
    private var rootDirectoryCache: Directory? = null
    private var musicFoldersCache: List<MusicFolder>? = null
    private var favoritesCache: Starred2? = null
    private val searchCache = mutableMapOf<String, SearchResult3>()

    /**
     * Ultima esito verso il server: `false` dopo un errore di rete/TLS, `true` alla prima risposta.
     *
     * Home e Library lo usano per ripiegare sui contenuti locali (download e file importati)
     * invece di mostrare solo un errore. Non è un ping: lo aggiorna il traffico reale, senza
     * richieste aggiuntive e senza consumare batteria.
     */
    private val _reachable = MutableStateFlow(true)
    val reachable: StateFlow<Boolean> = _reachable.asStateFlow()

    /**
     * Svuota la cache su disco: è legata all'account, quindi al logout non deve sopravvivere
     * (un altro utente o un altro server vedrebbe artisti e album che non sono suoi).
     */
    fun clearPersistedCaches() {
        cacheScope.launch { runCatching { database.libraryCacheDao().clearAll() } }
    }

    fun clearCaches() {
        artistsCache = null
        albumListCache.clear()
        albumCache.clear()
        playlistsCache = null
        playlistCache.clear()
        directoryCache.clear()
        rootDirectoryCache = null
        musicFoldersCache = null
        favoritesCache = null
        searchCache.clear()
    }

    suspend fun artists(refresh: Boolean = false): List<IndexID3> {
        if (!refresh) artistsCache?.let { return it }

        val cached = runCatching { cachedArtists() }.getOrNull()

        return try {
            val client = requireClient()
            val body = client.browsingClient.getArtists().await().requireResponse()
            val groups = body.artists?.indices?.takeIf { it.isNotEmpty() }
                ?: indexesAsGroups(client)

            artistsCache = groups
            runCatching { storeArtists(groups) }
            groups
        } catch (error: SubsonicException) {
            if (!error.isOffline()) throw error
            cached?.takeIf { it.isNotEmpty() } ?: throw error
        }
    }

    private suspend fun indexesAsGroups(client: Subsonic): List<IndexID3> {
        val body = client.browsingClient.getIndexes(null, null).await().requireResponse()
        return body.indexes?.asGroups().orEmpty()
    }

    private fun Indexes.asGroups(): List<IndexID3> =
        indices.orEmpty().map { index ->
            IndexID3().apply {
                name = index.name
                artists = index.artists.orEmpty().map { it.asArtistId3() }
            }
        }

    private fun Artist.asArtistId3(): ArtistID3 = ArtistID3().apply {
        id = this@asArtistId3.id
        name = this@asArtistId3.name
        starred = this@asArtistId3.starred
    }

    suspend fun artistAlbums(artistId: String, refresh: Boolean = false): ArtistWithAlbumsID3 {
        val cacheKey = ARTIST_SORT_PREFIX + artistId
        val cached = runCatching { cachedArtistAlbums(artistId, cacheKey) }.getOrNull()

        return try {
            val client = requireClient()
            val body = client.browsingClient.getArtist(artistId).await().requireResponse()
            val artist = body.artist ?: throw SubsonicException(ErrorKind.NOT_FOUND)

            runCatching { storeAlbumEntries(cacheKey, 0, artist.albums.orEmpty()) }
            artist
        } catch (error: SubsonicException) {
            if (!error.isOffline()) throw error
            cached ?: throw error
        }
    }

    suspend fun albums(sort: AlbumSort, offset: Int = 0, size: Int = PAGE_SIZE, refresh: Boolean = false): List<AlbumID3> {
        val key = "${sort.name}:$offset:$size"
        if (!refresh) albumListCache[key]?.let { return it }

        val cached = runCatching { cachedAlbumPage(sort, offset, size) }.getOrNull()

        return try {
            val client = requireClient()
            val body = client.albumSongListClient
                .getAlbumList2(sort.apiType, size, offset, null, null)
                .await()
                .requireResponse()

            val albums = body.albumList2?.albums.orEmpty()
            albumListCache[key] = albums
            // Il sort casuale non ha un ordine da conservare: si tiene solo in memoria.
            if (sort != AlbumSort.RANDOM) runCatching { storeAlbumEntries(sort.name, offset, albums) }
            albums
        } catch (error: SubsonicException) {
            if (!error.isOffline()) throw error
            cached?.takeIf { it.isNotEmpty() } ?: throw error
        }
    }

    suspend fun album(albumId: String, refresh: Boolean = false): AlbumWithSongsID3 {
        if (!refresh) albumCache[albumId]?.let { return it }

        val cached = runCatching { cachedAlbum(albumId) }.getOrNull()

        return try {
            val client = requireClient()
            val body = client.browsingClient.getAlbum(albumId).await().requireResponse()
            val album = body.album ?: throw SubsonicException(ErrorKind.NOT_FOUND)

            albumCache[albumId] = album
            runCatching { storeAlbum(album) }
            album
        } catch (error: SubsonicException) {
            if (!error.isOffline()) throw error
            cached ?: throw error
        }
    }

    // --- Cache su disco della libreria remota -------------------------------------------------

    private fun SubsonicException.isOffline(): Boolean =
        kind == ErrorKind.NETWORK || kind == ErrorKind.TLS

    private suspend fun storeArtists(groups: List<IndexID3>) {
        val rows = mutableListOf<CachedArtistEntity>()
        var position = 0

        groups.forEach { group ->
            group.artists.orEmpty().forEach { artist ->
                val id = artist.id ?: return@forEach
                rows += CachedArtistEntity(
                    artistId = id,
                    name = artist.name,
                    groupName = group.name,
                    position = position++,
                )
            }
        }
        if (rows.isEmpty()) return

        database.libraryCacheDao().replaceArtists(rows)
    }

    private suspend fun cachedArtists(): List<IndexID3>? {
        val rows = database.libraryCacheDao().artists()
        if (rows.isEmpty()) return null

        return rows.groupBy { it.groupName }.map { (group, artists) ->
            IndexID3().apply {
                name = group
                this.artists = artists.sortedBy { it.position }.map { row ->
                    ArtistID3().apply {
                        id = row.artistId
                        name = row.name
                    }
                }
            }
        }
    }

    private suspend fun storeAlbumEntries(sort: String, offset: Int, albums: List<AlbumID3>) {
        val dao = database.libraryCacheDao()
        val now = System.currentTimeMillis()
        val entries = albums.mapIndexedNotNull { index, album ->
            val id = album.id ?: return@mapIndexedNotNull null
            CachedAlbumEntryEntity(
                sort = sort,
                albumId = id,
                position = offset + index,
                name = album.name,
                artist = album.artist,
                artistId = album.artistId,
                year = album.year,
                coverArtId = album.coverArtId,
                songCount = album.songCount,
                cachedAt = now,
            )
        }
        if (entries.isEmpty()) return

        dao.insertAlbumEntries(entries)
        dao.trimAlbumEntries(sort, ALBUM_CACHE_LIMIT)
    }

    private suspend fun cachedAlbumPage(sort: AlbumSort, offset: Int, size: Int): List<AlbumID3>? {
        val dao = database.libraryCacheDao()
        val rows = when (sort) {
            // Mescolare la lista alfabetica è la cosa più vicina al "casuale" del server.
            AlbumSort.RANDOM -> dao.albumEntries(AlbumSort.ALPHABETICAL.name).shuffled()
            else -> dao.albumEntries(sort.name)
        }
        if (rows.isEmpty()) return null

        return rows.drop(offset).take(size).map { it.toAlbumId3() }
    }

    private suspend fun cachedArtistAlbums(
        artistId: String,
        cacheKey: String,
    ): ArtistWithAlbumsID3? {
        val dao = database.libraryCacheDao()
        val rows = dao.albumEntries(cacheKey)
        if (rows.isEmpty()) return null

        return ArtistWithAlbumsID3().apply {
            id = artistId
            name = dao.artist(artistId)?.name
            albums = rows.map { it.toAlbumId3() }
        }
    }

    private suspend fun storeAlbum(album: AlbumWithSongsID3) {
        val albumId = album.id ?: return
        val dao = database.libraryCacheDao()

        dao.insertAlbum(
            CachedAlbumEntity(
                albumId = albumId,
                name = album.name,
                artist = album.artist,
                artistId = album.artistId,
                year = album.year,
                coverArtId = album.coverArtId,
                songCount = album.songCount,
                duration = album.duration,
                cachedAt = System.currentTimeMillis(),
            )
        )

        dao.replaceAlbumTracks(
            albumId,
            album.songs.orEmpty().mapIndexed { index, song ->
                CachedAlbumTrackEntity(
                    albumId = albumId,
                    trackId = song.id,
                    position = index,
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    coverArtId = song.coverArtId,
                    duration = song.duration,
                    track = song.track,
                    disc = song.discNumber,
                )
            },
        )

        dao.trimAlbums(ALBUM_DETAIL_LIMIT)
        dao.deleteOrphanTracks()
    }

    private suspend fun cachedAlbum(albumId: String): AlbumWithSongsID3? {
        val dao = database.libraryCacheDao()
        val album = dao.album(albumId) ?: return null

        return AlbumWithSongsID3().apply {
            id = album.albumId
            name = album.name
            artist = album.artist
            artistId = album.artistId
            year = album.year
            coverArtId = album.coverArtId
            songCount = album.songCount
            duration = album.duration
            songs = dao.albumTracks(albumId).map { row ->
                Child(
                    id = row.trackId,
                    title = row.title,
                    artist = row.artist,
                    album = row.album,
                    coverArtId = row.coverArtId ?: albumId,
                    duration = row.duration,
                    track = row.track,
                    discNumber = row.disc,
                    albumId = albumId,
                )
            }
        }
    }

    private fun CachedAlbumEntryEntity.toAlbumId3(): AlbumID3 = AlbumID3().apply {
        id = albumId
        name = this@toAlbumId3.name
        artist = this@toAlbumId3.artist
        artistId = this@toAlbumId3.artistId
        coverArtId = this@toAlbumId3.coverArtId
        songCount = this@toAlbumId3.songCount
        year = this@toAlbumId3.year
    }

    /**
     * Contenuto di una voce di "Cartelle", letto come fa il telefono:
     * - [ROOT_DIRECTORY_ID] → le music folder del server (`getMusicFolders`, la sezione cartelle di
     *   `LibraryFragment`), con il salto del livello quando la folder è una sola;
     * - ogni altro id → `getMusicDirectory`, che dà cartelle e brani veri (come `DirectoryFragment`).
     *
     * L'indice ID3 (`getIndexes`) resta solo come ripiego: elenca artisti, non cartelle, e usarlo
     * come sorgente principale faceva comparire l'elenco artisti al posto delle sottocartelle.
     */
    suspend fun directory(directoryId: String, refresh: Boolean = false): Directory {
        if (directoryId == ROOT_DIRECTORY_ID) return rootDirectory(refresh)
        if (!refresh) directoryCache[directoryId]?.let { return it }

        val client = requireClient()

        val read = readDirectory(client, directoryId)
        val directory = read?.takeIf { !it.children.isNullOrEmpty() }
            ?: indexDirectory(client, directoryId)
            ?: read
            ?: throw SubsonicException(ErrorKind.NOT_FOUND)

        directoryCache[directoryId] = directory
        return directory
    }

    /**
     * Primo livello delle "Cartelle": le music folder del server, come la sezione cartelle del
     * telefono.
     *
     * Se il server ne dichiara **una sola** si salta il livello e si restituisce direttamente il
     * suo contenuto (`getMusicDirectory`): chi ha una sola cartella di primo livello arriva subito
     * alle sottocartelle con i file. Nessun nome è cablato: la scelta dipende solo dal numero di
     * folder dichiarate. Con più folder si elencano; senza folder si usa la radice dell'indice.
     */
    private suspend fun rootDirectory(refresh: Boolean): Directory {
        if (!refresh) rootDirectoryCache?.let { return it }

        val client = requireClient()
        val folders = musicFolders(client, refresh)

        val directory = when {
            folders.size == 1 -> singleMusicFolder(client, folders.first())
            folders.size > 1 -> foldersDirectory(folders)
            else -> {
                Log.d(TAG, "No music folders declared, listing the server index")
                indexDirectory(client, null)
            }
        } ?: throw SubsonicException(ErrorKind.NOT_FOUND)

        rootDirectoryCache = directory
        return directory
    }

    /**
     * Contenuto dell'unica music folder del server: è il primo livello da mostrare.
     *
     * Due sorgenti, perché i server non concordano: `getMusicDirectory` sulla folder (gonic, che
     * espone l'albero vero) e, se è vuoto, le voci `children` di `getIndexes` per quella folder
     * (la via che usa la sezione cartelle del telefono). Così non compare mai una riga unica da
     * riaprire, e non si mostra un elenco che l'utente ha già.
     */
    private suspend fun singleMusicFolder(client: Subsonic, folder: MusicFolder): Directory? {
        val folderId = folder.id ?: return null
        val children = readDirectory(client, folderId)?.children.orEmpty()
            .ifEmpty { readIndexChildren(client, folderId) }

        if (children.isEmpty()) {
            // Server senza cartelle (navidrome): l'indice ID3 è l'unica sorgente.
            Log.w(TAG, "Music folder $folderId has no folders, listing the server index")
            return indexDirectory(client, folderId)
        }

        return Directory().apply {
            id = ROOT_DIRECTORY_ID
            name = folder.name
            this.children = children
        }
    }

    /** Elenco delle music folder come cartelle da aprire. */
    private fun foldersDirectory(folders: List<MusicFolder>): Directory? {
        val children = folders.mapNotNull { folder ->
            folder.id?.let { id -> Child(id = id, isDir = true, title = folder.name) }
        }
        if (children.isEmpty()) return null

        return Directory().apply {
            id = ROOT_DIRECTORY_ID
            this.children = children
        }
    }

    /**
     * Ripiego per le cartelle che il server non espone come directory (solo tag ID3): prima le
     * voci `children` dell'indice, che sono cartelle, poi gli artisti. `null` se è vuoto anche lui.
     */
    private suspend fun indexDirectory(client: Subsonic, directoryId: String?): Directory? {
        val children = readIndexChildren(client, directoryId)
            .ifEmpty { readIndexArtists(client, directoryId) }

        if (children.isEmpty()) return null

        return Directory().apply {
            id = directoryId
            this.children = children
        }
    }

    /** Music folder dichiarate dal server, lette una volta sola (in cache finché non si svuota). */
    private suspend fun musicFolders(client: Subsonic, refresh: Boolean): List<MusicFolder> {
        if (!refresh) musicFoldersCache?.let { return it }

        val folders = runCatching {
            client.browsingClient.getMusicFolders().await().requireResponse()
                .musicFolders?.musicFolders.orEmpty()
                .filter { it.id != null }
        }.getOrElse { error ->
            Log.d(TAG, "getMusicFolders failed: ${error.javaClass.simpleName}")
            emptyList()
        }

        // Un errore non si mette in cache: al prossimo tentativo si riprova il server.
        if (folders.isNotEmpty()) musicFoldersCache = folders
        return folders
    }

    private suspend fun readDirectory(client: Subsonic, directoryId: String): Directory? =
        runCatching {
            client.browsingClient.getMusicDirectory(directoryId).await().requireResponse().directory
        }.getOrElse { error ->
            Log.d(TAG, "getMusicDirectory($directoryId) failed: ${error.javaClass.simpleName}")
            null
        }

    private suspend fun readIndexChildren(client: Subsonic, musicFolderId: String?): List<Child> =
        runCatching {
            client.browsingClient.getIndexes(musicFolderId, null).await().requireResponse()
                .indexes?.children.orEmpty()
        }.getOrElse { error ->
            Log.d(TAG, "getIndexes children failed: ${error.javaClass.simpleName}")
            emptyList()
        }

    private suspend fun readIndexArtists(client: Subsonic, musicFolderId: String?): List<Child> =
        runCatching {
            client.browsingClient.getIndexes(musicFolderId, null).await().requireResponse()
                .indexes?.indices.orEmpty()
                .flatMap { index -> index.artists.orEmpty() }
                .mapNotNull { artist ->
                    artist.id?.let { id -> Child(id = id, isDir = true, title = artist.name) }
                }
        }.getOrElse { error ->
            Log.d(TAG, "getIndexes artists failed: ${error.javaClass.simpleName}")
            emptyList()
        }

    suspend fun playlists(refresh: Boolean = false): List<Playlist> {
        if (!refresh) playlistsCache?.let { return it }

        val client = requireClient()
        val body = client.playlistClient.getPlaylists().await().requireResponse()
        val playlists = body.playlists?.playlists.orEmpty()
        playlistsCache = playlists
        return playlists
    }

    suspend fun playlist(playlistId: String, refresh: Boolean = false): PlaylistWithSongs {
        if (!refresh) playlistCache[playlistId]?.let { return it }

        val client = requireClient()
        val body = client.playlistClient.getPlaylist(playlistId).await().requireResponse()
        val playlist = body.playlist ?: throw SubsonicException(ErrorKind.NOT_FOUND)
        playlistCache[playlistId] = playlist
        return playlist
    }

    suspend fun favorites(refresh: Boolean = false): Starred2 {
        if (!refresh) favoritesCache?.let { return it }

        val client = requireClient()
        val body = client.albumSongListClient.getStarred2().await().requireResponse()
        val starred = body.starred2 ?: Starred2()
        favoritesCache = starred
        return starred
    }

    suspend fun search(query: String): SearchResult3 {
        val client = requireClient()
        val body = client.searchingClient
            .search3(query, SONG_LIMIT, ALBUM_LIMIT, ARTIST_LIMIT)
            .await()
            .requireResponse()

        val result = body.searchResult3 ?: SearchResult3()
        searchCache[query] = result
        return result
    }

    suspend fun pingInfo(): ServerInfo {
        val client = requireClient()
        val body = client.systemClient.ping().await().requireResponse()
        return ServerInfo(
            version = body.version,
            type = body.type,
            openSubsonic = body.openSubsonic == true,
        )
    }

    /**
     * Verifica le credenziali con timeout brevi (8/10 s) prima di salvare la sessione.
     * Ripete il flusso di `SystemRepository.checkUserCredential` del telefono.
     */
    suspend fun verify(
        normalizedUrl: String,
        username: String,
        plainPassword: String,
        lowSecurity: Boolean,
    ): VerifiedSession {
        val passwordForRequest = if (lowSecurity) passwordHexEncoding(plainPassword) else plainPassword

        val preferences = SubsonicPreferences().apply {
            serverUrl = normalizedUrl
            this.username = username
            clientName = WearSubsonic.CLIENT_NAME
            setAuthentication(passwordForRequest, null, null, lowSecurity)
        }
        val subsonic = Subsonic(preferences)

        val service = try {
            Retrofit.Builder()
                .baseUrl(subsonic.url)
                .client(
                    OkHttpClient.Builder()
                        .connectTimeout(VERIFY_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        .readTimeout(VERIFY_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        .build()
                )
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(SystemService::class.java)
        } catch (exception: Exception) {
            throw SubsonicException(ErrorKind.SERVER, detail = exception.message, cause = exception)
        }

        val body = service.ping(subsonic.params).await().requireResponse()
        val authentication = preferences.authentication
            ?: throw SubsonicException(ErrorKind.UNKNOWN, detail = "Missing authentication")

        val session = SessionStore.Session(
            serverUrl = normalizedUrl,
            username = username,
            password = if (lowSecurity) passwordForRequest else null,
            token = authentication.token,
            salt = authentication.salt,
            lowSecurity = lowSecurity,
            displayName = SessionStore.hostOf(normalizedUrl),
        )

        return VerifiedSession(
            session = session,
            serverInfo = ServerInfo(body.version, body.type, body.openSubsonic == true),
        )
    }

    private fun requireClient(): Subsonic =
        wearSubsonic.client() ?: throw SubsonicException(ErrorKind.AUTH, detail = "No session")

    private fun ApiResponse.requireResponse(): SubsonicResponse {
        val body = subsonicResponse ?: throw SubsonicException(ErrorKind.SERVER)
        if (body.status == ResponseStatus.FAILED) {
            throw SubsonicException(
                kind = kindForSubsonicCode(body.error?.code),
                code = body.error?.code,
                detail = body.error?.message,
            )
        }
        return body
    }

    private suspend fun Call<ApiResponse>.await(): ApiResponse =
        suspendCancellableCoroutine { continuation ->
            enqueue(object : Callback<ApiResponse> {
                override fun onResponse(call: Call<ApiResponse>, response: Response<ApiResponse>) {
                    if (!response.isSuccessful) {
                        continuation.resumeWithException(
                            SubsonicException(
                                kind = kindForHttpCode(response.code()),
                                code = response.code(),
                                detail = response.message(),
                            )
                        )
                        return
                    }

                    val body = response.body()
                    if (body == null) {
                        continuation.resumeWithException(SubsonicException(ErrorKind.SERVER))
                        return
                    }
                    _reachable.value = true
                    continuation.resume(body)
                }

                override fun onFailure(call: Call<ApiResponse>, throwable: Throwable) {
                    val exception = throwable.toSubsonicException()
                    if (exception.kind == ErrorKind.NETWORK || exception.kind == ErrorKind.TLS) {
                        _reachable.value = false
                    }
                    continuation.resumeWithException(exception)
                }
            })

            continuation.invokeOnCancellation { cancel() }
        }

    private fun Throwable.toSubsonicException(): SubsonicException = when {
        this is SubsonicException -> this
        this is SSLException -> SubsonicException(ErrorKind.TLS, detail = message, cause = this)
        this is IOException -> SubsonicException(ErrorKind.NETWORK, detail = message, cause = this)
        else -> SubsonicException(ErrorKind.UNKNOWN, detail = message, cause = this)
    }

    private fun kindForSubsonicCode(code: Int?): ErrorKind = when (code) {
        40, 41, 42, 43, 44 -> ErrorKind.AUTH
        50, 60 -> ErrorKind.FORBIDDEN
        70 -> ErrorKind.NOT_FOUND
        else -> ErrorKind.SERVER
    }

    private fun kindForHttpCode(code: Int): ErrorKind = when (code) {
        401 -> ErrorKind.AUTH
        403 -> ErrorKind.FORBIDDEN
        404 -> ErrorKind.NOT_FOUND
        in 500..599 -> ErrorKind.SERVER
        else -> ErrorKind.UNKNOWN
    }

    companion object {
        private const val TAG = "MusicRepository"

        /** Prefisso delle liste "album di un artista": `artist:<id>`. */
        private const val ARTIST_SORT_PREFIX = "artist:"

        /** Tetto per ordinamento e per artista: un watch non deve crescere oltre poche centinaia. */
        private const val ALBUM_CACHE_LIMIT = 200

        /** Dettagli album (con brani) conservati: i più vecchi si scartano con i loro brani. */
        private const val ALBUM_DETAIL_LIMIT = 80

        const val PAGE_SIZE = 50
        private const val ARTIST_LIMIT = 5
        private const val ALBUM_LIMIT = 10
        private const val SONG_LIMIT = 20
        private const val VERIFY_CONNECT_TIMEOUT_SECONDS = 8L
        private const val VERIFY_READ_TIMEOUT_SECONDS = 10L
    }
}
