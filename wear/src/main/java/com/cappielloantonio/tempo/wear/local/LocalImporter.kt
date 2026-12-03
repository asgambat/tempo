package com.cappielloantonio.tempo.wear.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.db.LocalFileDao
import com.cappielloantonio.tempo.wear.db.LocalFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Un file da importare: [origin] serve solo a raccontare da dove è arrivato. */
data class ImportCandidate(val file: File, val origin: String?)

enum class ImportReject {
    EXTENSION,
    EMPTY,
    TOO_LARGE,
    UNREADABLE,
    NO_DURATION,
    NO_SPACE,
}

enum class ImportState { IMPORTED, REPLACED, ALREADY_PRESENT, REJECTED }

data class ImportOutcome(val state: ImportState, val reason: ImportReject? = null)

data class ImportSummary(
    val imported: Int = 0,
    val replaced: Int = 0,
    val alreadyPresent: Int = 0,
    val rejected: Int = 0,
)

/**
 * Import dei file audio copiati sul watch (`adb push` in `getExternalFilesDir("import")` o SAF).
 *
 * Regole del piano 012:
 * - l'app crea **solo copie** in `filesDir/local`, gli originali non vengono mai toccati;
 * - `localId = "local:" + SHA-256(primi 64 KiB + size)`, così un re-import non rompe la coda;
 * - un file alla volta, tag letti con `MediaMetadataRetriever` e artwork ridimensionata a 512 px;
 * - copia atomica `.tmp` → rename, così un'interruzione non lascia file a metà.
 */
class LocalImporter(
    context: Context,
    private val dao: LocalFileDao,
) {

    private val appContext = context.applicationContext

    /** Cartella di ingresso per `adb push`: area privata dell'app, nessun permesso richiesto. */
    fun adbCandidates(): List<ImportCandidate> {
        val root = appContext.getExternalFilesDir(IMPORT_DIRECTORY) ?: return emptyList()
        if (!root.isDirectory) return emptyList()

        return root.walkTopDown()
            .filter { it.isFile && extensionOf(it.name) in SUPPORTED_EXTENSIONS }
            .map { ImportCandidate(file = it, origin = it.absolutePath) }
            .toList()
    }

    /** Copia gli URI SAF in una directory di staging: dopo la copia la provenienza non conta più. */
    suspend fun stageUris(uris: List<Uri>): List<ImportCandidate> = withContext(Dispatchers.IO) {
        val staging = File(appContext.cacheDir, STAGING_DIRECTORY).apply {
            mkdirs()
            listFiles()?.forEach { it.delete() }
        }

        uris.mapNotNull { uri -> runCatching { stage(uri, staging) }.getOrNull() }
    }

    suspend fun importAll(
        candidates: List<ImportCandidate>,
        onProgress: (current: Int, total: Int, name: String) -> Unit = { _, _, _ -> },
    ): ImportSummary = withContext(Dispatchers.IO) {
        var imported = 0
        var replaced = 0
        var present = 0
        var rejected = 0

        candidates.forEachIndexed { index, candidate ->
            onProgress(index, candidates.size, candidate.file.name)

            val outcome = runCatching { importSingle(candidate) }
                .onFailure { Log.e(TAG, "Import failed for ${candidate.file.name}", it) }
                .getOrDefault(ImportOutcome(ImportState.REJECTED, ImportReject.UNREADABLE))

            when (outcome.state) {
                ImportState.IMPORTED -> imported++
                ImportState.REPLACED -> replaced++
                ImportState.ALREADY_PRESENT -> present++
                ImportState.REJECTED -> rejected++
            }
        }

        onProgress(candidates.size, candidates.size, "")
        ImportSummary(imported = imported, replaced = replaced, alreadyPresent = present, rejected = rejected)
    }

    private suspend fun importSingle(candidate: ImportCandidate): ImportOutcome {
        val file = candidate.file
        val extension = extensionOf(file.name)
        if (extension !in SUPPORTED_EXTENSIONS) return ImportOutcome(ImportState.REJECTED, ImportReject.EXTENSION)

        val size = file.length()
        if (size <= 0L) return ImportOutcome(ImportState.REJECTED, ImportReject.EMPTY)
        if (size > MAX_FILE_BYTES) return ImportOutcome(ImportState.REJECTED, ImportReject.TOO_LARGE)

        val fingerprint = fingerprint(file) ?: return ImportOutcome(ImportState.REJECTED, ImportReject.UNREADABLE)
        val localId = "$LOCAL_ID_PREFIX$fingerprint"

        val existing = runCatching { dao.byId(localId) }.getOrNull()
        if (existing != null && File(existing.path).exists()) {
            dao.insert(existing.copy(lastSeenAt = System.currentTimeMillis()))
            return ImportOutcome(ImportState.ALREADY_PRESENT)
        }

        val tags = readTags(file) ?: return ImportOutcome(ImportState.REJECTED, ImportReject.NO_DURATION)

        val destinationDirectory = File(appContext.filesDir, LOCAL_DIRECTORY).apply { mkdirs() }
        if (destinationDirectory.usableSpace < size + SPACE_MARGIN_BYTES) {
            return ImportOutcome(ImportState.REJECTED, ImportReject.NO_SPACE)
        }

        val destination = File(destinationDirectory, "${localId.substringAfter(LOCAL_ID_PREFIX)}.$extension")
        if (!copyAtomically(file, destination)) {
            return ImportOutcome(ImportState.REJECTED, ImportReject.UNREADABLE)
        }

        val artworkPath = writeArtwork(localId, tags.embeddedPicture)
        val now = System.currentTimeMillis()

        dao.insert(
            LocalFileEntity(
                localId = localId,
                path = destination.absolutePath,
                originalPath = candidate.origin,
                fileName = file.name,
                sizeBytes = size,
                fingerprint = fingerprint,
                title = tags.title,
                artist = tags.artist,
                album = tags.album,
                albumArtist = tags.albumArtist,
                track = tags.track,
                disc = tags.disc,
                year = tags.year,
                durationMs = tags.durationMs,
                mimeType = tags.mimeType,
                artworkPath = artworkPath,
                importedAt = existing?.importedAt ?: now,
                lastSeenAt = now,
            )
        )

        return ImportOutcome(if (existing != null) ImportState.REPLACED else ImportState.IMPORTED)
    }

    /**
     * Pulizia all'avvio: `.tmp` vecchi, righe senza file, file senza riga.
     * I file orfani non vengono cancellati ma spostati in `quarantine/`: potrebbero essere un import
     * interrotto a metà.
     */
    suspend fun sweep() = withContext(Dispatchers.IO) {
        val localDirectory = File(appContext.filesDir, LOCAL_DIRECTORY)
        val artworkDirectory = File(appContext.filesDir, ARTWORK_DIRECTORY)
        val now = System.currentTimeMillis()

        localDirectory.listFiles()
            ?.filter { it.name.endsWith(TEMP_EXTENSION) && now - it.lastModified() > TEMP_MAX_AGE_MS }
            ?.forEach { it.delete() }

        File(appContext.cacheDir, STAGING_DIRECTORY).listFiles()?.forEach { it.delete() }

        val rows = runCatching { dao.all() }.getOrDefault(emptyList())
        rows.filterNot { File(it.path).exists() }.forEach { orphan ->
            dao.delete(orphan.localId)
            orphan.artworkPath?.let { path -> File(path).delete() }
            Log.w(TAG, "Removed local row without file: ${orphan.localId}")
        }

        val knownPaths = rows.map { it.path }.toSet()
        val quarantine = File(localDirectory, QUARANTINE_DIRECTORY).apply { mkdirs() }
        localDirectory.listFiles()
            ?.filter { it.isFile && it.name != TEMP_EXTENSION && it.absolutePath !in knownPaths }
            ?.forEach { orphan ->
                runCatching { orphan.renameTo(File(quarantine, orphan.name)) }
                Log.w(TAG, "Quarantined file without row: ${orphan.name}")
            }

        artworkDirectory.listFiles()
            ?.filter { file -> rows.none { it.artworkPath == file.absolutePath } }
            ?.forEach { it.delete() }
    }

    suspend fun remove(localId: String) = withContext(Dispatchers.IO) {
        val row = runCatching { dao.byId(localId) }.getOrNull() ?: return@withContext

        File(row.path).delete()
        row.artworkPath?.let { path -> File(path).delete() }
        dao.delete(localId)
    }

    suspend fun removeAll() = withContext(Dispatchers.IO) {
        runCatching { dao.all() }.getOrDefault(emptyList()).forEach { row ->
            File(row.path).delete()
            row.artworkPath?.let { path -> File(path).delete() }
        }
        dao.deleteAll()
    }

    private fun stage(uri: Uri, directory: File): ImportCandidate? {
        val extension = extensionOf(displayName(uri) ?: uri.lastPathSegment.orEmpty())
        if (extension !in SUPPORTED_EXTENSIONS) return null

        // Nome sempre generato: niente path o caratteri dell'utente nel filesystem.
        val target = File(directory, "${System.nanoTime()}.$extension")
        val stream = appContext.contentResolver.openInputStream(uri) ?: return null

        stream.use { input ->
            target.outputStream().use { output -> input.copyTo(output, BUFFER_SIZE) }
        }

        return ImportCandidate(file = target, origin = uri.toString())
    }

    private fun displayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

    private fun copyAtomically(source: File, destination: File): Boolean {
        val temp = File(destination.parentFile, destination.name + TEMP_EXTENSION)

        return runCatching {
            source.inputStream().use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output, BUFFER_SIZE)
                    output.flush()
                    output.fd.sync()
                }
            }
            if (destination.exists()) destination.delete()
            temp.renameTo(destination)
        }.getOrElse {
            Log.e(TAG, "Could not copy ${source.name}", it)
            temp.delete()
            false
        }
    }

    private fun fingerprint(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(FINGERPRINT_BYTES)

        file.inputStream().use { input ->
            var remaining = FINGERPRINT_BYTES
            while (remaining > 0) {
                val read = input.read(buffer, 0, remaining)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                remaining -= read
            }
        }
        digest.update(file.length().toString().toByteArray())
        digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }.getOrNull()

    private fun readTags(file: File): Tags? {
        val retriever = MediaMetadataRetriever()

        return try {
            retriever.setDataSource(file.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?: return null

            val fallbackTitle = file.name.substringBeforeLast('.').replace('_', ' ').trim()

            Tags(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() } ?: fallbackTitle.ifBlank { file.name },
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() } ?: appContext.getString(R.string.local_import_unknown_artist),
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.takeIf { it.isNotBlank() } ?: appContext.getString(R.string.local_import_unknown_album),
                albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?.takeIf { it.isNotBlank() }
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.takeIf { it.isNotBlank() }
                    ?: appContext.getString(R.string.local_import_unknown_artist),
                track = numberPart(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                disc = numberPart(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)).coerceAtLeast(1),
                year = numberPart(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)),
                durationMs = durationMs,
                mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    ?: mimeFor(extensionOf(file.name)),
                embeddedPicture = retriever.embeddedPicture,
            )
        } catch (exception: Exception) {
            Log.e(TAG, "Could not read tags for ${file.name}", exception)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun writeArtwork(localId: String, picture: ByteArray?): String? {
        if (picture == null || picture.isEmpty() || picture.size > MAX_PICTURE_BYTES) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > ARTWORK_MAX_PX || bounds.outHeight / sample > ARTWORK_MAX_PX) {
            sample *= 2
        }

        val decoded = BitmapFactory.decodeByteArray(
            picture,
            0,
            picture.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null

        val largest = maxOf(decoded.width, decoded.height)
        val scaled = if (largest > ARTWORK_MAX_PX) {
            val ratio = ARTWORK_MAX_PX.toFloat() / largest
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).toInt().coerceAtLeast(1),
                (decoded.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            decoded
        }

        val artworkDirectory = File(appContext.filesDir, ARTWORK_DIRECTORY).apply { mkdirs() }
        val output = File(artworkDirectory, "${localId.substringAfter(LOCAL_ID_PREFIX)}.jpg")

        return runCatching {
            output.outputStream().use { stream -> scaled.compress(Bitmap.CompressFormat.JPEG, ARTWORK_QUALITY, stream) }
            output.absolutePath
        }.getOrNull().also {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    private fun numberPart(value: String?): Int =
        value?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0

    private fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase()

    private fun mimeFor(extension: String): String = when (extension) {
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a", "mp4" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "wav" -> "audio/wav"
        "aac" -> "audio/aac"
        else -> "audio/*"
    }

    private data class Tags(
        val title: String,
        val artist: String,
        val album: String,
        val albumArtist: String,
        val track: Int,
        val disc: Int,
        val year: Int,
        val durationMs: Long,
        val mimeType: String,
        val embeddedPicture: ByteArray?,
    )

    companion object {
        private const val TAG = "WearLocalImport"

        const val IMPORT_DIRECTORY = "import"
        const val LOCAL_DIRECTORY = "local"
        const val ARTWORK_DIRECTORY = "local-artwork"
        const val STAGING_DIRECTORY = "import-staging"
        const val QUARANTINE_DIRECTORY = "quarantine"
        const val LOCAL_ID_PREFIX = "local:"

        private val SUPPORTED_EXTENSIONS = setOf("mp3", "flac", "m4a", "mp4", "ogg", "opus", "wav", "aac")
        private const val TEMP_EXTENSION = ".tmp"

        private const val MAX_FILE_BYTES = 500L * 1024L * 1024L
        private const val MAX_PICTURE_BYTES = 2 * 1024 * 1024
        private const val ARTWORK_MAX_PX = 512
        private const val ARTWORK_QUALITY = 85
        private const val FINGERPRINT_BYTES = 64 * 1024
        private const val BUFFER_SIZE = 64 * 1024
        private const val SPACE_MARGIN_BYTES = 20L * 1024L * 1024L
        private const val TEMP_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    }
}
