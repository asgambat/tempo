package com.cappielloantonio.tempo.companion;

import android.util.Log;

import com.cappielloantonio.tempo.weartransfer.CompanionPayloads;
import com.cappielloantonio.tempo.weartransfer.CompanionStatus;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;
import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

/**
 * Riceve `/tempo/status` dal watch. Il servizio è dichiarato solo nei flavor con Play Services
 * (`tempo`, `play`), quindi `notquitemy` non lo vede e non serve GMS per usare l'app.
 */
public class WearStatusListenerService extends WearableListenerService {
    private static final String TAG = "WearStatusListener";

    @Override
    public void onMessageReceived(MessageEvent event) {
        if (event == null || !CompanionPayloads.PATH_STATUS.equals(event.getPath())) return;

        byte[] data = event.getData();

        if (data == null || data.length == 0) {
            Log.i(TAG, "Empty status message");
            return;
        }

        try {
            CompanionStatus status = new Gson()
                    .fromJson(new String(data, StandardCharsets.UTF_8), CompanionStatus.class);

            if (status == null) {
                Log.w(TAG, "Unreadable status message");
                return;
            }

            WearStatusStore.save(getApplicationContext(), status);
            Log.i(TAG, "Status received: " + status.state);
        } catch (Exception exception) {
            Log.e(TAG, "Unreadable status message", exception);
        }
    }
}
