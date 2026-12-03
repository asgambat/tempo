package com.cappielloantonio.tempo.companion;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import com.cappielloantonio.tempo.weartransfer.CompanionPayloads;
import com.cappielloantonio.tempo.weartransfer.CompanionStatus;
import com.cappielloantonio.tempo.weartransfer.WearTransfer;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.wearable.CapabilityClient;
import com.google.android.gms.wearable.CapabilityInfo;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataItemBuffer;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;
import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Implementazione del bridge con il watch (piano 014).
 *
 * Regole: le credenziali viaggiano solo come **messaggio** (non persistito dal Data Layer), il resto
 * come **data item** con ack scritto dal watch in `/tempo/status`. Nessuna chiamata a GMS è
 * obbligatoria: se Play Services o il watch mancano si risponde `NO_SERVICES`/`NO_WATCH` e la UI
 * nasconde le voci.
 */
public class WearCompanionClient implements WearTransfer {
    private static final String TAG = "WearCompanionClient";

    private final Gson gson = new Gson();

    private interface NodeAction {
        void run(Node node);
    }

    @Override
    public boolean isAvailable(Context context) {
        try {
            return GoogleApiAvailability.getInstance()
                    .isGooglePlayServicesAvailable(context.getApplicationContext()) == ConnectionResult.SUCCESS;
        } catch (Exception exception) {
            Log.e(TAG, "Play Services availability check failed", exception);
            return false;
        }
    }

    @Override
    public void sendAccount(Context context, CompanionPayloads.AccountPayload account, Callback callback) {
        if (account.requestId == null) account.requestId = UUID.randomUUID().toString();
        account.version = CompanionPayloads.PROTOCOL_VERSION;
        account.sentAt = System.currentTimeMillis();

        sendMessage(context, CompanionPayloads.PATH_ACCOUNT, toBytes(account), callback);
    }

    @Override
    public void sendSettings(Context context, int limitGb, boolean wifiOnly, boolean autoEvict, Callback callback) {
        CompanionPayloads.SettingsPayload payload = new CompanionPayloads.SettingsPayload();
        payload.limitGb = limitGb;
        payload.wifiOnly = wifiOnly;
        payload.autoEvict = autoEvict;
        payload.requestId = UUID.randomUUID().toString();
        payload.updatedAt = System.currentTimeMillis();

        putData(context, CompanionPayloads.PATH_SETTINGS, toBytes(payload), callback);
    }

    @Override
    public void sendDownloadRequest(Context context, List<String> albumIds, List<String> albumNames, long estimatedBytes, Callback callback) {
        if (albumIds == null || albumIds.isEmpty()) {
            callback.onResult(Result.ERROR);
            return;
        }

        CompanionPayloads.DownloadPayload payload = new CompanionPayloads.DownloadPayload();
        payload.requestId = UUID.randomUUID().toString();
        payload.albumIds = albumIds.subList(0, Math.min(albumIds.size(), CompanionPayloads.MAX_ALBUMS));
        payload.albumNames = albumNames;
        payload.estimatedBytes = estimatedBytes;
        payload.requestedAt = System.currentTimeMillis();

        putData(context, CompanionPayloads.PATH_DOWNLOAD_PREFIX + payload.requestId, toBytes(payload), callback);
    }

    @Override
    public void revoke(Context context, Callback callback) {
        CompanionPayloads.RevokePayload payload = new CompanionPayloads.RevokePayload();
        payload.requestId = UUID.randomUUID().toString();

        sendMessage(context, CompanionPayloads.PATH_REVOKE, toBytes(payload), callback);
    }

    @Override
    public void fetchStatus(Context context, StatusCallback callback) {
        if (!isAvailable(context)) {
            callback.onStatus(null);
            return;
        }

        try {
            Wearable.getDataClient(context.getApplicationContext())
                    .getDataItems(Uri.parse("wear://*/" + CompanionPayloads.PATH_STATUS))
                    .addOnSuccessListener(buffer -> callback.onStatus(newest(buffer)))
                    .addOnFailureListener(exception -> {
                        Log.e(TAG, "Status request failed", exception);
                        callback.onStatus(null);
                    });
        } catch (Exception exception) {
            Log.e(TAG, "Status request failed", exception);
            callback.onStatus(null);
        }
    }

    private CompanionStatus newest(DataItemBuffer buffer) {
        CompanionStatus newest = null;

        try {
            for (DataItem item : buffer) {
                byte[] data = item.getData();
                if (data == null) continue;

                CompanionStatus status = gson.fromJson(new String(data, StandardCharsets.UTF_8), CompanionStatus.class);
                if (status != null && (newest == null || status.updatedAt > newest.updatedAt)) {
                    newest = status;
                }
            }
        } catch (Exception exception) {
            Log.e(TAG, "Unreadable status item", exception);
        } finally {
            buffer.release();
        }

        return newest;
    }

    private void sendMessage(Context context, String path, byte[] payload, Callback callback) {
        withNode(context, node -> {
            try {
                Wearable.getMessageClient(context.getApplicationContext())
                        .sendMessage(node.getId(), path, payload)
                        .addOnSuccessListener(id -> callback.onResult(Result.SENT))
                        .addOnFailureListener(exception -> {
                            Log.e(TAG, "Message failed", exception);
                            callback.onResult(Result.ERROR);
                        });
            } catch (Exception exception) {
                Log.e(TAG, "Message failed", exception);
                callback.onResult(Result.ERROR);
            }
        }, callback);
    }

    private void putData(Context context, String path, byte[] payload, Callback callback) {
        withNode(context, node -> {
            try {
                // Data item sul nodo locale: il Data Layer lo replica al watch da solo, non serve
                // indirizzarlo con l'authority (a differenza dei messaggi).
                Wearable.getDataClient(context.getApplicationContext())
                        .putDataItem(PutDataRequest.create(path).setData(payload))
                        .addOnSuccessListener(item -> callback.onResult(Result.SENT))
                        .addOnFailureListener(exception -> {
                            Log.e(TAG, "Data item failed", exception);
                            callback.onResult(Result.ERROR);
                        });
            } catch (Exception exception) {
                Log.e(TAG, "Data item failed", exception);
                callback.onResult(Result.ERROR);
            }
        }, callback);
    }

    private void withNode(Context context, NodeAction action, Callback callback) {
        if (!isAvailable(context)) {
            callback.onResult(Result.NO_SERVICES);
            return;
        }

        try {
            Wearable.getCapabilityClient(context.getApplicationContext())
                    .getCapability(CompanionPayloads.CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                    .addOnSuccessListener(info -> {
                        Node node = pick(info);
                        if (node == null) {
                            callback.onResult(Result.NO_WATCH);
                        } else {
                            action.run(node);
                        }
                    })
                    .addOnFailureListener(exception -> {
                        Log.e(TAG, "Capability lookup failed", exception);
                        callback.onResult(Result.NO_SERVICES);
                    });
        } catch (Exception exception) {
            Log.e(TAG, "Capability lookup failed", exception);
            callback.onResult(Result.NO_SERVICES);
        }
    }

    private Node pick(CapabilityInfo info) {
        Node fallback = null;

        for (Node node : info.getNodes()) {
            if (node.isNearby()) return node;
            if (fallback == null) fallback = node;
        }

        return fallback;
    }

    private byte[] toBytes(Object payload) {
        return gson.toJson(payload).getBytes(StandardCharsets.UTF_8);
    }
}
