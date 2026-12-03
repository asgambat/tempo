package com.cappielloantonio.tempo.wear.download

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.cappielloantonio.tempo.subsonic.models.AlbumWithSongsID3
import com.cappielloantonio.tempo.wear.data.WearPreferences
import com.cappielloantonio.tempo.wear.data.WearSubsonic
import com.cappielloantonio.tempo.wear.playback.QueueTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Esito delle azioni dell'utente: l'unica cosa che la UI deve tradurre in testo. */
enum class DownloadError {
    NO_SESSION,
    NO_SPACE,
    NO_TRACKS,
    IO,
    NO_NETWORK,
    NO_WIFI,
    LOW_BATTERY,
    LARGE_ON_MOBILE,
}

data class DownloadedAlbum(
    val albumId: String,
    val title: String,
    val coverArtId: String?,
    val trackCount: Int,
    val sizeBytes: Long,
    val downloadedAt: Long,
    val pinned: Boolean,
)

data class ActiveDownload(
    val albumId: String,
    val title: String,
    val percent: Int,
    val paused: Boolean,
    val failed: Boolean,
)

data class DownloadsUiState(
    val loading: Boolean = true,
    val albums: List<DownloadedAlbum> = emptyList(),
    val active: List<ActiveDownload> = emptyList(),
    val usedBytes: Long = 0L,
    val limitBytes: Long = WearPreferences.DEFAULT_LIMIT_BYTES,
    val limitGb: Int = WearPreferences.DEFAULT_LIMIT_GB,
    val freeBytes: Long = 0L,
    /** Spazio della cache di streaming: voce separata dal tetto dei download. */
    val cacheBytes: Long = 0L,
    val downloadedMediaIds: Set<String> = emptySet(),
    val activePaused: Boolean = false,
    val notice: DownloadError? = null,
)

/**
 * Download offline del watch: Media3 `DownloadManager` + file originali (piano 010 Q7).
 *
 * Regole:
 * - la coda dei download vive nell'indice di Media3, l'app non tiene contatori a mano;
 * - **un solo download alla volta** (`WearDownloadUtil`), ripresa quando l'app torna in primo piano;
 * - i metadati del brano viaggiano in `DownloadRequest.data` ([DownloadMeta]) per poter mostrare e
 *   riprodurre un album senza rete;
 * - sfratto **solo** oltre il tetto configurato e solo su album completati, mai su quelli con pin,
 *   in coda o in riproduzione (piano 010 §13.4).
 */
@OptIn(UnstableApi::class)
class DownloadRepository(
    context: Context,
    private val subsonic: WearSubsonic,
    private val preferences: WearPreferences,
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val manager: DownloadManager? = runCatching {
        WearDownloadUtil.downloadManager(appContext)
    }.onFailure {
        Log.e(TAG, "DownloadManager unavailable", it)
    }.getOrNull()

    @Volatile
    private var lastDownloads: List<Download> = emptyList()

    private val _state = MutableStateFlow(DownloadsUiState())
    val state: StateFlow<DownloadsUiState> = _state.asStateFlow()

    private val listener = object : DownloadManager.Listener {

        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?,
        ) {
            if (finalException != null) {
                Log.e(TAG, "Download failed: ${download.request.id} state=${download.state}", finalException)
            }
            refresh()
            if (download.state == Download.STATE_COMPLETED) evictIfNeeded()
        }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
            refresh()
        }

        override fun onInitialized(downloadManager: DownloadManager) {
            refresh()
        }

        override fun onIdle(downloadManager: DownloadManager) {
            refresh()
            evictIfNeeded()
        }
    }

    init {
        manager?.let {
            it.addListener(listener)
            // I download in coda prima di un riavvio riprendono all'apertura dell'app, ma non con
            // la batteria sotto il 15% e senza caricatore: si mettono in pausa, mai annullati.
            if (DeviceConditions.shouldPauseForBattery(appContext)) {
                DownloadService.sendPauseDownloads(appContext, WearDownloadService::class.java, false)
            } else {
                it.resumeDownloads()
            }
        }
        refresh()
    }

    fun refresh() {
        scope.launch {
            val downloads = withContext(Dispatchers.IO) { readDownloads() }
            publish(downloads)
        }
    }

    private var pendingMeteredAlbum: AlbumWithSongsID3? = null

    /** L'utente ha accettato il download grande su rete a consumo. */
    fun confirmMeteredDownload(): DownloadError? {
        val album = pendingMeteredAlbum ?: return null
        return downloadAlbum(album, allowMetered = true)
    }

    /** Accoda un album intero. Restituisce `null` se i download sono partiti. */
    fun downloadAlbum(album: AlbumWithSongsID3, allowMetered: Boolean = false): DownloadError? {
        val songs = album.songs.orEmpty().filter { !it.id.isNullOrBlank() }
        if (songs.isEmpty()) return notice(DownloadError.NO_TRACKS)

        val albumId = album.id ?: songs.first().id ?: return notice(DownloadError.NO_TRACKS)
        if (subsonic.client() == null) return notice(DownloadError.NO_SESSION)

        val estimate = songs.sumOf { song ->
            song.size?.takeIf { it > 0L } ?: ESTIMATE_PER_TRACK_BYTES
        }
        if (estimate + SPACE_MARGIN_BYTES > freeBytes()) return notice(DownloadError.NO_SPACE)

        if (!DeviceConditions.isOnline(appContext)) return notice(DownloadError.NO_NETWORK)
        if (DeviceConditions.shouldPauseForBattery(appContext)) return notice(DownloadError.LOW_BATTERY)

        if (DeviceConditions.isMetered(appContext)) {
            if (preferences.wifiOnly) return notice(DownloadError.NO_WIFI)
            if (!allowMetered && estimate > METERED_WARNING_BYTES) {
                pendingMeteredAlbum = album
                return notice(DownloadError.LARGE_ON_MOBILE)
            }
        }

        pendingMeteredAlbum = null

        songs.forEachIndexed { index, song ->
            val mediaId = song.id ?: return@forEachIndexed
            val streamUrl = subsonic.streamUrl(mediaId) ?: return notice(DownloadError.NO_SESSION)

            val meta = DownloadMeta(
                albumId = albumId,
                albumName = album.name,
                coverArtId = album.coverArtId ?: song.coverArtId,
                title = song.title ?: song.album,
                artist = song.artist ?: album.artist,
                durationMs = (song.duration ?: 0) * 1000L,
                trackIndex = index,
            )

            val request = DownloadRequest.Builder(mediaId, Uri.parse(streamUrl))
                // Chiave stabile: la cache dei download resta valida anche quando il token cambia.
                .setCustomCacheKey(mediaId)
                .setData(meta.encode())
                .build()

            runCatching {
                DownloadService.sendAddDownload(appContext, WearDownloadService::class.java, request, false)
            }.onFailure {
                Log.e(TAG, "Could not enqueue download", it)
                return notice(DownloadError.IO)
            }
        }

        notice(null)
        refresh()
        return null
    }

    fun removeAlbum(albumId: String) {
        val downloadManager = manager ?: return

        scope.launch {
            val downloads = withContext(Dispatchers.IO) { readDownloads() }
            withContext(Dispatchers.IO) {
                downloads.forEach { download ->
                    val meta = DownloadMeta.decode(download.request.data)
                    val belongs = meta?.albumId == albumId || download.request.id == albumId
                    if (!belongs) return@forEach
                    runCatching { downloadManager.removeDownload(download.request.id) }
                        .onFailure { Log.e(TAG, "Could not remove download", it) }
                }
            }
            preferences.clearLastUsed(albumId)
            refresh()
        }
    }

    fun removeAll() {
        runCatching {
            DownloadService.sendRemoveAllDownloads(appContext, WearDownloadService::class.java, false)
        }.onFailure { Log.e(TAG, "Could not remove all downloads", it) }

        preferences.clearDownloadState()
        refresh()
    }

    fun pauseAll() {
        runCatching {
            DownloadService.sendPauseDownloads(appContext, WearDownloadService::class.java, false)
        }.onFailure { Log.e(TAG, "Could not pause downloads", it) }
    }

    fun resumeAll() {
        runCatching {
            DownloadService.sendResumeDownloads(appContext, WearDownloadService::class.java, false)
        }.onFailure { Log.e(TAG, "Could not resume downloads", it) }
    }

    fun setPinned(albumId: String, pinned: Boolean) {
        preferences.setPinned(albumId, pinned)
        refresh()
    }

    fun clearNotice() {
        _state.value = _state.value.copy(notice = null)
    }

    /**
     * Registra l'ascolto di un brano scaricato: è il dato su cui si basa la LRU. Chiamato dal
     * servizio al cambio brano, quindi resta valido anche quando il download non parte dalla UI.
     */
    fun markPlayed(mediaId: String?) {
        val id = mediaId ?: return
        val download = lastDownloads.firstOrNull {
            it.request.id == id && it.state == Download.STATE_COMPLETED
        } ?: return

        val albumId = DownloadMeta.decode(download.request.data)?.albumId ?: return
        preferences.setLastUsed(albumId, System.currentTimeMillis())
    }

    /** Coda dell'album scaricato, pronta per il player anche senza rete. */
    fun tracks(albumId: String): List<QueueTrack> =
        lastDownloads
            .asSequence()
            .filter { it.state == Download.STATE_COMPLETED }
            .mapNotNull { download ->
                val meta = DownloadMeta.decode(download.request.data) ?: return@mapNotNull null
                if (meta.albumId != albumId) return@mapNotNull null

                QueueTrack(
                    mediaId = download.request.id,
                    title = meta.title,
                    artist = meta.artist,
                    album = meta.albumName,
                    coverArtId = meta.coverArtId,
                    durationMs = meta.durationMs,
                ) to meta.trackIndex
            }
            .sortedBy { it.second }
            .map { it.first }
            .toList()

    /**
     * Sfratto LRU, solo oltre il tetto dei download: gli album protetti ([protectedMediaIds] è la
     * coda corrente) e quelli con pin non vengono mai toccati.
     */
    fun evictIfNeeded(protectedMediaIds: Set<String> = emptySet()) {
        if (!preferences.autoEvict) return

        scope.launch {
            val downloads = withContext(Dispatchers.IO) { readDownloads() }
            var used = downloads.sumOf(::sizeOf)
            val limit = preferences.downloadLimitBytes
            if (used <= limit) return@launch

            val albumByMedia = downloads.associate { download ->
                download.request.id to DownloadMeta.decode(download.request.data)?.albumId
            }
            val protectedAlbums = protectedMediaIds.mapNotNull { albumByMedia[it] }.toSet()

            val completedByAlbum = downloads
                .filter { it.state == Download.STATE_COMPLETED }
                .groupBy { download ->
                    DownloadMeta.decode(download.request.data)?.albumId ?: download.request.id
                }

            val candidates = completedByAlbum
                .filterKeys { it !in protectedAlbums && !preferences.isPinned(it) }
                .map { (albumId, group) ->
                    albumId to (preferences.lastUsed(albumId) ?: group.minOf { it.updateTimeMs })
                }
                .sortedBy { it.second }

            val downloadManager = manager ?: return@launch

            withContext(Dispatchers.IO) {
                for ((albumId, _) in candidates) {
                    if (used <= limit) break

                    completedByAlbum[albumId].orEmpty().forEach { download ->
                        runCatching { downloadManager.removeDownload(download.request.id) }
                            .onFailure { Log.e(TAG, "Could not evict download", it) }
                        used -= sizeOf(download)
                    }
                    preferences.clearLastUsed(albumId)
                    Log.i(TAG, "Evicted downloads: album $albumId")
                }
            }

            refresh()
        }
    }

    private fun readDownloads(): List<Download> {
        val downloadManager = manager ?: return emptyList()

        return runCatching {
            downloadManager.downloadIndex.getDownloads().use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.download)
                }
            }
        }.onFailure {
            Log.e(TAG, "Download index unavailable", it)
        }.getOrDefault(emptyList())
    }

    private fun publish(downloads: List<Download>) {
        lastDownloads = downloads

        val groups = LinkedHashMap<String, MutableList<Download>>()
        downloads.forEach { download ->
            val albumId = DownloadMeta.decode(download.request.data)?.albumId ?: download.request.id
            groups.getOrPut(albumId) { mutableListOf() }.add(download)
        }

        val albums = mutableListOf<DownloadedAlbum>()
        val active = mutableListOf<ActiveDownload>()
        var used = 0L

        groups.forEach { (albumId, group) ->
            used += group.sumOf(::sizeOf)
            val meta = DownloadMeta.decode(group.first().request.data)
            val completed = group.filter { it.state == Download.STATE_COMPLETED }

            if (completed.size == group.size && completed.isNotEmpty()) {
                albums += DownloadedAlbum(
                    albumId = albumId,
                    title = meta?.albumName ?: completed.first().request.id,
                    coverArtId = meta?.coverArtId,
                    trackCount = completed.size,
                    sizeBytes = completed.sumOf(::sizeOf),
                    downloadedAt = completed.maxOf { it.updateTimeMs },
                    pinned = preferences.isPinned(albumId),
                )
            } else {
                val totalBytes = group.sumOf { it.contentLength.coerceAtLeast(0L) }
                val doneBytes = group.sumOf { it.bytesDownloaded.coerceAtLeast(0L) }

                active += ActiveDownload(
                    albumId = albumId,
                    title = meta?.albumName ?: group.first().request.id,
                    percent = if (totalBytes > 0L) {
                        ((doneBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                    } else {
                        0
                    },
                    paused = group.any { it.state == Download.STATE_STOPPED },
                    failed = group.any { it.state == Download.STATE_FAILED },
                )
            }
        }

        val free = freeBytes()
        val limitBytes = minOf(preferences.downloadLimitBytes, used + free)

        _state.value = DownloadsUiState(
            loading = false,
            albums = albums.sortedByDescending { it.downloadedAt },
            active = active,
            usedBytes = used,
            limitBytes = limitBytes,
            limitGb = preferences.downloadLimitGb,
            freeBytes = free,
            cacheBytes = cacheBytes(),
            downloadedMediaIds = downloads
                .filter { it.state == Download.STATE_COMPLETED }
                .map { it.request.id }
                .toSet(),
            activePaused = active.isNotEmpty() && active.all { it.paused },
            notice = _state.value.notice,
        )
    }

    private fun notice(error: DownloadError?): DownloadError? {
        if (error != null) Log.d(TAG, "Download blocked: $error")
        _state.value = _state.value.copy(notice = error)
        return error
    }

    /** Spazio disponibile per i download: libero reale meno la riserva di sistema. */
    private fun freeBytes(): Long = runCatching {
        val stat = StatFs(appContext.filesDir.absolutePath)
        val reserve = maxOf(RESERVE_MIN_BYTES, stat.totalBytes / 100 * RESERVE_PERCENT)
        (stat.availableBytes - reserve).coerceAtLeast(0L)
    }.getOrDefault(0L)

    private fun sizeOf(download: Download): Long =
        if (download.contentLength > 0L) download.contentLength else download.bytesDownloaded

    /** Cache di streaming: spazio reale dal `SimpleCache`, non un contatore tenuto a mano. */
    private fun cacheBytes(): Long = runCatching {
        WearDownloadUtil.streamingCache(appContext).cacheSpace
    }.getOrDefault(0L)

    private companion object {
        const val TAG = "WearDownloads"

        val ESTIMATE_PER_TRACK_BYTES = 5L * 1024L * 1024L
        val SPACE_MARGIN_BYTES = 200L * 1024L * 1024L

        /** Sopra questa stima, su rete a consumo, si chiede conferma prima di scaricare. */
        val METERED_WARNING_BYTES = 200L * 1024L * 1024L
        val RESERVE_MIN_BYTES = 1_500L * 1024L * 1024L
        const val RESERVE_PERCENT = 5
    }
}
