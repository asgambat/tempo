package com.cappielloantonio.tempo.companion;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.cappielloantonio.tempo.weartransfer.CompanionStatus;
import com.google.gson.Gson;

/**
 * Ultimo stato arrivato dal watch **come messaggio**.
 *
 * Gli item del Data Layer possono restare fermi (firma diversa, account diverso, sincronizzazione
 * differita): il messaggio invece arriva subito quando i due dispositivi sono collegati. Lo stato
 * del messaggio è la copia di riserva letta da `fetchStatus`.
 */
public final class WearStatusStore {
    private static final String TAG = "WearStatusStore";
    private static final String NAME = "wear_companion_status";
    private static final String KEY_STATUS = "last_status";

    private WearStatusStore() {
    }

    public static void save(Context context, CompanionStatus status) {
        try {
            context.getApplicationContext()
                    .getSharedPreferences(NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_STATUS, new Gson().toJson(status))
                    .apply();
        } catch (Exception exception) {
            Log.e(TAG, "Status not saved", exception);
        }
    }

    /** `null` se il watch non ha mai risposto con un messaggio. */
    public static CompanionStatus read(Context context) {
        try {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(NAME, Context.MODE_PRIVATE);

            String json = prefs.getString(KEY_STATUS, null);
            if (json == null) return null;

            return new Gson().fromJson(json, CompanionStatus.class);
        } catch (Exception exception) {
            Log.e(TAG, "Status not readable", exception);
            return null;
        }
    }
}
