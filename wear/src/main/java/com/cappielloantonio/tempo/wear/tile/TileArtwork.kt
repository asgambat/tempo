package com.cappielloantonio.tempo.wear.tile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.cappielloantonio.tempo.wear.container
import com.cappielloantonio.tempo.wear.playback.QueueTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Collections
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Copertina del tile (piano 016, F3).
 *
 * ProtoLayout accetta immagini inline sia in pixel grezzi sia **compresse** (WebP/PNG) quando il
 * formato non è specificato. Si usa il WebP: pochi KB invece dei ~36 KB dell'ARGB grezzo, quindi
 * la risposta del tile resta piccola e veloce da serializzare.
 *
 * Regola importante: la richiesta del tile **non fa mai rete**. Il sistema ha un timeout breve e
 * una copertina non ancora in cache non deve mai bloccare (o far fallire) il layout. Il download
 * avviene in background con [prefetch], chiamato dal `WearPlaybackService` a ogni cambio brano;
 * quando finisce forza un aggiornamento del tile.
 *
 * Cache: memoria (ultime [MEMORY_ENTRIES] copertine) + disco in WebP sotto `cacheDir`, con la
 * stessa scadenza di [com.cappielloantonio.tempo.wear.provider.WearArtworkProvider].
 */
object TileArtwork {

    /** Byte WebP e dimensioni native dell'immagine compressa. */
    data class Data(val bytes: ByteArray, val width: Int, val height: Int)

    private val memory = object : LruCache<String, Data>(MEMORY_ENTRIES) {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Solo cache (memoria + disco): nessuna rete, nessuna attesa lunga. Se la copertina non c'è
     * ancora il tile mostra l'icona musicale; [prefetch] la preparerà e aggiornerà il tile.
     */
    suspend fun load(context: Context, track: QueueTrack): Data? {
        val source = sourceOf(track) ?: return null
        memory.get(source.key)?.let { return it }

        return withContext(Dispatchers.IO) {
            val cached = readDisk(context, source.key) ?: return@withContext null
            val data = boundsOf(cached) ?: return@withContext null
            memory.put(source.key, data)
            data
        }
    }

    /**
     * Scarica/elabora la copertina in background e, al termine, forza l'aggiornamento del tile.
     * Chiamata dal servizio a ogni transizione: qui la rete è ammessa, fuori dalla richiesta tile.
     */
    fun prefetch(context: Context, track: QueueTrack) {
        val source = sourceOf(track) ?: return
        if (memory.get(source.key) != null) return
        if (!inFlight.add(source.key)) return

        val appContext = context.applicationContext
        scope.launch {
            try {
                val data = runCatching { fetch(appContext, source) }.getOrNull()
                if (data != null) {
                    memory.put(source.key, data)
                    TileUpdater.request(appContext, force = true)
                }
            } finally {
                inFlight.remove(source.key)
            }
        }
    }

    /** Logout: la cache non deve sopravvivere alla sessione. */
    fun clear(context: Context) {
        memory.evictAll()
        val appContext = context.applicationContext
        scope.launch {
            runCatching { File(appContext.cacheDir, CACHE_DIRECTORY).deleteRecursively() }
        }
    }

    private data class Source(
        val key: String,
        val coverArtId: String?,
        val localPath: String?,
    )

    private fun sourceOf(track: QueueTrack): Source? {
        track.localArtworkPath?.takeIf { it.isNotBlank() }?.let {
            return Source(key = "local:$it", coverArtId = null, localPath = it)
        }
        track.coverArtId?.takeIf { it.isNotBlank() }?.let {
            return Source(key = "cover:$it", coverArtId = it, localPath = null)
        }
        return null
    }

    private fun fetch(context: Context, source: Source): Data? {
        val original = source.localPath?.let { path ->
            runCatching { File(path).readBytes() }.getOrNull()
        } ?: download(context, source.coverArtId) ?: return null

        val data = process(original) ?: return null
        writeDisk(context, source.key, data.bytes)
        return data
    }

    private fun process(bytes: ByteArray): Data? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (bitmap.config != Bitmap.Config.ARGB_8888) {
            val converted = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            bitmap.recycle()
            bitmap = converted ?: return null
        }

        val scaled = scale(bitmap)
        if (scaled !== bitmap) bitmap.recycle()

        val width = scaled.width
        val height = scaled.height
        val output = ByteArrayOutputStream()
        val compressed = scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, output)
        scaled.recycle()
        if (!compressed) return null

        val webp = output.toByteArray()
        if (webp.isEmpty()) return null
        return Data(bytes = webp, width = width, height = height)
    }

    /** Legge solo le dimensioni dal WebP già in cache, senza decodificare i pixel. */
    private fun boundsOf(bytes: ByteArray): Data? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return Data(bytes = bytes, width = bounds.outWidth, height = bounds.outHeight)
    }

    private fun scale(bitmap: Bitmap): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= MAX_SIZE) return bitmap

        val ratio = MAX_SIZE.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
            (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
            true,
        )
    }

    private fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (max(width, height) / (sample * 2) >= MAX_SIZE) sample *= 2
        return sample
    }

    private fun download(context: Context, coverArtId: String?): ByteArray? {
        if (coverArtId.isNullOrBlank()) return null
        val url = context.container().subsonic.coverUrl(coverArtId, REQUEST_SIZE) ?: return null

        return runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
            }

            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                connection.inputStream.use { it.readBytes() }
            } finally {
                connection.disconnect()
            }
        }.onFailure {
            // L'eccezione può contenere l'URL con le credenziali: si logga solo il fatto.
            Log.w(TAG, "Unable to fetch tile artwork")
        }.getOrNull()
    }

    private fun readDisk(context: Context, key: String): ByteArray? {
        val file = fileFor(context, key)
        if (!file.exists() || file.length() == 0L) return null
        if (System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS) {
            file.delete()
            return null
        }
        return runCatching { file.readBytes() }.getOrNull()
    }

    private fun writeDisk(context: Context, key: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return

        runCatching {
            val file = fileFor(context, key)
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, "${file.name}.tmp")
            temporary.writeBytes(bytes)
            if (!temporary.renameTo(file)) temporary.delete()
        }
    }

    private fun fileFor(context: Context, key: String): File {
        val directory = File(context.cacheDir, CACHE_DIRECTORY).apply { mkdirs() }
        return File(directory, "${sha256(key)}.webp")
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private const val TAG = "TileArtwork"
    private const val CACHE_DIRECTORY = "tile-artwork"
    private const val MEMORY_ENTRIES = 8
    private const val MAX_SIZE = 96
    private const val REQUEST_SIZE = 320
    private const val TIMEOUT_MS = 3_000
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val WEBP_QUALITY = 85
}
