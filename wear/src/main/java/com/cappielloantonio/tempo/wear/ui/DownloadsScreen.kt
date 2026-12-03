package com.cappielloantonio.tempo.wear.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.container
import com.cappielloantonio.tempo.wear.download.ActiveDownload
import com.cappielloantonio.tempo.wear.download.DownloadError
import com.cappielloantonio.tempo.wear.local.ImportReject
import com.cappielloantonio.tempo.wear.viewmodel.DownloadsViewModel
import com.cappielloantonio.tempo.wear.viewmodel.WearViewModelFactory

/**
 * "Locale" del watch: download in corso, album scaricati e spazio.
 *
 * Un album scaricato si riproduce **da qui**: è l'unica schermata che funziona senza server, quindi
 * non rimanda al dettaglio album (che richiede rete). La rimozione è il "✕" sulla riga, con conferma.
 */
@Composable
fun DownloadsScreen(
    factory: WearViewModelFactory,
    onOpenPlayer: () -> Unit,
) {
    val viewModel: DownloadsViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val local by viewModel.local.collectAsStateWithLifecycle()
    val removeLabel = stringResource(R.string.download_remove)

    var confirmRemove by remember { mutableStateOf<String?>(null) }
    var confirmRemoveAll by remember { mutableStateOf(false) }
    var confirmRemoveLocal by remember { mutableStateOf<String?>(null) }
    var confirmRemoveAllImports by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) viewModel.importUris(uris) }

    // Wear OS spesso non include DocumentsUI: senza un gestore il lancio del picker fallirebbe con
    // "Nessuna app può gestire questa azione". La disponibilità si verifica prima di disegnare il
    // bottone, che quindi semplicemente non compare (l'import via adb resta disponibile).
    val canPickFiles = remember(context) { context.canOpenAudioDocuments() }

    LaunchedEffect(Unit) {
        viewModel.clearNotice()
        viewModel.refresh()
        viewModel.refreshLocal()
    }

    WearList {
        item {
            Text(
                text = stringResource(R.string.download_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(
                        R.string.download_summary,
                        formatSize(state.usedBytes),
                        formatSize(state.limitBytes),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.download_free, formatSize(state.freeBytes)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(
                        R.string.download_storage_breakdown,
                        formatSize(local.files.sumOf { it.sizeBytes }),
                        formatSize(state.cacheBytes),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        state.notice?.let { notice ->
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

        if (state.active.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.download_active)) }

            items(state.active, key = { "active-${it.albumId}" }) { active ->
                ActiveRow(active)
            }

            item {
                Button(
                    onClick = viewModel::togglePause,
                    label = {
                        Text(
                            stringResource(
                                if (state.activePaused) R.string.download_resume else R.string.download_pause
                            )
                        )
                    },
                )
            }
        }

        item { SectionHeader(stringResource(R.string.download_completed)) }

        if (state.albums.isEmpty()) {
            item { EmptyState(stringResource(R.string.download_none)) }
            item {
                Text(
                    text = stringResource(R.string.download_none_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        items(state.albums, key = { "album-${it.albumId}" }) { album ->
            Card(
                onClick = {
                    if (viewModel.playAlbum(album.albumId)) onOpenPlayer()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(
                        url = context.container().subsonic.coverUrl(album.coverArtId, size = 200),
                        size = 40.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = album.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                R.string.download_album_size,
                                album.trackCount,
                                formatSize(album.sizeBytes),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        onClick = { confirmRemove = album.albumId },
                        modifier = Modifier.semantics { contentDescription = removeLabel },
                    ) {
                        Text(text = "✕")
                    }
                }
            }
        }

        confirmRemove?.let { albumId ->
            item {
                ConfirmCard(
                    message = stringResource(R.string.download_remove_confirm),
                    confirmLabel = stringResource(R.string.download_remove),
                    onConfirm = {
                        viewModel.removeAlbum(albumId)
                        confirmRemove = null
                    },
                    onCancel = { confirmRemove = null },
                )
            }
        }

        if (state.albums.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                // Un `TextButton` sembrava una scritta: qui l'azione distruttiva deve essere un
                // bottone vero, e la conferma arriva subito sotto (ConfirmCard).
                Button(
                    onClick = { confirmRemoveAll = true },
                    label = { Text(stringResource(R.string.download_remove_all)) },
                )
            }
        }

        if (confirmRemoveAll) {
            item {
                ConfirmCard(
                    message = stringResource(R.string.download_remove_all_confirm),
                    confirmLabel = stringResource(R.string.download_remove),
                    onConfirm = {
                        viewModel.removeAll()
                        confirmRemoveAll = false
                    },
                    onCancel = { confirmRemoveAll = false },
                )
            }
        }

        item { SectionHeader(stringResource(R.string.local_imported, local.files.size)) }

        items(
            local.files.groupBy { it.album }.entries.toList(),
            key = { "local-${it.key}" },
        ) { entry ->
            val files = entry.value
            val artwork = files.firstNotNullOfOrNull { it.artworkPath }

            Card(
                onClick = {
                    if (viewModel.playLocalAlbum(entry.key)) onOpenPlayer()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(
                        url = artwork?.let { java.io.File(it).toURI().toString() },
                        size = 40.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.key,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                R.string.download_album_size,
                                files.size,
                                formatSize(files.sumOf { it.sizeBytes }),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(
                        onClick = { confirmRemoveLocal = entry.key },
                        modifier = Modifier.semantics { contentDescription = removeLabel },
                    ) {
                        Text(text = "✕")
                    }
                }
            }
        }

        confirmRemoveLocal?.let { album ->
            item {
                ConfirmCard(
                    message = stringResource(R.string.local_import_remove_confirm),
                    confirmLabel = stringResource(R.string.download_remove),
                    onConfirm = {
                        viewModel.removeLocalAlbum(album)
                        confirmRemoveLocal = null
                    },
                    onCancel = { confirmRemoveLocal = null },
                )
            }
        }

        local.summary?.let { summary ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(
                            R.string.local_import_summary,
                            summary.imported + summary.replaced,
                            summary.alreadyPresent,
                            summary.rejected,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                    )
                }
            }
        }

        local.notice?.let { notice ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(notice.messageRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                    )
                }
            }
        }

        if (local.importing) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = local.progress?.let { progress ->
                            stringResource(R.string.local_importing, progress.current, progress.total)
                        } ?: stringResource(R.string.common_loading),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                    )
                }
            }
        } else {
            item {
                Button(
                    onClick = { viewModel.importFromAdb() },
                    label = { Text(stringResource(R.string.local_import_scan)) },
                )
            }
            if (canPickFiles) {
                item {
                    Button(
                        onClick = {
                            // Difesa in più: se il gestore sparisce tra il controllo e il tap.
                            runCatching { filePicker.launch(arrayOf("audio/*")) }
                        },
                        label = { Text(stringResource(R.string.local_import_pick)) },
                    )
                }
            }
        }

        if (local.files.isNotEmpty()) {
            item {
                Button(
                    onClick = { confirmRemoveAllImports = true },
                    label = { Text(stringResource(R.string.local_import_remove_all)) },
                )
            }
            if (confirmRemoveAllImports) {
                item {
                    ConfirmCard(
                        message = stringResource(R.string.local_import_remove_all_confirm),
                        confirmLabel = stringResource(R.string.download_remove),
                        onConfirm = {
                            viewModel.removeAllImports()
                            viewModel.clearImportSummary()
                            confirmRemoveAllImports = false
                        },
                        onCancel = { confirmRemoveAllImports = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveRow(active: ActiveDownload) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = active.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = when {
                    active.failed -> stringResource(R.string.download_state_failed)
                    active.paused -> stringResource(R.string.download_state_paused)
                    else -> stringResource(R.string.download_percent, active.percent)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (active.failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Esiste un selettore file **utilizzabile** su questo dispositivo?
 *
 * `resolveActivity` non è affidabile: su Wear OS senza DocumentsUI risponde comunque il **resolver
 * di sistema** (`android` / `com.android.intentresolver`), e il tap finisce sulla schermata "nessuna
 * applicazione è in grado di gestire questa azione". Qui si richiede che una DocumentsUI sia
 * installata **e** che esponga davvero un'attività per `ACTION_OPEN_DOCUMENT`, scartando resolver,
 * componenti disabilitati/non esportati e la nostra app. Se una delle due condizioni manca il
 * bottone "Scegli file" non viene disegnato; l'import via adb resta disponibile.
 */
private fun Context.canOpenAudioDocuments(): Boolean {
    val hasDocumentsUi = runCatching {
        PICKER_PACKAGES.any { packageManager.getPackageInfo(it, 0) != null }
    }.getOrDefault(false)
    if (!hasDocumentsUi) return false

    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
    }
    val ownPackage = packageName

    return runCatching {
        packageManager.queryIntentActivities(intent, 0).any { info ->
            val activity = info.activityInfo
            activity.enabled &&
                activity.exported &&
                activity.packageName != ownPackage &&
                activity.packageName !in RESOLVER_PACKAGES &&
                !activity.name.contains("Resolver", ignoreCase = true)
        }
    }.getOrDefault(false)
}

/** Package noti di DocumentsUI: se non c'è nessuno di questi, non c'è un vero selettore file. */
private val PICKER_PACKAGES = listOf(
    "com.android.documentsui",
    "com.google.android.documentsui",
)

/** Resolver/fallback di sistema: rispondono anche quando un vero gestore non c'è. */
private val RESOLVER_PACKAGES = setOf("android", "com.android.intentresolver")

internal fun DownloadError.messageRes(): Int = when (this) {
    DownloadError.NO_SESSION -> R.string.download_error_no_session
    DownloadError.NO_SPACE -> R.string.download_error_no_space
    DownloadError.NO_TRACKS -> R.string.download_error_no_tracks
    DownloadError.IO -> R.string.download_error_io
    DownloadError.NO_NETWORK -> R.string.download_error_no_network
    DownloadError.NO_WIFI -> R.string.download_error_wifi_only
    DownloadError.LOW_BATTERY -> R.string.download_error_low_battery
    DownloadError.LARGE_ON_MOBILE -> R.string.download_error_mobile
}

private fun ImportReject.messageRes(): Int = when (this) {
    ImportReject.EXTENSION -> R.string.local_import_error_extension
    ImportReject.EMPTY -> R.string.local_import_error_empty
    ImportReject.TOO_LARGE -> R.string.local_import_error_too_large
    ImportReject.UNREADABLE -> R.string.local_import_error_unreadable
    ImportReject.NO_DURATION -> R.string.local_import_error_no_duration
    ImportReject.NO_SPACE -> R.string.download_error_no_space
}
