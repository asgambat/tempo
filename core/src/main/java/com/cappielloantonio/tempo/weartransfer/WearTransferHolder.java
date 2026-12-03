package com.cappielloantonio.tempo.weartransfer;

import android.content.Context;

/** Implementazione singola, registrata dai flavor con GMS; `null` in `notquitemy`. */
public final class WearTransferHolder {

    private static volatile WearTransfer instance;

    private WearTransferHolder() {
    }

    public static void register(WearTransfer transfer) {
        instance = transfer;
    }

    public static WearTransfer get() {
        return instance;
    }

    /** True solo se il bridge è registrato e Google Play Services è utilizzabile. */
    public static boolean isAvailable(Context context) {
        WearTransfer transfer = instance;
        return transfer != null && transfer.isAvailable(context);
    }
}
