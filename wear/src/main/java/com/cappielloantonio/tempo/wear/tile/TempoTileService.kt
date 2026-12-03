package com.cappielloantonio.tempo.wear.tile

import android.content.ComponentName
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.ContainerDimension
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders.CONTENT_SCALE_MODE_CROP
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.TEXT_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_CENTER
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders.AndroidImageResourceByResId
import androidx.wear.protolayout.ResourceBuilders.ImageResource
import androidx.wear.protolayout.ResourceBuilders.InlineImageResource
import androidx.wear.protolayout.layout.basicImage
import androidx.wear.protolayout.layout.box
import androidx.wear.protolayout.layout.column
import androidx.wear.protolayout.layout.row
import androidx.wear.protolayout.layout.spacer
import androidx.wear.protolayout.material3.ButtonDefaults
import androidx.wear.protolayout.material3.CircularProgressIndicatorDefaults
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.buttonGroup
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconButton
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.background
import androidx.wear.protolayout.modifiers.clip
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.tile
import androidx.wear.tiles.timeline
import androidx.wear.tiles.timelineEntry
import com.cappielloantonio.tempo.wear.MainActivity
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.WearRoutes
import com.cappielloantonio.tempo.wear.playback.QueueTrack
import kotlinx.coroutines.CancellationException
import kotlin.time.Duration.Companion.seconds

/**
 * Tile del quadrante (piano 016).
 *
 * F2: controlli media (precedente / play-pausa / successivo) e ripresa della coda salvata senza
 * aprire l'app. F3: copertina circolare presa da cache (il download avviene in background nel
 * servizio, mai dentro la richiesta del tile). Il tile legge solo stato locale: sessione,
 * connettività, snapshot del player e coda persistita.
 */
class TempoTileService : Material3TileService() {

    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val state = try {
            TileStateResolver(context).resolve()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // Un errore locale non deve mai lasciare il tile nero: si mostra lo stato vuoto.
            Log.w(TAG, "Unable to resolve tile state", error)
            TileState.Idle(null)
        }

        val layout = try {
            // Copertina solo da cache: niente rete qui. Se manca, il servizio la scarica in
            // background e forza un nuovo aggiornamento (vedi TileArtwork.prefetch).
            val artwork = if (state is TileState.NowPlaying) {
                TileArtwork.load(context, state.track)
            } else {
                null
            }

            // Cache miss: prepara la copertina in background senza bloccare questa risposta. Se il
            // prefetch era già fallito, questo è il punto in cui si ritenta quando il tile torna
            // visibile.
            if (state is TileState.NowPlaying && artwork == null) {
                TileArtwork.prefetch(context, state.track)
            }

            val content = when (state) {
                is TileState.NowPlaying -> nowPlayingLayout(state, artwork)
                is TileState.Idle -> idleLayout(state.track)
                is TileState.Offline -> offlineLayout(state.track)
                TileState.NotConfigured -> notConfiguredLayout()
            }
            backgrounded(content)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.w(TAG, "Unable to build tile layout", error)
            backgrounded(fallbackLayout())
        }

        // Il refresh automatico serve solo mentre suona: in pausa gli aggiornamenti arrivano push.
        val freshness = if (state is TileState.NowPlaying && state.isPlaying) 60.seconds else null

        return tile(
            timeline = timeline(timelineEntry(layout)),
            freshness = freshness,
        )
    }

    /**
     * Il tile non ha un background proprio: senza questo, se il tema dinamico è chiaro mentre il
     * quadrante è nero, testi e pulsanti diventano invisibili. Il colore segue il color scheme,
     * quindi resta leggibile in entrambi i temi.
     */
    private fun MaterialScope.backgrounded(content: LayoutElement): LayoutElement =
        box(
            content,
            width = expand(),
            height = expand(),
            modifier = LayoutModifier.background(colorScheme.background),
            horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
            verticalAlignment = VERTICAL_ALIGN_CENTER,
        )

    private fun MaterialScope.nowPlayingLayout(
        state: TileState.NowPlaying,
        artwork: TileArtwork.Data?,
    ): LayoutElement =
        primaryLayout(
            titleSlot = { titleText() },
            mainSlot = { nowPlayingContent(state, artwork) },
            onClick = openPlayerClickable(CLICK_OPEN_PLAYER),
        )

    private fun MaterialScope.nowPlayingContent(
        state: TileState.NowPlaying,
        artwork: TileArtwork.Data?,
    ): LayoutElement =
        box(
            column(
                row(
                    artworkVisual(
                        artwork = artwork,
                        progress = state.progress,
                        showProgress = state.durationMs > 0L,
                    ),
                    spacer(width = dp(8f)),
                    trackTextColumn(
                        title = state.track.displayTitle(context.getString(R.string.tile_unknown_track)),
                        subtitle = state.track.artist,
                        status = context.getString(
                            if (state.isPlaying) R.string.tile_status_playing else R.string.tile_status_paused
                        ),
                    ),
                    width = expand(),
                    verticalAlignment = VERTICAL_ALIGN_CENTER,
                ),
                spacer(height = dp(6f)),
                // `buttonGroup` riempie la larghezza ma allinea i figli a sinistra: per centrare i
                // tre controlli lo si lascia a larghezza naturale dentro un box centrato.
                box(
                    buttonGroup(width = wrap(), height = dp(48f)) {
                        buttonGroupItem {
                            iconButton(
                                onClick = tileActionClickable(CLICK_PREVIOUS, TileActions.PREVIOUS),
                                iconContent = { icon(tileIcon(R.drawable.ic_tile_previous)) },
                                modifier = LayoutModifier.contentDescription(
                                    context.getString(R.string.tile_previous)
                                ),
                                colors = with(ButtonDefaults) { filledTonalButtonColors() },
                            )
                        }
                        buttonGroupItem {
                            iconButton(
                                onClick = tileActionClickable(CLICK_TOGGLE, TileActions.TOGGLE),
                                iconContent = {
                                    icon(
                                        tileIcon(
                                            if (state.isPlaying) R.drawable.ic_tile_pause
                                            else R.drawable.ic_tile_play
                                        )
                                    )
                                },
                                modifier = LayoutModifier.contentDescription(
                                    context.getString(
                                        if (state.isPlaying) R.string.tile_pause else R.string.tile_play
                                    )
                                ),
                            )
                        }
                        buttonGroupItem {
                            iconButton(
                                onClick = tileActionClickable(CLICK_NEXT, TileActions.NEXT),
                                iconContent = { icon(tileIcon(R.drawable.ic_tile_next)) },
                                modifier = LayoutModifier.contentDescription(
                                    context.getString(R.string.tile_next)
                                ),
                                colors = with(ButtonDefaults) { filledTonalButtonColors() },
                            )
                        }
                    },
                    width = expand(),
                    horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
                ),
                width = expand(),
                horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
            ),
            width = expand(),
            height = expand(),
            horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
            verticalAlignment = VERTICAL_ALIGN_CENTER,
        )

    private fun MaterialScope.artworkVisual(
        artwork: TileArtwork.Data?,
        progress: Float,
        showProgress: Boolean,
    ): LayoutElement {
        val cover = if (artwork != null) {
            protoLayoutScope.basicImage(
                resource = inlineImage(artwork),
                width = dp(48f),
                height = dp(48f),
                modifier = LayoutModifier.clip(shapes.full),
                contentScaleMode = CONTENT_SCALE_MODE_CROP,
            )
        } else {
            box(
                icon(
                    tileIcon(R.drawable.ic_tile_music),
                    width = dp(24f),
                    height = dp(24f),
                    tintColor = colorScheme.onSurfaceVariant,
                ),
                width = dp(48f),
                height = dp(48f),
                modifier = LayoutModifier.background(colorScheme.surfaceContainer).clip(shapes.full),
                horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
                verticalAlignment = VERTICAL_ALIGN_CENTER,
            )
        }

        // L'anello vive attorno alla copertina: non consuma spazio orizzontale e rende visibile il
        // progresso aggiornato dai push (ticker throttled) e dalla freshness del sistema.
        if (!showProgress) {
            return box(
                cover,
                width = dp(56f),
                height = dp(56f),
                horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
                verticalAlignment = VERTICAL_ALIGN_CENTER,
            )
        }

        return box(
            cover,
            circularProgressIndicator(
                staticProgress = progress,
                size = dp(56f),
                strokeWidth = CircularProgressIndicatorDefaults.SMALL_STROKE_WIDTH,
                colors = with(CircularProgressIndicatorDefaults) {
                    filledTonalProgressIndicatorColors()
                },
            ),
            width = dp(56f),
            height = dp(56f),
            horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
            verticalAlignment = VERTICAL_ALIGN_CENTER,
        )
    }

    /**
     * Immagine inline **compressa** (WebP): il formato resta `IMAGE_FORMAT_UNDEFINED`, quindi il
     * renderer la decodifica con `BitmapFactory`. È molto più piccola dell'ARGB grezzo e non ha
     * vincoli di dimensione dei byte.
     */
    private fun inlineImage(artwork: TileArtwork.Data): ImageResource =
        ImageResource.Builder()
            .setInlineResource(
                InlineImageResource.Builder()
                    .setData(artwork.bytes)
                    .setWidthPx(artwork.width)
                    .setHeightPx(artwork.height)
                    .build()
            )
            .build()

    private fun MaterialScope.idleLayout(track: QueueTrack?): LayoutElement {
        // Su un quadrante da 192 dp l'header (icona + titolo) e la EdgeButton lasciano ~90 dp al
        // main slot: con la riga di scorciatoie (48 dp) ci sta una sola riga di testo. Sopra il
        // breakpoint Wear (225 dp) si mostra anche l'artista e il titolo può andare a capo.
        val compact = deviceConfiguration.screenHeightDp < BREAKPOINT_HEIGHT_DP

        return primaryLayout(
            titleSlot = { titleText() },
            mainSlot = {
                box(
                    column(
                        trackTextColumn(
                            title = track?.displayTitle(context.getString(R.string.tile_unknown_track))
                                ?: context.getString(R.string.tile_idle_empty),
                            subtitle = if (compact) null else track?.artist,
                            status = null,
                            titleMaxLines = if (compact) 1 else 2,
                        ),
                        spacer(height = dp(6f)),
                        shortcutsRow(),
                        width = expand(),
                        horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
                    ),
                    width = expand(),
                    height = expand(),
                    horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
                    verticalAlignment = VERTICAL_ALIGN_CENTER,
                )
            },
            bottomSlot = {
                if (track != null) {
                    textEdgeButton(onClick = tileActionClickable(CLICK_RESUME, TileActions.RESUME)) {
                        text(context.getString(R.string.tile_resume).layoutString)
                    }
                } else {
                    textEdgeButton(onClick = openAppClickable(CLICK_OPEN_APP_BUTTON)) {
                        text(context.getString(R.string.tile_open_app).layoutString)
                    }
                }
            },
            onClick = openAppClickable(CLICK_OPEN_APP),
        )
    }

    /**
     * Scorciatoie Album / Cerca / Download del tile inattivo. Stesso schema dei controlli media:
     * `buttonGroup` a larghezza naturale dentro un box centrato, così i tre pulsanti restano
     * centrati su ogni quadrante.
     */
    private fun MaterialScope.shortcutsRow(): LayoutElement =
        box(
            buttonGroup(width = wrap(), height = dp(48f)) {
                buttonGroupItem {
                    iconButton(
                        onClick = openRouteClickable(CLICK_ALBUMS, WearRoutes.ALBUMS),
                        iconContent = { icon(tileIcon(R.drawable.ic_tile_albums)) },
                        modifier = LayoutModifier.contentDescription(
                            context.getString(R.string.tile_albums)
                        ),
                        colors = with(ButtonDefaults) { filledTonalButtonColors() },
                    )
                }
                buttonGroupItem {
                    iconButton(
                        onClick = openRouteClickable(CLICK_SEARCH, WearRoutes.SEARCH),
                        iconContent = { icon(tileIcon(R.drawable.ic_tile_search)) },
                        modifier = LayoutModifier.contentDescription(
                            context.getString(R.string.tile_search)
                        ),
                        colors = with(ButtonDefaults) { filledTonalButtonColors() },
                    )
                }
                buttonGroupItem {
                    iconButton(
                        onClick = openRouteClickable(CLICK_DOWNLOADS, WearRoutes.DOWNLOADS),
                        iconContent = { icon(tileIcon(R.drawable.ic_tile_downloads)) },
                        modifier = LayoutModifier.contentDescription(
                            context.getString(R.string.tile_downloads)
                        ),
                        colors = with(ButtonDefaults) { filledTonalButtonColors() },
                    )
                }
            },
            width = expand(),
            horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
        )

    private fun MaterialScope.offlineLayout(track: QueueTrack?): LayoutElement =
        primaryLayout(
            titleSlot = { titleText() },
            mainSlot = {
                trackContent(
                    title = context.getString(R.string.tile_offline),
                    subtitle = track?.displayTitle(context.getString(R.string.tile_unknown_track)),
                    status = context.getString(R.string.tile_offline_hint),
                )
            },
            bottomSlot = {
                // Offline: "Riprendi" solo se il brano corrente è già sul watch (la coda salvata
                // parte senza rete). Con un brano remoto si apre l'app, dove Download e Player
                // restano disponibili.
                if (track?.localPath?.isNotBlank() == true) {
                    textEdgeButton(onClick = tileActionClickable(CLICK_RESUME, TileActions.RESUME)) {
                        text(context.getString(R.string.tile_resume).layoutString)
                    }
                } else {
                    textEdgeButton(onClick = openAppClickable(CLICK_OPEN_APP_BUTTON)) {
                        text(context.getString(R.string.tile_open_app).layoutString)
                    }
                }
            },
            onClick = openAppClickable(CLICK_OPEN_APP),
        )

    private fun MaterialScope.notConfiguredLayout(): LayoutElement =
        primaryLayout(
            titleSlot = { titleText() },
            mainSlot = {
                trackContent(
                    title = context.getString(R.string.tile_title),
                    subtitle = null,
                    status = context.getString(R.string.tile_not_configured),
                )
            },
            bottomSlot = {
                textEdgeButton(onClick = openAppClickable(CLICK_OPEN_APP_BUTTON)) {
                    text(context.getString(R.string.tile_configure).layoutString)
                }
            },
            onClick = openAppClickable(CLICK_OPEN_APP),
        )

    /** Layout di emergenza: se qualcosa va storto il tile resta usabile e leggibile. */
    private fun MaterialScope.fallbackLayout(): LayoutElement =
        primaryLayout(
            titleSlot = { titleText() },
            mainSlot = {
                trackContent(
                    title = context.getString(R.string.tile_title),
                    subtitle = null,
                    status = context.getString(R.string.tile_idle_empty),
                )
            },
            bottomSlot = {
                textEdgeButton(onClick = openAppClickable(CLICK_OPEN_APP_BUTTON)) {
                    text(context.getString(R.string.tile_open_app).layoutString)
                }
            },
            onClick = openAppClickable(CLICK_OPEN_APP),
        )

    private fun MaterialScope.titleText(): LayoutElement =
        text(context.getString(R.string.tile_title).layoutString)

    private fun MaterialScope.trackContent(
        title: String,
        subtitle: String?,
        status: String,
    ): LayoutElement =
        box(
            trackTextColumn(title, subtitle, status),
            width = expand(),
            height = expand(),
            horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
            verticalAlignment = VERTICAL_ALIGN_CENTER,
        )

    private fun MaterialScope.trackTextColumn(
        title: String,
        subtitle: String?,
        status: String?,
        width: ContainerDimension = expand(),
        titleMaxLines: Int = 2,
    ): LayoutElement {
        val children = buildList<LayoutElement> {
            add(
                text(
                    text = title.layoutString,
                    typography = Typography.TITLE_SMALL,
                    maxLines = titleMaxLines,
                    alignment = TEXT_ALIGN_CENTER,
                    overflow = TEXT_OVERFLOW_ELLIPSIZE,
                )
            )
            subtitle?.takeIf { it.isNotBlank() }?.let {
                add(
                    text(
                        text = it.layoutString,
                        typography = Typography.BODY_SMALL,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        alignment = TEXT_ALIGN_CENTER,
                        overflow = TEXT_OVERFLOW_ELLIPSIZE,
                    )
                )
            }
            status?.takeIf { it.isNotBlank() }?.let {
                add(
                    text(
                        text = it.layoutString,
                        typography = Typography.LABEL_SMALL,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        alignment = TEXT_ALIGN_CENTER,
                    )
                )
            }
        }

        return column(
            *children.toTypedArray(),
            width = width,
            horizontalAlignment = HORIZONTAL_ALIGN_CENTER,
        )
    }

    private fun MaterialScope.openAppClickable(id: String): ModifiersBuilders.Clickable =
        ModifiersBuilders.Clickable.Builder()
            .setId(id)
            .setOnClick(
                ActionBuilders.launchAction(ComponentName(context, MainActivity::class.java))
            )
            .build()

    private fun MaterialScope.openPlayerClickable(id: String): ModifiersBuilders.Clickable =
        ModifiersBuilders.Clickable.Builder()
            .setId(id)
            .setOnClick(
                ActionBuilders.launchAction(
                    ComponentName(context, MainActivity::class.java),
                    mapOf(MainActivity.EXTRA_OPEN_PLAYER to ActionBuilders.booleanExtra(true)),
                )
            )
            .build()

    /**
     * Scorciatoia verso una schermata dell'app. `launchAction` accetta solo un'Activity: si apre
     * `MainActivity` con `EXTRA_OPEN_ROUTE`, che il grafo traduce in una `navigate` (stessa
     * Activity `singleTask`, nessuna nuova destinazione nel flusso).
     */
    private fun MaterialScope.openRouteClickable(
        id: String,
        route: String,
    ): ModifiersBuilders.Clickable =
        ModifiersBuilders.Clickable.Builder()
            .setId(id)
            .setOnClick(
                ActionBuilders.launchAction(
                    ComponentName(context, MainActivity::class.java),
                    mapOf(MainActivity.EXTRA_OPEN_ROUTE to ActionBuilders.stringExtra(route)),
                )
            )
            .build()

    private fun MaterialScope.tileActionClickable(
        id: String,
        action: String,
    ): ModifiersBuilders.Clickable =
        ModifiersBuilders.Clickable.Builder()
            .setId(id)
            .setOnClick(
                ActionBuilders.launchAction(
                    ComponentName(context, TileActionActivity::class.java),
                    mapOf(TileActions.EXTRA_ACTION to ActionBuilders.stringExtra(action)),
                )
            )
            .build()

    private fun tileIcon(@DrawableRes resId: Int): ImageResource =
        ImageResource.Builder()
            .setAndroidResourceByResId(
                AndroidImageResourceByResId.Builder()
                    .setResourceId(resId)
                    .build()
            )
            .build()

    private fun QueueTrack.displayTitle(fallback: String): String =
        title?.takeIf { it.isNotBlank() } ?: album?.takeIf { it.isNotBlank() } ?: fallback

    private companion object {
        const val TAG = "TempoTileService"

        /** Breakpoint Wear: sotto questa altezza il tile è considerato "piccolo" (192 dp). */
        const val BREAKPOINT_HEIGHT_DP = 225

        const val CLICK_OPEN_APP = "open_app"
        const val CLICK_OPEN_APP_BUTTON = "open_app_button"
        const val CLICK_OPEN_PLAYER = "open_player"
        const val CLICK_PREVIOUS = "previous"
        const val CLICK_TOGGLE = "toggle"
        const val CLICK_NEXT = "next"
        const val CLICK_RESUME = "resume"
        const val CLICK_ALBUMS = "albums"
        const val CLICK_SEARCH = "search"
        const val CLICK_DOWNLOADS = "downloads"
    }
}
