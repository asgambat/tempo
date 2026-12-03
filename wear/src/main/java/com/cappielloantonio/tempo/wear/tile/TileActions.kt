package com.cappielloantonio.tempo.wear.tile

/**
 * Azioni accettate dal trampolino del tile.
 *
 * Sono volutamente poche e senza parametri: il trampolino è esportato (lo avvia il sistema) e non
 * deve poter fare altro che comandare il player. In F2 verranno inoltrate al `WearPlaybackService`.
 */
object TileActions {

    /** Extra dell'Intent che contiene il nome dell'azione. */
    const val EXTRA_ACTION = "com.cappielloantonio.tempo.wear.tile.extra.ACTION"

    const val TOGGLE = "toggle"
    const val NEXT = "next"
    const val PREVIOUS = "previous"
    const val RESUME = "resume"

    val ALLOWED: Set<String> = setOf(TOGGLE, NEXT, PREVIOUS, RESUME)
}
