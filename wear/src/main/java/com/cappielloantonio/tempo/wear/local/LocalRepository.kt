package com.cappielloantonio.tempo.wear.local

import android.content.Context
import android.net.Uri
import android.util.Log
import com.cappielloantonio.tempo.wear.db.LocalFileEntity
import com.cappielloantonio.tempo.wear.db.WearDatabase
import com.cappielloantonio.tempo.wear.playback.QueueTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ImportProgress(val current: Int, val total: Int, val name: String)

data class LocalLibraryState(
    val loading: Boolean = true,
    val files: List<LocalFileEntity> = emptyList(),
    val importing: Boolean = false,
    val progress: ImportProgress? = null,
    val summary: ImportSummary? = null,
    val notice: ImportReject? = null,
)

/**
 * Libreria locale del watch (Fase 3b): import da `adb`/SAF, elenco dei file e coda pronta per il
 * player. I file locali non passano dal server e non toccano la cache dei download: il player li
 * legge con `file://` ([QueueTrack.localPath]).
 */
class LocalRepository(context: Context, database: WearDatabase) {

    private val importer = LocalImporter(context, database.localFileDao())
    private val dao = database.localFileDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(LocalLibraryState())
    val state: StateFlow<LocalLibraryState> = _state.asStateFlow()

    private var importJob: Job? = null

    /** Sweep all'avvio e caricamento dell'elenco: mai sul main thread. */
    fun start() {
        scope.launch {
            runCatching { importer.sweep() }.onFailure { Log.e(TAG, "Sweep failed", it) }
            load()
        }
    }

    suspend fun load() {
        val files = runCatching { dao.all() }.getOrDefault(emptyList())
        _state.value = _state.value.copy(loading = false, files = files)
    }

    fun refresh() = scope.launch { load() }

    /** Scansiona la cartella di ingresso scritta da `adb push`. */
    fun importFromAdb() = startImport { onProgress ->
        val candidates = importer.adbCandidates()
        if (candidates.isEmpty()) {
            _state.value = _state.value.copy(notice = ImportReject.EMPTY)
            ImportSummary()
        } else {
            importer.importAll(candidates, onProgress)
        }
    }

    /** Import dei file scelti con il selettore di sistema (SAF): copia obbligatoria nell'area app. */
    fun importUris(uris: List<Uri>) = startImport { onProgress ->
        val staged = importer.stageUris(uris)
        try {
            if (staged.isEmpty()) {
                _state.value = _state.value.copy(notice = ImportReject.EXTENSION)
                ImportSummary()
            } else {
                importer.importAll(staged, onProgress)
            }
        } finally {
            staged.forEach { it.file.delete() }
        }
    }

    /** Rimuove tutti i file importati di un album (le copie dell'app, mai gli originali). */
    fun removeAlbum(album: String) {
        scope.launch {
            val files = runCatching { dao.all() }.getOrDefault(emptyList()).filter { it.album == album }
            files.forEach { importer.remove(it.localId) }
            load()
        }
    }

    fun removeFile(localId: String) {
        scope.launch {
            importer.remove(localId)
            load()
        }
    }

    fun removeAllImports() {
        scope.launch {
            importer.removeAll()
            load()
        }
    }

    fun clearSummary() {
        _state.value = _state.value.copy(summary = null, notice = null)
    }

    fun tracks(album: String): List<QueueTrack> =
        _state.value.files.filter { it.album == album }.map(::toQueueTrack)

    fun allTracks(): List<QueueTrack> = _state.value.files.map(::toQueueTrack)

    private fun toQueueTrack(file: LocalFileEntity): QueueTrack = QueueTrack(
        mediaId = file.localId,
        title = file.title,
        artist = file.artist,
        album = file.album,
        coverArtId = null,
        durationMs = file.durationMs,
        localPath = file.path,
        localArtworkPath = file.artworkPath,
    )

    /** Un solo import alla volta: su un watch due import paralleli sono un ANR che aspetta. */
    private fun startImport(block: suspend ((Int, Int, String) -> Unit) -> ImportSummary) {
        if (importJob?.isActive == true) return

        importJob = scope.launch {
            _state.value = _state.value.copy(
                importing = true,
                summary = null,
                notice = null,
                progress = ImportProgress(current = 0, total = 0, name = ""),
            )

            val summary = runCatching {
                block { current, total, name ->
                    _state.value = _state.value.copy(progress = ImportProgress(current, total, name))
                }
            }.onFailure {
                Log.e(TAG, "Import failed", it)
            }.getOrDefault(ImportSummary())

            load()
            _state.value = _state.value.copy(importing = false, progress = null, summary = summary)
        }
    }

    private companion object {
        const val TAG = "WearLocalRepository"
    }
}
