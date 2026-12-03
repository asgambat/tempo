package com.cappielloantonio.tempo.util;

import android.content.Context;

import com.cappielloantonio.tempo.companion.WearCompanionClient;
import com.cappielloantonio.tempo.weartransfer.WearTransferHolder;
import com.google.android.gms.cast.framework.CastContext;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;

public class Flavors {
    public static void initializeCastContext(Context context) {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS)
            CastContext.getSharedInstance(context);
    }

    /**
     * Companion watch (piano 014): registra l'implementazione reale del bridge. Senza Play Services
     * resta `null` e la UI nasconde le voci Wear; il watch funziona comunque da solo.
     */
    public static void initializeWearTransfer(Context context) {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS)
            WearTransferHolder.register(new WearCompanionClient());
    }
}
