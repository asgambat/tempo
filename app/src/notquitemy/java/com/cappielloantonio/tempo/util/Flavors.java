package com.cappielloantonio.tempo.util;

import android.content.Context;

public class Flavors {
    public static void initializeCastContext(Context context) {

    }

    /**
     * Nessun companion su questo flavor (telefono senza Google Play Services): il bridge resta non
     * registrato, le voci Wear non compaiono e il watch è pienamente standalone (piano 014 §1).
     */
    public static void initializeWearTransfer(Context context) {

    }
}
