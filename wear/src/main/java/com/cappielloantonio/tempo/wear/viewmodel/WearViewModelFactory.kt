package com.cappielloantonio.tempo.wear.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.cappielloantonio.tempo.wear.AppContainer
import com.cappielloantonio.tempo.wear.data.ErrorKind

data class Loadable<T>(
    val data: T? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: ErrorKind? = null,
)

class WearViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val viewModel: ViewModel = when {
            modelClass.isAssignableFrom(SetupViewModel::class.java) -> SetupViewModel(container)
            modelClass.isAssignableFrom(HomeViewModel::class.java) -> HomeViewModel(container)
            modelClass.isAssignableFrom(ArtistsViewModel::class.java) -> ArtistsViewModel(container)
            modelClass.isAssignableFrom(AlbumsViewModel::class.java) -> AlbumsViewModel(container)
            modelClass.isAssignableFrom(ArtistDetailViewModel::class.java) -> ArtistDetailViewModel(container)
            modelClass.isAssignableFrom(AlbumDetailViewModel::class.java) -> AlbumDetailViewModel(container)
            modelClass.isAssignableFrom(FoldersViewModel::class.java) -> FoldersViewModel(container)
            modelClass.isAssignableFrom(PlaylistsViewModel::class.java) -> PlaylistsViewModel(container)
            modelClass.isAssignableFrom(PlaylistDetailViewModel::class.java) -> PlaylistDetailViewModel(container)
            modelClass.isAssignableFrom(FavoritesViewModel::class.java) -> FavoritesViewModel(container)
            modelClass.isAssignableFrom(SearchViewModel::class.java) -> SearchViewModel(container)
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(container)
            modelClass.isAssignableFrom(PlayerViewModel::class.java) -> PlayerViewModel(container)
            modelClass.isAssignableFrom(DownloadsViewModel::class.java) -> DownloadsViewModel(container)
            else -> error("Unknown ViewModel: ${modelClass.name}")
        }

        @Suppress("UNCHECKED_CAST")
        return viewModel as T
    }
}
