package com.cappielloantonio.tempo.wear.download

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Metadati di un brano scaricato, serializzati in `DownloadRequest.data`.
 *
 * Servono a ricostruire album e coda **senza rete**: il watch deve poter mostrare e riprodurre i
 * download anche quando il server non risponde, quindi titolo, artista, album, durata e indice del
 * brano non possono vivere solo nella cache HTTP o nel repository Subsonic.
 *
 * `data` è l'unico campo libero persistito da Media3 insieme al download: meglio di un secondo
 * database (che andrebbe migrato) per una manciata di campi. I campi sono URL-encoded così il
 * separatore non può comparire nei titoli.
 */
data class DownloadMeta(
    val albumId: String?,
    val albumName: String?,
    val coverArtId: String?,
    val title: String?,
    val artist: String?,
    val durationMs: Long,
    val trackIndex: Int,
) {

    fun encode(): ByteArray =
        listOf(
            albumId.orEmpty(),
            albumName.orEmpty(),
            coverArtId.orEmpty(),
            title.orEmpty(),
            artist.orEmpty(),
            durationMs.toString(),
            trackIndex.toString(),
        ).joinToString(SEPARATOR) { URLEncoder.encode(it, CHARSET) }
            .toByteArray(Charsets.UTF_8)

    companion object {
        private const val SEPARATOR = "|"
        private const val CHARSET = "UTF-8"
        private const val FIELD_COUNT = 7

        fun decode(data: ByteArray?): DownloadMeta? {
            if (data == null || data.isEmpty()) return null

            val parts = String(data, Charsets.UTF_8).split(SEPARATOR)
            if (parts.size < FIELD_COUNT) return null

            fun field(index: Int): String? =
                runCatching { URLDecoder.decode(parts[index], CHARSET) }.getOrNull()?.takeIf { it.isNotEmpty() }

            return DownloadMeta(
                albumId = field(0),
                albumName = field(1),
                coverArtId = field(2),
                title = field(3),
                artist = field(4),
                durationMs = field(5)?.toLongOrNull() ?: 0L,
                trackIndex = field(6)?.toIntOrNull() ?: 0,
            )
        }
    }
}
