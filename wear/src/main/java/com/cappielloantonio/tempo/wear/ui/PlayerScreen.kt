package com.cappielloantonio.tempo.wear.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconToggleButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.container
import com.cappielloantonio.tempo.wear.playback.MediaVolume
import com.cappielloantonio.tempo.wear.playback.PlaybackFailure
import com.cappielloantonio.tempo.wear.viewmodel.PlayerViewModel
import com.cappielloantonio.tempo.wear.viewmodel.WearViewModelFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun PlayerScreen(factory: WearViewModelFactory, onOpenQueue: () -> Unit) {
    val viewModel: PlayerViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Uscita Bluetooth (cuffie/auricolari) collegata: informazione, il routing è del sistema.
    val context = LocalContext.current
    val container = remember(context) { context.container() }
    val bluetoothOutput by container.audioRoutes.bluetoothOutput.collectAsStateWithLifecycle()
    val bluetoothName by container.audioRoutes.bluetoothName.collectAsStateWithLifecycle()

    // Il nome dell'uscita richiede BLUETOOTH_CONNECT: la richiesta parte una volta sola per
    // processo, solo quando una cuffia è collegata, e serve unicamente a mostrare il nome.
    val namePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) container.audioRoutes.refresh() }

    LaunchedEffect(bluetoothOutput) {
        if (!bluetoothOutput) return@LaunchedEffect
        if (!container.audioRoutes.shouldRequestNamePermission()) return@LaunchedEffect
        container.audioRoutes.markNamePermissionRequested()
        namePermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (state.title == null) {
            Text(
                text = stringResource(R.string.player_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            state.error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                FailureCard(failure = it, onRetry = viewModel::retry)
            }
            return@Column
        }

        // Etichette per TalkBack: i controlli sono emoji, che non hanno testo leggibile.
        val previousLabel = stringResource(R.string.player_previous)
        val playPauseLabel = stringResource(
            if (state.isPlaying) R.string.player_pause else R.string.player_play
        )
        val nextLabel = stringResource(R.string.player_next)
        val shuffleLabel = stringResource(R.string.player_shuffle)
        val repeatDescription = stringResource(repeatLabel(state.repeatMode))
        val queueLabel = stringResource(R.string.player_queue_open, state.queueSize)
        val volumeDownLabel = stringResource(R.string.player_volume_down)
        val volumeUpLabel = stringResource(R.string.player_volume_up)

        // Copertina con i due comandi volume ai lati, leggermente più piccola di prima. La
        // dimensione si adatta alla larghezza disponibile meno i due pulsanti (52 dp l'uno), così
        // la riga non sborda mai.
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val artworkSize = (
                (maxWidth - VOLUME_BUTTON_SIZE * 2 - VOLUME_GAP * 2) * ARTWORK_SCALE
                ).coerceIn(MIN_ARTWORK_SIZE, MAX_ARTWORK_SIZE)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                TextButton(
                    onClick = { MediaVolume.down(context) },
                    modifier = Modifier.semantics { contentDescription = volumeDownLabel },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_player_volume_down),
                        contentDescription = null,
                    )
                }
                Spacer(modifier = Modifier.width(VOLUME_GAP))
                Artwork(url = state.coverUrl, size = artworkSize)
                Spacer(modifier = Modifier.width(VOLUME_GAP))
                TextButton(
                    onClick = { MediaVolume.up(context) },
                    modifier = Modifier.semantics { contentDescription = volumeUpLabel },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_player_volume_up),
                        contentDescription = null,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = state.title.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        ScrollingText(
            text = listOfNotNull(
                state.artist?.takeIf { it.isNotBlank() },
                state.album?.takeIf { it.isNotBlank() },
            ).joinToString(" - "),
            modifier = Modifier.fillMaxWidth(),
        )

        if (bluetoothOutput) {
            Text(
                text = "\uD83C\uDFA7 " + (bluetoothName ?: stringResource(R.string.player_audio_headphones)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Controlli principali sopra la barra di avanzamento, con pulsanti un po' più grandi.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = viewModel::previous,
                enabled = state.hasPrevious,
                modifier = Modifier
                    .size(TRANSPORT_BUTTON_SIZE)
                    .semantics { contentDescription = previousLabel },
            ) {
                Text(
                    text = "⏮",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.offset(x = TRANSPORT_GLYPH_INSET),
                )
            }

            TextButton(
                onClick = viewModel::togglePlayPause,
                modifier = Modifier
                    .size(TRANSPORT_BUTTON_SIZE)
                    .semantics { contentDescription = playPauseLabel },
            ) {
                if (state.buffering) {
                    CircularProgressIndicator(modifier = Modifier.height(24.dp))
                } else {
                    Text(
                        text = if (state.isPlaying) "⏸" else "▶",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }

            TextButton(
                onClick = viewModel::next,
                enabled = state.hasNext,
                modifier = Modifier
                    .size(TRANSPORT_BUTTON_SIZE)
                    .semantics { contentDescription = nextLabel },
            ) {
                Text(
                    text = "⏭",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.offset(x = -TRANSPORT_GLYPH_INSET),
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Barra più stretta e centrata: le estremità non finiscono nella parte curva del quadrante,
        // dove verrebbero coperte. Tempi allineati alle estremità della barra.
        Column(
            modifier = Modifier.fillMaxWidth(PROGRESS_WIDTH_FRACTION),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SeekBar(
                progress = progressOf(state.positionMs, state.durationMs),
                enabled = state.durationMs > 0,
                onSeek = viewModel::seekToFraction,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatTime(state.positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatTime(state.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            TextButton(onClick = { viewModel.seekBy(-SEEK_STEP_MS) }) {
                Text(text = stringResource(R.string.player_seek_back))
            }
            TextButton(onClick = { viewModel.seekBy(SEEK_STEP_MS) }) {
                Text(text = stringResource(R.string.player_seek_forward))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
        ) {
            // `IconToggleButton`: stato attivo = contenitore colorato (primario), spento = tonale.
            // Molto più leggibile del solo cambio di tinta dell'icona su 1.4".
            IconToggleButton(
                checked = state.shuffle,
                onCheckedChange = { viewModel.toggleShuffle() },
                modifier = Modifier.semantics { contentDescription = shuffleLabel },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_player_shuffle),
                    contentDescription = null,
                )
            }

            IconToggleButton(
                checked = state.repeatMode != Player.REPEAT_MODE_OFF,
                onCheckedChange = { viewModel.cycleRepeat() },
                modifier = Modifier.semantics { contentDescription = repeatDescription },
            ) {
                Icon(
                    painter = painterResource(
                        if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                            R.drawable.ic_player_repeat_one
                        } else {
                            R.drawable.ic_player_repeat
                        }
                    ),
                    contentDescription = null,
                )
            }

            // Coda: azione (non un toggle) con il numero di brani centrato sotto l'icona. Niente
            // `fillMaxWidth` sul testo: dentro una Row prenderebbe tutta la larghezza e le altre
            // colonne verrebbero misurate a zero.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(
                    onClick = onOpenQueue,
                    modifier = Modifier.semantics { contentDescription = queueLabel },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_player_queue),
                        contentDescription = null,
                    )
                }
                Text(
                    text = state.queueSize.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        state.error?.let {
            Spacer(modifier = Modifier.height(6.dp))
            FailureCard(failure = it, onRetry = viewModel::retry)
        }
    }
}

/**
 * Righe singola "artista - album": se il testo è più largo della finestra scorre avanti e indietro,
 * fermandosi [MARQUEE_PAUSE_MS] a ogni estremo (in testa e in coda). Niente scorrimento continuo.
 */
@Composable
private fun ScrollingText(
    text: String,
    modifier: Modifier = Modifier,
) {
    if (text.isBlank()) return

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val textWidthPx = with(density) {
        measurer.measure(AnnotatedString(text), style).size.width.toFloat()
    }

    var containerWidthPx by remember { mutableFloatStateOf(0f) }
    var offsetPx by remember { mutableFloatStateOf(0f) }
    val travel = (textWidthPx - containerWidthPx).coerceAtLeast(0f)
    val animatable = remember { Animatable(0f) }

    LaunchedEffect(text, containerWidthPx) {
        animatable.snapTo(0f)
        offsetPx = 0f
        if (travel <= 1f) return@LaunchedEffect

        val durationMs = (travel / MARQUEE_PX_PER_MS).toInt()
            .coerceAtLeast(MIN_MARQUEE_DURATION_MS)
        while (isActive) {
            delay(MARQUEE_PAUSE_MS)
            animatable.animateTo(-travel, tween(durationMs)) { offsetPx = value }
            delay(MARQUEE_PAUSE_MS)
            animatable.animateTo(0f, tween(durationMs)) { offsetPx = value }
        }
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { containerWidthPx = it.width.toFloat() },
        contentAlignment = if (travel > 1f) Alignment.CenterStart else Alignment.Center,
    ) {
        Text(
            text = text,
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .width(with(density) { textWidthPx.toDp() })
                .graphicsLayer { translationX = offsetPx },
        )
    }
}

/** Barra sottile, tap per spostarsi: il trascinamento su 1.4" non è affidabile. */
@Composable
private fun SeekBar(
    progress: Float,
    enabled: Boolean,
    onSeek: (Float) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    var width by remember { mutableStateOf(1f) }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset -> onSeek((offset.x / width).coerceIn(0f, 1f)) }
            }
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }
    ) {
        val stroke = 4.dp.toPx()
        val centerY = size.height / 2f

        drawLine(
            color = Color(0xFF3A3A3A),
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )

        if (progress > 0f) {
            drawLine(
                color = accent,
                start = Offset(0f, centerY),
                end = Offset(size.width * progress.coerceIn(0f, 1f), centerY),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun FailureCard(failure: PlaybackFailure, onRetry: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(failure.messageRes()),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(onClick = onRetry, label = { Text(stringResource(R.string.common_retry)) })
        }
    }
}

private fun PlaybackFailure.messageRes(): Int = when (this) {
    PlaybackFailure.NETWORK -> R.string.player_error_network
    PlaybackFailure.UNSUPPORTED -> R.string.player_error_unsupported
    PlaybackFailure.MISSING_FILE -> R.string.player_error_missing_file
    PlaybackFailure.CORRUPTED -> R.string.player_error_corrupted
    PlaybackFailure.UNKNOWN -> R.string.player_error_unknown
}

private fun repeatLabel(repeatMode: Int): Int = when (repeatMode) {
    Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
    Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
    else -> R.string.player_repeat_off
}

private fun progressOf(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

private const val SEEK_STEP_MS = 10_000L

/** Pausa in testa e in coda dello scorrimento del testo (ms). */
private const val MARQUEE_PAUSE_MS = 3_000L

/** Velocità dello scorrimento (px/ms) e durata minima per testi poco più lunghi della finestra. */
private const val MARQUEE_PX_PER_MS = 0.03f
private const val MIN_MARQUEE_DURATION_MS = 1_500

/** Pulsanti di trasporto leggermente più grandi del default Wear (52 dp). */
private val TRANSPORT_BUTTON_SIZE = 54.dp

/** Larghezza della barra di avanzamento rispetto al contenuto: stretta e centrata. */
private const val PROGRESS_WIDTH_FRACTION = 0.7f

/** Fattore di riduzione della copertina (prima occupava tutta la larghezza disponibile). */
private const val ARTWORK_SCALE = 0.85f

/** Larghezza dei pulsanti volume (default dei `TextButton` Wear Material3). */
private val VOLUME_BUTTON_SIZE = 52.dp

/** Spazio tra pulsante volume e copertina. */
private val VOLUME_GAP = 4.dp

/**
 * Limiti della copertina quando è affiancata dai comandi volume: sotto i 44 dp non si leggerebbe,
 * sopra i 96 dp non lascerebbe spazio ai due pulsanti sui quadranti piccoli.
 */
private val MIN_ARTWORK_SIZE = 40.dp
private val MAX_ARTWORK_SIZE = 80.dp

/**
 * Spostamento dei glifi prev/next verso il centro: la riga di controlli arriva sul bordo curvo del
 * quadrante, dove la parte sinistra/destra dello schermo è più stretta.
 */
private val TRANSPORT_GLYPH_INSET = 8.dp
