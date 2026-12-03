package com.cappielloantonio.tempo.wear

/**
 * Rotte del grafo di navigazione Wear.
 *
 * Sono pubbliche perché anche il tile deve poterle usare: `MainActivity.EXTRA_OPEN_ROUTE` accetta
 * come valore **il nome della destinazione** (`albums`, `search`, `downloads`, `player`), così il
 * tile e il grafo condividono un solo elenco e non possono divergere. Il grafo usa i nomi brevi
 * `ROUTE_*` in `MainActivity.kt`, che sono alias di queste costanti.
 */
object WearRoutes {

    const val HOME = "home"
    const val LIBRARY = "library"
    const val ARTISTS = "artists"
    const val ALBUMS = "albums"
    const val FOLDERS = "folders"
    const val PLAYLISTS = "playlists"
    const val FAVORITES = "favorites"
    const val DOWNLOADS = "downloads"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val PLAYER = "player"
    const val QUEUE = "queue"

    /**
     * Rotte raggiungibili dall'esterno (scorciatoie del tile). Un extra con un valore diverso
     * viene ignorato: un intent di terzi non deve poter portare il grafo su una rotta arbitraria.
     */
    val SHORTCUTS: Set<String> = setOf(ALBUMS, SEARCH, DOWNLOADS, PLAYER)
}
