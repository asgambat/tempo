package com.cappielloantonio.tempo.interfaces;

import androidx.annotation.Keep;

@Keep
public interface DownloadProgressCallback {

    default void onDownloadRetry(String mediaId) {
    }

    default void onDownloadCancel(String mediaId) {
    }
}
