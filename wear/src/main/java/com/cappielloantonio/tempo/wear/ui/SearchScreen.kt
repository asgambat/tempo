package com.cappielloantonio.tempo.wear.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.container
import com.cappielloantonio.tempo.wear.viewmodel.SearchViewModel
import com.cappielloantonio.tempo.wear.viewmodel.WearViewModelFactory

@Composable
fun SearchScreen(
    factory: WearViewModelFactory,
    currentMediaId: String?,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val viewModel: SearchViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val songs = state.results?.songs.orEmpty()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            // La voce avvia subito il primo brano trovato, senza un secondo tap.
            viewModel.voiceSearch(spoken)
        }
    }

    LaunchedEffect(state.playToken) {
        if (state.playToken > 0L) {
            onOpenPlayer()
            // Il token si consuma qui: tornando indietro dal Player la schermata non lo riapre.
            viewModel.consumePlayToken()
        }
    }

    WearList {
        item {
            WearTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = stringResource(R.string.search_hint),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Search,
                    autoCorrectEnabled = false,
                ),
                keyboardActions = KeyboardActions(onSearch = {
                    // Tasto "cerca" della tastiera Wear: chiude la tastiera, toglie il focus dal
                    // campo e avvia subito la ricerca. Senza questo la tastiera resta aperta e
                    // copre i risultati, dando l'impressione che il tap non abbia fatto nulla.
                    keyboard?.hide()
                    focusManager.clearFocus()
                    viewModel.submit()
                }),
            )
        }

        item {
            CenteredButton(
                label = stringResource(R.string.search_voice),
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.search_hint))
                    }
                    // Chiude la tastiera prima di passare al riconoscitore vocale.
                    keyboard?.hide()
                    focusManager.clearFocus()
                    try {
                        voiceLauncher.launch(intent)
                    } catch (exception: ActivityNotFoundException) {
                        // Nessun riconoscitore vocale sul watch: il campo resta utilizzabile.
                    }
                },
            )
        }

        if (state.query.isBlank()) {
            if (state.recent.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.search_recent)) }
                items(state.recent, key = { "recent-$it" }) { query ->
                    CenteredButton(label = query, onClick = { viewModel.useRecent(query) })
                }
                // "Cancella recenti" non è una voce dell'elenco: linea e spazio lo staccano
                // dalla lista delle ricerche ripetibili.
                item { ListDivider() }
                item {
                    CenteredButton(
                        label = stringResource(R.string.search_clear_recent),
                        onClick = viewModel::clearRecent,
                    )
                }
            } else {
                item { EmptyState(stringResource(R.string.search_prompt)) }
            }
            return@WearList
        }

        if (state.loading) {
            item { LoadingRows() }
        }

        if (state.error != null) {
            item { ErrorCard(error = state.error, onRetry = viewModel::submit) }
        }

        val result = state.results
        val artists = result?.artists.orEmpty()
        val albums = result?.albums.orEmpty()

        if (result != null && artists.isEmpty() && albums.isEmpty() && songs.isEmpty()) {
            item { EmptyState(stringResource(R.string.search_no_results, state.query.trim())) }
        }

        if (artists.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.favorites_artists)) }
            items(artists, key = { "artist-${it.id}" }) { artist ->
                ArtistRow(name = artist.name.orEmpty()) {
                    artist.id?.let(onOpenArtist)
                }
            }
        }

        if (albums.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.favorites_albums)) }
            items(albums, key = { "album-${it.id}" }) { album ->
                AlbumRow(
                    coverUrl = context.container().subsonic.coverUrl(album.coverArtId, 200),
                    title = album.name.orEmpty(),
                    subtitle = album.artist,
                    onClick = { album.id?.let(onOpenAlbum) },
                )
            }
        }

        if (songs.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.favorites_songs)) }
            items(songs, key = { "song-${it.id}" }) { song ->
                TrackRow(
                    title = song.title.orEmpty(),
                    subtitle = song.artist,
                    isPlaying = song.id == currentMediaId,
                    onClick = {
                        val index = songs.indexOfFirst { it.id == song.id }
                        viewModel.play(songs, index.coerceAtLeast(0))
                        onOpenPlayer()
                    },
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            CenteredButton(
                label = stringResource(R.string.search_clear),
                onClick = viewModel::clear,
            )
        }
    }
}

/**
 * Bottone a larghezza naturale ma centrato nella lista.
 *
 * In una `LazyColumn` un bottone senza `fillMaxWidth` resta incollato al bordo sinistro; con
 * `fillMaxWidth` l'etichetta resterebbe comunque a sinistra (il contenuto dei `Button` Wear è
 * allineato all'inizio). Qui il bottone mantiene la sua larghezza e viene centrato dal `Box`.
 */
@Composable
private fun CenteredButton(label: String, onClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Button(onClick = onClick, label = { Text(label) })
    }
}

/**
 * Linea sottile che separa un'azione isolata (es. "Cancella recenti") dalle voci della lista.
 * Wear Material3 1.6.2 non espone `HorizontalDivider`: si disegna con un `Box` da 1 dp.
 */
@Composable
private fun ListDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}
