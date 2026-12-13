package com.cappielloantonio.tempo.companion;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.cappielloantonio.tempo.weartransfer.CompanionPayloads;
import com.cappielloantonio.tempo.weartransfer.CompanionStatus;
import com.cappielloantonio.tempo.weartransfer.WearConnectionReport;
import com.cappielloantonio.tempo.weartransfer.WearTransfer;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.wearable.CapabilityClient;
import com.google.android.gms.wearable.CapabilityInfo;
import com.google.android.gms.wearable.DataClient;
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

    /** Attesa fra la richiesta dello stato e la lettura: il watch deve poter rispondere. */
    private static final long STATUS_DELAY_MS = 1500L;

    private final Gson gson = new Gson();
    private final Handler handler = new Handler(Looper.getMainLooper());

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

        Log.i(TAG, "Sending settings: limit " + limitGb + " GB, Wi-Fi only " + wifiOnly + ", auto evict " + autoEvict);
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

        // Prima si chiede al watch di riscrivere il suo stato, poi si legge: senza la richiesta si
        // vedrebbe solo l'ultimo item sincronizzato, che può essere vecchissimo o assente.
        requestStatus(context);
        handler.postDelayed(() -> readStatus(context, callback), STATUS_DELAY_MS);
    }

    @Override
    public void checkConnection(Context context, CheckCallback callback) {
        WearConnectionReport report = new WearConnectionReport();
        report.playServices = isAvailable(context);

        if (!report.playServices) {
            Log.i(TAG, "Check: Play Services unavailable");
            callback.onReport(report);
            return;
        }

        try {
            Wearable.getCapabilityClient(context.getApplicationContext())
                    .getCapability(CompanionPayloads.CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                    .addOnSuccessListener(info -> {
                        report.nodes = info.getNodes().size();

                        Node node = pick(info);
                        if (node != null) report.nodeName = node.getDisplayName();

                        Log.i(TAG, "Check: " + report.nodes + " node(s) with the capability"
                                + (node == null ? "" : ", " + node.getDisplayName()));

                        if (node != null) requestStatus(context);

                        handler.postDelayed(() -> readStatus(context, status -> {
                            report.statusSeen = status != null;
                            report.statusUpdatedAt = status != null ? status.updatedAt : 0L;

                            Log.i(TAG, "Check: status " + (report.statusSeen ? "present" : "missing"));
                            callback.onReport(report);
                        }), STATUS_DELAY_MS);
                    })
                    .addOnFailureListener(exception -> {
                        Log.e(TAG, "Check failed", exception);
                        callback.onReport(report);
                    });
        } catch (Exception exception) {
            Log.e(TAG, "Check failed", exception);
            callback.onReport(report);
        }
    }

    /** Chiede al watch di riscrivere lo stato: risponde via data item **e** via messaggio. */
    private void requestStatus(Context context) {
        withNode(context, node -> {
            try {
                Wearable.getMessageClient(context.getApplicationContext())
                        .sendMessage(node.getId(), CompanionPayloads.PATH_STATUS, new byte[0]);

                Log.i(TAG, "Status requested from " + node.getDisplayName());
            } catch (Exception exception) {
                Log.e(TAG, "Status request failed", exception);
            }
        }, result -> Log.i(TAG, "Status request: " + result));
    }

    /**
     * Ultimo stato: item del Data Layer, oppure l'ultimo arrivato **come messaggio** (copre il caso
     * in cui gli item non sincronizzano: l'orologio è raggiungibile e i messaggi passano).
     */
    private void readStatus(Context context, StatusCallback callback) {
        readStatusItem(context, status -> callback.onStatus(status != null ? status : WearStatusStore.read(context)));
    }

    /** Lettura dell'ultimo `/tempo/status` come item, con ripiego su tutti gli item. */
    private void readStatusItem(Context context, StatusCallback callback) {
        try {
            DataClient client = Wearable.getDataClient(context.getApplicationContext());

            // `PATH_STATUS` porta già la barra iniziale: la URI è `wear://<nodo>/tempo/status`.
            // Unire i due pezzi con un'altra "/" dava `wear://<nodo>//tempo/status`, che non
            // combacia con nessun item e lasciava lo stato per sempre "sconosciuto".
            client.getDataItems(Uri.parse("wear://*" + CompanionPayloads.PATH_STATUS))
                    .addOnSuccessListener(buffer -> {
                        CompanionStatus status = newest(buffer);

                        if (status != null) {
                            callback.onStatus(status);
                            return;
                        }

                        // Ripiego: se il filtro per URI non trova nulla si leggono tutti gli item.
                        client.getDataItems()
                                .addOnSuccessListener(all -> callback.onStatus(newest(all)))
                                .addOnFailureListener(exception -> {
                                    Log.e(TAG, "Status request failed", exception);
                                    callback.onStatus(null);
                                });
                    })
                    .addOnFailureListener(exception -> {
                        Log.e(TAG, "Status request failed", exception);
                        callback.onStatus(null);
                    });
        } catch (Exception exception) {
            Log.e(TAG, "Status request failed", exception);
            callback.onStatus(null);
        }
    }

    /** Più recente fra gli item `/tempo/status` del buffer; `null` se non ce n'è nessuno. */
    private CompanionStatus newest(DataItemBuffer buffer) {
        CompanionStatus newest = null;

        try {
            for (DataItem item : buffer) {
                if (!CompanionPayloads.PATH_STATUS.equals(item.getUri().getPath())) continue;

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

        if (newest == null) Log.i(TAG, "No status item from the watch yet");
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
                        .putDataItem(PutDataRequest.create(path).setData(payload).setUrgent())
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
                            Log.i(TAG, "No reachable node with the capability (" + info.getNodes().size() + " found)");
                            callback.onResult(Result.NO_WATCH);
                        } else {
                            Log.i(TAG, "Using node " + node.getDisplayName());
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
