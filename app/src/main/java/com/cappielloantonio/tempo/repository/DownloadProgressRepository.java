package com.cappielloantonio.tempo.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadService;

import com.cappielloantonio.tempo.model.DownloadProgress;
import com.cappielloantonio.tempo.service.DownloaderService;
import com.cappielloantonio.tempo.util.DownloadUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Download in corso e falliti, presi dal `DownloadManager` di Media3.
 *
 * La tabella Room contiene solo i download completati (v. `DownloadRepository`), quindi
 * l'avanzamento e i fallimenti non si possono leggere da lì: `getCurrentDownloads()` è una lettura
 * bloccante sull'indice e gira sempre su un thread dedicato, mai sul main thread. Le notifiche del
 * manager arrivano sul main thread e rilanciano la lettura.
 */
@UnstableApi
public class DownloadProgressRepository {
    private static final String TAG = "DownloadProgressRepository";

    private final Context context;
    private final DownloadManager downloadManager;
    private final DownloadRepository downloadRepository;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final MutableLiveData<List<DownloadProgress>> liveDownloads =
            new MutableLiveData<>(Collections.emptyList());

    private boolean listening;

    private final DownloadManager.Listener listener = new DownloadManager.Listener() {
        @Override
        public void onDownloadChanged(@NonNull DownloadManager downloadManager, @NonNull Download download, @Nullable Exception finalException) {
            if (finalException != null) {
                Log.e(TAG, "Download failed: " + download.request.id, finalException);
            }

            refresh();
        }

        @Override
        public void onDownloadRemoved(@NonNull DownloadManager downloadManager, @NonNull Download download) {
            refresh();
        }
    };

    public DownloadProgressRepository(Context context) {
        this.context = context.getApplicationContext();
        this.downloadManager = DownloadUtil.getDownloadManager(this.context);
        this.downloadRepository = new DownloadRepository();
    }

    public LiveData<List<DownloadProgress>> getLiveDownloads() {
        if (!listening) {
            listening = true;
            downloadManager.addListener(listener);
            refresh();
        }

        return liveDownloads;
    }

    /** Riaccoda un download fallito o in pausa con la stessa richiesta. */
    public void retry(String mediaId) {
        new Thread(() -> {
            try {
                Download download = downloadManager.getDownloadIndex().getDownload(mediaId);

                if (download != null) {
                    DownloadService.sendAddDownload(context, DownloaderService.class, download.request, false);
                }
            } catch (Exception exception) {
                Log.e(TAG, "Could not retry download", exception);
            }
        }, "tempo-download-retry").start();
    }

    public void cancel(String mediaId) {
        DownloadService.sendRemoveDownload(context, DownloaderService.class, mediaId, false);
        downloadRepository.delete(mediaId);
    }

    private void refresh() {
        new Thread(() -> {
            List<DownloadProgress> progress = new ArrayList<>();

            try {
                for (Download download : downloadManager.getCurrentDownloads()) {
                    // I completati sono già nella tabella Room; `getCurrentDownloads()` non
                    // restituisce quelli rimossi.
                    if (download.state == Download.STATE_COMPLETED) continue;

                    progress.add(toProgress(download));
                }
            } catch (Exception exception) {
                Log.e(TAG, "Could not read current downloads", exception);
            }

            List<DownloadProgress> snapshot = progress;
            mainHandler.post(() -> liveDownloads.setValue(snapshot));
        }, "tempo-download-progress").start();
    }

    private DownloadProgress toProgress(Download download) {
        com.cappielloantonio.tempo.model.Download model = downloadRepository.getDownload(download.request.id);

        String title = model != null && model.getTitle() != null ? model.getTitle() : download.request.id;
        String subtitle = model != null
                ? (model.getAlbum() != null ? model.getAlbum() : model.getArtist() != null ? model.getArtist() : "")
                : "";

        int percent = -1;
        if (download.getPercentDownloaded() >= 0f) {
            percent = (int) download.getPercentDownloaded();
        }

        return new DownloadProgress(
                download.request.id,
                title,
                subtitle == null ? "" : subtitle,
                percent,
                download.state == Download.STATE_STOPPED,
                download.state == Download.STATE_FAILED
        );
    }
}
