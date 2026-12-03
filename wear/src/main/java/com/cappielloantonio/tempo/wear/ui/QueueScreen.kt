package com.cappielloantonio.tempo.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.playback.QueueEntry
import com.cappielloantonio.tempo.wear.viewmodel.PlayerViewModel
import com.cappielloantonio.tempo.wear.viewmodel.WearViewModelFactory

/**
 * Coda della sessione: riordino, rimozione e salto a un brano.
 *
 * Le azioni passano da `MediaController` (quindi dalla sessione del servizio), non da una copia
 * locale: notifica, ripresa e riproduzione restano allineate. Il trascinamento su 1.4" non è
 * affidabile, per questo il riordino è a pulsanti ⤒/⤓ su ogni riga; il tap sulla riga salta lì.
 */
@Composable
fun QueueScreen(
    factory: WearViewModelFactory,
    onOpenPlayer: () -> Unit,
) {
    val viewModel: PlayerViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    val upLabel = stringResource(R.string.queue_move_up)
    val downLabel = stringResource(R.string.queue_move_down)
    val removeLabel = stringResource(R.string.queue_remove)

    WearList {
        item {
            Text(
                text = stringResource(R.string.queue_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        if (state.queue.isEmpty()) {
            item { EmptyState(stringResource(R.string.queue_empty)) }
            return@WearList
        }

        items(state.queue, key = { "${it.index}-${it.title}" }) { entry ->
            QueueRow(
                entry = entry,
                lastIndex = state.queue.lastIndex,
                upLabel = upLabel,
                downLabel = downLabel,
                removeLabel = removeLabel,
                onPlay = {
                    viewModel.playQueueItem(entry.index)
                    onOpenPlayer()
                },
                onUp = { viewModel.moveQueueItem(entry.index, entry.index - 1) },
                onDown = { viewModel.moveQueueItem(entry.index, entry.index + 1) },
                onRemove = { viewModel.removeQueueItem(entry.index) },
            )
        }
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    lastIndex: Int,
    upLabel: String,
    downLabel: String,
    removeLabel: String,
    onPlay: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(onClick = onPlay, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (entry.current) "▶" else "♪",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (entry.current) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(18.dp),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    entry.artist?.let { artist ->
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onUp,
                    enabled = entry.index > 0,
                    modifier = Modifier.semantics { contentDescription = upLabel },
                ) {
                    Text(text = "⤒")
                }
                TextButton(
                    onClick = onDown,
                    enabled = entry.index < lastIndex,
                    modifier = Modifier.semantics { contentDescription = downLabel },
                ) {
                    Text(text = "⤓")
                }
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier.semantics { contentDescription = removeLabel },
                ) {
                    Text(text = "✕")
                }
            }
        }
    }
}
