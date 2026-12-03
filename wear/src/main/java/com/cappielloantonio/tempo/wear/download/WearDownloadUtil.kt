package com.cappielloantonio.tempo.wear.download

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import java.io.File
import java.util.concurrent.Executors

/**
 * Cache e `DownloadManager` del watch.
 *
 * Due cache separate, come sul telefono:
 * - **download**: `filesDir/downloads`, `NoOpCacheEvictor`; lo sfratto lo decide
 *   [DownloadRepository] (tetto 8 GB configurabile), non la cache;
 * - **streaming**: `cacheDir/streaming_cache`, LRU 256 MB, si scala sotto la precedente in lettura.
 *
 * Chiave di cache = `id` del brano ricavato dall'URL di stream: gli URL contengono `u`/`t`/`s` e
 * cambiano a ogni token, quindi non possono essere la chiave. Così un album scaricato continua a
 * essere riproducibile anche dopo un nuovo login, anche offline.
 */
@OptIn(UnstableApi::class)
object WearDownloadUtil {

    private val lock = Any()

    @Volatile
    private var databaseProvider: DatabaseProvider? = null

    @Volatile
    private var httpDataSourceFactory: DefaultHttpDataSource.Factory? = null

    @Volatile
    private var downloadCache: SimpleCache? = null

    @Volatile
    private var streamingCache: SimpleCache? = null

    @Volatile
    private var downloadManager: DownloadManager? = null

    @Volatile
    private var cacheDataSourceFactory: DataSource.Factory? = null

    fun httpDataSourceFactory(): DataSource.Factory = synchronized(lock) {
        httpDataSourceFactory ?: DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .also { httpDataSourceFactory = it }
    }

    fun cacheKeyFor(uri: Uri): String =
        uri.getQueryParameter("id")?.takeIf { it.isNotBlank() } ?: uri.toString()

    fun downloadCache(context: Context): Cache = synchronized(lock) {
        downloadCache ?: SimpleCache(
            File(context.applicationContext.filesDir, DOWNLOAD_DIRECTORY),
            NoOpCacheEvictor(),
            databaseProvider(context),
        ).also { downloadCache = it }
    }

    fun streamingCache(context: Context): Cache = synchronized(lock) {
        streamingCache ?: SimpleCache(
            File(context.applicationContext.cacheDir, STREAMING_CACHE_DIRECTORY),
            LeastRecentlyUsedCacheEvictor(STREAMING_CACHE_BYTES),
            databaseProvider(context),
        ).also { streamingCache = it }
    }

    /**
     * Sorgente del player: prima il download (sola lettura), poi la cache di streaming, poi la rete.
     * Un brano già scaricato non tocca la rete nemmeno se il server è irraggiungibile.
     */
    fun mediaSourceFactory(context: Context): MediaSource.Factory =
        DefaultMediaSourceFactory(dataSourceFactory(context))

    fun dataSourceFactory(context: Context): DataSource.Factory = synchronized(lock) {
        cacheDataSourceFactory ?: run {
            val appContext = context.applicationContext
            val streaming = streamingCache(appContext)

            val streamingFactory = CacheDataSource.Factory()
                .setCache(streaming)
                .setUpstreamDataSourceFactory(
                    DefaultDataSource.Factory(appContext, httpDataSourceFactory())
                )
                .setCacheWriteDataSinkFactory(CacheDataSink.Factory().setCache(streaming))
                .setCacheKeyFactory(CacheKeyFactory { dataSpec -> cacheKeyFor(dataSpec.uri) })
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

            CacheDataSource.Factory()
                .setCache(downloadCache(appContext))
                .setUpstreamDataSourceFactory(streamingFactory)
                .setCacheWriteDataSinkFactory(null)
                .setCacheKeyFactory(CacheKeyFactory { dataSpec -> cacheKeyFor(dataSpec.uri) })
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .also { cacheDataSourceFactory = it }
        }
    }

    fun downloadManager(context: Context): DownloadManager = synchronized(lock) {
        downloadManager ?: run {
            val appContext = context.applicationContext
            DownloadManager(
                appContext,
                databaseProvider(appContext),
                downloadCache(appContext),
                httpDataSourceFactory(),
                Executors.newFixedThreadPool(DOWNLOAD_THREADS),
            ).apply {
                // Un solo download alla volta: due flussi in parallelo scaldano il watch senza
                // guadagnare velocità.
                setMaxParallelDownloads(1)
                downloadManager = this
            }
        }
    }

    private fun databaseProvider(context: Context): DatabaseProvider = synchronized(lock) {
        databaseProvider ?: StandaloneDatabaseProvider(context.applicationContext)
            .also { databaseProvider = it }
    }

    private const val DOWNLOAD_DIRECTORY = "downloads"
    private const val STREAMING_CACHE_DIRECTORY = "streaming_cache"
    private const val STREAMING_CACHE_BYTES = 256L * 1024L * 1024L
    private const val DOWNLOAD_THREADS = 2
}
