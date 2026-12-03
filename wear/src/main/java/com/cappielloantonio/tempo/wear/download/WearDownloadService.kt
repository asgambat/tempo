package com.cappielloantonio.tempo.wear.download

import android.app.Notification
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.cappielloantonio.tempo.wear.R

/**
 * Download in background del watch (`foregroundServiceType="dataSync"`).
 *
 * Un solo download alla volta (impostato in [WearDownloadUtil]) e nessuno scheduler: il watch non
 * ha vincoli di batteria/ricarica da inseguire e non vogliamo download che ripartano da soli dopo
 * un riavvio. La ripresa avviene quando l'app torna in primo piano e il servizio riparte.
 */
@OptIn(UnstableApi::class)
class WearDownloadService : DownloadService(
    FOREGROUND_NOTIFICATION_ID,
    FOREGROUND_UPDATE_INTERVAL_MS,
    DOWNLOAD_CHANNEL_ID,
    R.string.download_channel_name,
    R.drawable.ic_download,
) {

    override fun getDownloadManager(): DownloadManager = WearDownloadUtil.downloadManager(this)

    /** Nessuno scheduler: niente download programmati a batteria/rete, né receiver di boot. */
    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int,
    ): Notification = DownloadNotificationHelper(this, DOWNLOAD_CHANNEL_ID)
        .buildProgressNotification(
            this,
            R.drawable.ic_download,
            null,
            null,
            downloads,
            notMetRequirements,
        )

    private companion object {
        const val FOREGROUND_NOTIFICATION_ID = 2_001
        const val FOREGROUND_UPDATE_INTERVAL_MS = 1_000L
        const val DOWNLOAD_CHANNEL_ID = "wear_downloads"
    }
}
