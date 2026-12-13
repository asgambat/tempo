package com.cappielloantonio.tempo.wear

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.WearNavigator
import androidx.wear.compose.navigation.composable
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.cappielloantonio.tempo.wear.data.ROOT_DIRECTORY_ID
import com.cappielloantonio.tempo.wear.ui.AlbumDetailScreen
import com.cappielloantonio.tempo.wear.ui.AlbumsScreen
import com.cappielloantonio.tempo.wear.ui.ArtistDetailScreen
import com.cappielloantonio.tempo.wear.ui.ArtistsScreen
import com.cappielloantonio.tempo.wear.ui.DownloadsScreen
import com.cappielloantonio.tempo.wear.ui.FavoritesScreen
import com.cappielloantonio.tempo.wear.ui.FoldersScreen
import com.cappielloantonio.tempo.wear.ui.HomeScreen
import com.cappielloantonio.tempo.wear.ui.LibraryMenuScreen
import com.cappielloantonio.tempo.wear.ui.PlayerScreen
import com.cappielloantonio.tempo.wear.ui.PlaylistDetailScreen
import com.cappielloantonio.tempo.wear.ui.PlaylistsScreen
import com.cappielloantonio.tempo.wear.ui.QueueScreen
import com.cappielloantonio.tempo.wear.ui.SearchScreen
import com.cappielloantonio.tempo.wear.ui.SettingsScreen
import com.cappielloantonio.tempo.wear.ui.SetupScreen
import com.cappielloantonio.tempo.wear.viewmodel.WearViewModelFactory

class MainActivity : ComponentActivity() {

    /**
     * Richiesta di navigazione arrivata dall'esterno (notifica, ongoing activity o scorciatoia del
     * tile). Il token crescente rende osservabile anche una richiesta ripetuta: due tap sulla
     * scorciatoia "Album" mentre l'app è già su un'altra schermata devono navigare due volte.
     */
    private var pendingRoute by mutableStateOf<RouteRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefillServer = intent?.getStringExtra(EXTRA_SERVER)
        val prefillUser = intent?.getStringExtra(EXTRA_USER)
        handleNavigationIntent(intent)

        setContent {
            MaterialTheme {
                AppScaffold {
                    val context = LocalContext.current
                    val container = remember(context) { context.container() }
                    var configured by remember { mutableStateOf(container.isConfigured) }

                    RequestNotificationPermission()

                    if (!configured) {
                        SetupScreen(
                            factory = WearViewModelFactory(container),
                            prefillServer = prefillServer,
                            prefillUser = prefillUser,
                            onDone = { configured = true },
                        )
                    } else {
                        WearNav(
                            container = container,
                            pendingRoute = pendingRoute,
                            onLoggedOut = { configured = false },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    /**
     * Extra → rotta: `EXTRA_OPEN_PLAYER` (notifica e ongoing activity) resta supportato e vale
     * "player"; `EXTRA_OPEN_ROUTE` accetta solo le scorciatoie note ([WearRoutes.SHORTCUTS]).
     * Qualsiasi altro valore viene ignorato, così un intent esterno non può portare il grafo su una
     * destinazione inesistente.
     */
    private fun handleNavigationIntent(intent: Intent?) {
        if (intent == null) return

        val route = when {
            intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false) -> WearRoutes.PLAYER
            else -> intent.getStringExtra(EXTRA_OPEN_ROUTE)?.takeIf { it in WearRoutes.SHORTCUTS }
        } ?: return

        pendingRoute = RouteRequest(route = route, token = (pendingRoute?.token ?: 0) + 1)
    }

    override fun onStart() {
        super.onStart()
        val container = (application as WearApplication).container
        container.playback.connect()
        // Callback sulle uscite audio attivo solo con la UI in primo piano.
        container.audioRoutes.start()
    }

    override fun onStop() {
        val container = (application as WearApplication).container
        container.playback.release()
        container.audioRoutes.stop()
        super.onStop()
    }

    companion object {
        /** Precompilazione per test e script: `am start ... --es server URL --es user NAME`. */
        const val EXTRA_SERVER = "server"
        const val EXTRA_USER = "user"

        /** Usato dalla `sessionActivity` della sessione media (notifica e ongoing activity). */
        const val EXTRA_OPEN_PLAYER = "open-player"

        /**
         * Scorciatoia esterna (tile): il valore è il nome della rotta, uno di
         * [WearRoutes.SHORTCUTS]. Provabile da terminale con
         * `am start -n com.cappielloantonio.tempo.wear/.MainActivity --es open-route albums`.
         */
        const val EXTRA_OPEN_ROUTE = "open-route"
    }
}

@Composable
private fun RequestNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/**
 * NavController "fresco" a ogni creazione dell'Activity.
 *
 * Due accorgimenti sono necessari con `compose-navigation` 1.6.2:
 *
 * 1. Il grafo va costruito con `androidx.wear.compose.navigation.composable` (non con quello di
 *    `androidx.navigation.compose`): `SwipeDismissableNavHost` disegna solo le destinazioni del
 *    `WearNavigator` e, se la sua back stack è vuota, fa `return` prima di disegnare
 *    (schermata nera).
 * 2. `rememberSwipeDismissableNavController()` usa `rememberSaveable`, ma il `WearNavigator` non
 *    implementa `onSaveState`/`onRestoreState`: quando l'Activity viene ricreata (process death,
 *    cambio configurazione) la back stack del `WearNavigator` resta vuota e si torna allo
 *    schermo nero. Con `remember` si riparte sempre da una back stack coerente.
 */
@Composable
private fun rememberWearNavController(): NavHostController {
    val context = LocalContext.current
    return remember(context) {
        NavHostController(context).apply {
            navigatorProvider.addNavigator(WearNavigator())
        }
    }
}

@Composable
private fun WearNav(
    container: AppContainer,
    pendingRoute: RouteRequest?,
    onLoggedOut: () -> Unit,
) {
    val navController = rememberWearNavController()
    val factory = remember(container) { WearViewModelFactory(container) }
    val player by container.playback.state.collectAsStateWithLifecycle()
    val currentMediaId = player.mediaId

    // I valori dinamici vengono letti dalle destinazioni tramite State stabili: se cambia il brano
    // corrente, il builder del grafo non cambia identità e il NavHost non lo ricrea (evita di
    // azzerare la back stack e di ricreare le ViewModel, quindi richieste duplicate).
    val currentMediaIdState = rememberUpdatedState(currentMediaId)
    val onLoggedOutState = rememberUpdatedState(onLoggedOut)

    LaunchedEffect(pendingRoute) {
        val request = pendingRoute ?: return@LaunchedEffect
        if (navController.currentDestination?.route != request.route) {
            navController.navigate(request.route)
        }
    }

    SwipeDismissableNavHost(
        navController = navController,
        startDestination = ROUTE_HOME,
        modifier = Modifier,
    ) {
        composable(ROUTE_HOME) {
            HomeScreen(
                factory = factory,
                onOpenLibrary = { navController.navigate(ROUTE_LIBRARY) },
                onOpenSearch = { navController.navigate(ROUTE_SEARCH) },
                onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
                onOpenAlbum = { albumId -> navController.navigate("album/$albumId") },
            )
        }

        composable(ROUTE_LIBRARY) {
            LibraryMenuScreen(
                onArtists = { navController.navigate(ROUTE_ARTISTS) },
                onAlbums = { navController.navigate(ROUTE_ALBUMS) },
                onFolders = { navController.navigate(ROUTE_FOLDERS) },
                onPlaylists = { navController.navigate(ROUTE_PLAYLISTS) },
                onFavorites = { navController.navigate(ROUTE_FAVORITES) },
                onDownloads = { navController.navigate(ROUTE_DOWNLOADS) },
            )
        }

        composable(ROUTE_ARTISTS) {
            ArtistsScreen(
                factory = factory,
                onOpenArtist = { artistId -> navController.navigate("artist/$artistId") },
            )
        }

        composable("artist/{artistId}") { backStackEntry ->
            val artistId = backStackEntry.arguments?.getString("artistId") ?: return@composable
            ArtistDetailScreen(
                factory = factory,
                artistId = artistId,
                onOpenAlbum = { albumId -> navController.navigate("album/$albumId") },
            )
        }

        composable(ROUTE_ALBUMS) {
            AlbumsScreen(
                factory = factory,
                onOpenAlbum = { albumId -> navController.navigate("album/$albumId") },
            )
        }

        composable("album/{albumId}") { backStackEntry ->
            val albumId = backStackEntry.arguments?.getString("albumId") ?: return@composable
            AlbumDetailScreen(
                factory = factory,
                albumId = albumId,
                currentMediaId = currentMediaIdState.value,
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
            )
        }

        // Gli id di cartella possono contenere `/` e spazi (server con id a percorso): vanno
        // codificati nel percorso e decodificati alla lettura, altrimenti la rotta non combacia.
        composable(ROUTE_FOLDERS) {
            FoldersScreen(
                factory = factory,
                directoryId = ROOT_DIRECTORY_ID,
                currentMediaId = currentMediaIdState.value,
                onOpenFolder = { folderId -> navController.navigate("folder/${Uri.encode(folderId)}") },
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
            )
        }

        composable("folder/{folderId}") { backStackEntry ->
            val folderId = backStackEntry.arguments?.getString("folderId")?.let(Uri::decode)
                ?: return@composable
            FoldersScreen(
                factory = factory,
                directoryId = folderId,
                currentMediaId = currentMediaIdState.value,
                onOpenFolder = { childId -> navController.navigate("folder/${Uri.encode(childId)}") },
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
            )
        }

        composable(ROUTE_PLAYLISTS) {
            PlaylistsScreen(
                factory = factory,
                onOpenPlaylist = { playlistId -> navController.navigate("playlist/$playlistId") },
            )
        }

        composable("playlist/{playlistId}") { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getString("playlistId") ?: return@composable
            PlaylistDetailScreen(
                factory = factory,
                playlistId = playlistId,
                currentMediaId = currentMediaIdState.value,
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
            )
        }

        composable(ROUTE_FAVORITES) {
            FavoritesScreen(
                factory = factory,
                currentMediaId = currentMediaIdState.value,
                onOpenAlbum = { albumId -> navController.navigate("album/$albumId") },
                onOpenArtist = { artistId -> navController.navigate("artist/$artistId") },
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
            )
        }

        composable(ROUTE_DOWNLOADS) {
            DownloadsScreen(
                factory = factory,
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
            )
        }

        composable(ROUTE_SEARCH) {
            SearchScreen(
                factory = factory,
                currentMediaId = currentMediaIdState.value,
                onOpenAlbum = { albumId -> navController.navigate("album/$albumId") },
                onOpenArtist = { artistId -> navController.navigate("artist/$artistId") },
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
            )
        }

        composable(ROUTE_SETTINGS) {
            SettingsScreen(
                factory = factory,
                onLogout = {
                    container.logout()
                    onLoggedOutState.value()
                },
            )
        }

        composable(ROUTE_PLAYER) {
            PlayerScreen(
                factory = factory,
                onOpenQueue = { navController.navigate(ROUTE_QUEUE) },
            )
        }

        composable(ROUTE_QUEUE) {
            QueueScreen(
                factory = factory,
                onOpenPlayer = { navController.navigate(ROUTE_PLAYER) },
            )
        }
    }
}

// Nomi brevi usati dal grafo; i valori vivono in WearRoutes perché li usa anche il tile per
// EXTRA_OPEN_ROUTE: un solo elenco, nessuna possibilità di divergenza.
private const val ROUTE_HOME = WearRoutes.HOME
private const val ROUTE_LIBRARY = WearRoutes.LIBRARY
private const val ROUTE_ARTISTS = WearRoutes.ARTISTS
private const val ROUTE_ALBUMS = WearRoutes.ALBUMS
private const val ROUTE_FOLDERS = WearRoutes.FOLDERS
private const val ROUTE_PLAYLISTS = WearRoutes.PLAYLISTS
private const val ROUTE_FAVORITES = WearRoutes.FAVORITES
private const val ROUTE_DOWNLOADS = WearRoutes.DOWNLOADS
private const val ROUTE_SEARCH = WearRoutes.SEARCH
private const val ROUTE_SETTINGS = WearRoutes.SETTINGS
private const val ROUTE_PLAYER = WearRoutes.PLAYER
private const val ROUTE_QUEUE = WearRoutes.QUEUE

/**
 * Rotta richiesta dall'esterno più un token crescente: senza il token due richieste identiche
 * sarebbero lo stesso valore e `LaunchedEffect` non ripartirebbe.
 */
private data class RouteRequest(val route: String, val token: Int)
