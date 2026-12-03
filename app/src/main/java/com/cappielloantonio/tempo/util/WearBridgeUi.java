package com.cappielloantonio.tempo.util;

import androidx.annotation.StringRes;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.weartransfer.WearTransfer;

/** Messaggi condivisi dalle tre azioni del companion (login, album, impostazioni). */
public final class WearBridgeUi {

    private WearBridgeUi() {
    }

    @StringRes
    public static int resultMessage(WearTransfer.Result result) {
        switch (result) {
            case SENT:
                return R.string.wear_send_sent;
            case NO_WATCH:
                return R.string.wear_send_no_watch;
            case NO_SERVICES:
                return R.string.wear_send_no_services;
            default:
                return R.string.wear_send_error;
        }
    }
}
