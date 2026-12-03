package com.cappielloantonio.tempo.wear.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import java.io.File
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.cappielloantonio.tempo.subsonic.models.Child
import com.cappielloantonio.tempo.wear.data.WearSubsonic
import com.cappielloantonio.tempo.wear.db.QueueItemEntity
import com.cappielloantonio.tempo.wear.db.RecentPlayEntity

/**
 * Un brano della coda, indipendente dal DTO del server e dalle righe di Room.
 * Non contiene URL: la sorgente si risolve al momento con [QueueItemResolver].
 */
data class QueueTrack(
    val mediaId: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val coverArtId: String?,
    val durationMs: Long,
    /** Percorso della copia locale (Fase 3b): se presente il brano si legge da `file://`. */
    val localPath: String? = null,
    val localArtworkPath: String? = null,
) {
    companion object {
        fun from(child: Child): QueueTrack = QueueTrack(
            mediaId = child.id,
            title = child.title ?: child.album,
            artist = child.artist ?: child.album,
            album = child.album,
            coverArtId = child.coverArtId ?: child.albumId,
            durationMs = (child.duration ?: 0) * 1000L,
        )

        fun from(entity: QueueItemEntity): QueueTrack = QueueTrack(
            mediaId = entity.mediaId,
            title = entity.title,
            artist = entity.artist,
            album = entity.album,
            coverArtId = entity.coverArtId,
            durationMs = entity.durationMs,
            localPath = entity.localPath,
            localArtworkPath = entity.localArtworkPath,
        )

        fun from(entity: RecentPlayEntity): QueueTrack = QueueTrack(
            mediaId = entity.mediaId,
            title = entity.title,
            artist = entity.artist,
            album = entity.album,
            coverArtId = entity.coverArtId,
            durationMs = entity.durationMs,
        )
    }
}

/**
 * Costruisce i [MediaItem] della sessione.
 *
 * Regola di sicurezza: `streamUrl` contiene `u`/`t`/`s`, quindi non viene mai scritto nei metadati
 * né nella coda persistita — l'URI resta nel `LocalConfiguration` dell'item e l'artwork passa da un
 * `content://` senza credenziali ([WearArtworkProvider]).
 */
class QueueItemResolver(
    private val subsonic: WearSubsonic,
    private val applicationId: String,
) {

    fun toMediaItem(track: QueueTrack): MediaItem? {
        val uri = track.localPath?.let { Uri.fromFile(File(it)) }
            ?: subsonic.streamUrl(track.mediaId)?.let(Uri::parse)
            ?: return null

        return MediaItem.Builder()
            .setMediaId(track.mediaId)
            .setUri(uri)
            .setMediaMetadata(metadataFor(track))
            .build()
    }

    fun toMediaItem(entity: QueueItemEntity): MediaItem? = toMediaItem(QueueTrack.from(entity))

    fun toMediaItem(entity: RecentPlayEntity): MediaItem? = toMediaItem(QueueTrack.from(entity))

    fun toTrack(item: MediaItem?): QueueTrack? {
        if (item == null) return null
        val mediaId = item.mediaId.takeIf { it.isNotEmpty() } ?: return null
        val metadata = item.mediaMetadata
        val extras = metadata.extras

        return QueueTrack(
            mediaId = mediaId,
            title = metadata.title?.toString(),
            artist = metadata.artist?.toString(),
            album = metadata.albumTitle?.toString(),
            coverArtId = extras?.getString(KEY_COVER_ART_ID),
            durationMs = extras?.getLong(KEY_DURATION_MS) ?: 0L,
            localPath = extras?.getString(KEY_LOCAL_PATH),
            localArtworkPath = extras?.getString(KEY_LOCAL_ARTWORK_PATH),
        )
    }

    /** I file locali (download, import) delle Fasi 3/3b avranno `remote = false`. */
    fun isRemote(item: MediaItem?): Boolean =
        item?.mediaMetadata?.extras?.getBoolean(KEY_REMOTE) ?: true

    private fun metadataFor(track: QueueTrack): MediaMetadata =
        MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(artworkUri(track))
            .setDurationMs(if (track.durationMs > 0) track.durationMs else C.TIME_UNSET)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(
                Bundle().apply {
                    putString(KEY_COVER_ART_ID, track.coverArtId)
                    putLong(KEY_DURATION_MS, track.durationMs)
                    putBoolean(KEY_REMOTE, track.localPath == null)
                    track.localPath?.let { putString(KEY_LOCAL_PATH, it) }
                    track.localArtworkPath?.let { putString(KEY_LOCAL_ARTWORK_PATH, it) }
                }
            )
            .build()

    private fun artworkUri(track: QueueTrack): Uri? {
        track.localArtworkPath?.let { path -> return Uri.fromFile(File(path)) }

        val id = track.coverArtId?.takeIf { it.isNotBlank() } ?: return null
        return Uri.parse("content://$applicationId.artwork/${Uri.encode(id)}")
    }

    companion object {
        const val KEY_COVER_ART_ID = "wear.coverArtId"
        const val KEY_DURATION_MS = "wear.durationMs"
        const val KEY_REMOTE = "wear.remote"
        const val KEY_LOCAL_PATH = "wear.localPath"
        const val KEY_LOCAL_ARTWORK_PATH = "wear.localArtworkPath"
    }
}
