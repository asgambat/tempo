package com.cappielloantonio.tempo.model

import androidx.annotation.Keep

/**
 * Riga della sezione "In corso" della schermata Download: riflette lo stato del `DownloadManager`
 * di Media3, non la tabella Room (che contiene solo i download completati).
 */
@Keep
data class DownloadProgress(
    val mediaId: String,
    val title: String,
    val subtitle: String,
    /** -1 quando Media3 non conosce ancora la dimensione totale. */
    val percent: Int,
    val paused: Boolean,
    val failed: Boolean,
)
