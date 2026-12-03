package com.cappielloantonio.tempo.wear.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.cappielloantonio.tempo.wear.container
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Espone le copertine della notifica come `content://<applicationId>.artwork/<coverArtId>`.
 *
 * La notifica (e l'ongoing activity creata dal sistema) non possono caricare un `Bitmap`, e l'URL
 * di `getCoverArt` contiene `u`/`t`/`s`: senza questo provider l'artwork sparirebbe o porterebbe le
 * credenziali nel sistema. Le immagini si scaricano una volta sola e restano in cache su disco.
 *
 * `openFile` viene chiamato dal sistema su un thread di binder, quindi il download bloccante qui non
 * tocca il main thread dell'app.
 */
class WearArtworkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") return null

        val context = context ?: return null
        val coverArtId = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: return null

        val file = cachedFile(context, coverArtId) ?: download(context, coverArtId) ?: return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun cachedFile(context: Context, coverArtId: String): File? {
        val file = fileFor(context, coverArtId)
        if (!file.exists() || file.length() == 0L) return null
        if (System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS) return null
        return file
    }

    private fun download(context: Context, coverArtId: String): File? {
        val url = context.container().subsonic.coverUrl(coverArtId, ARTWORK_SIZE) ?: return null
        val file = fileFor(context, coverArtId)
        val temporary = File(file.parentFile, "${file.name}.tmp")

        return runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TimeUnit.SECONDS.toMillis(CONNECT_TIMEOUT_SECONDS).toInt()
                readTimeout = TimeUnit.SECONDS.toMillis(READ_TIMEOUT_SECONDS).toInt()
                instanceFollowRedirects = true
            }

            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                connection.inputStream.use { input ->
                    temporary.outputStream().use { output -> input.copyTo(output) }
                }
                if (temporary.renameTo(file)) file else null
            } finally {
                connection.disconnect()
            }
        }.onFailure { error ->
            Log.w(TAG, "Unable to fetch artwork", error)
        }.getOrNull()
    }

    private fun fileFor(context: Context, coverArtId: String): File {
        val directory = File(context.cacheDir, CACHE_DIRECTORY).apply { mkdirs() }
        return File(directory, "${coverArtId.hashCode().toUInt().toString(16)}.img")
    }

    private companion object {
        const val TAG = "WearArtworkProvider"
        const val CACHE_DIRECTORY = "artwork"
        const val ARTWORK_SIZE = 300
        const val CONNECT_TIMEOUT_SECONDS = 8L
        const val READ_TIMEOUT_SECONDS = 10L
        const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    }
}
