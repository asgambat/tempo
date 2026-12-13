package com.cappielloantonio.tempo.weartransfer;

import android.content.Context;

import java.util.List;

/**
 * Ponte opzionale telefono → watch (piano 014, Fase 5).
 *
 * Vive in `:core` e non in `:app` perché il modulo `:companion` deve poterla implementare: se
 * stesse in `:app` (che è un'application) si creerebbe una dipendenza circolare. Il codice di
 * `:app` in `main` vede solo questa interfaccia e il suo holder; i flavor con Google Play Services
 * registrano l'implementazione reale in `Flavors`, `notquitemy` non registra nulla.
 *
 * Il companion è una comodità, mai un requisito: se non è registrato ogni chiamata non esiste e la
 * UI nasconde le voci relative (piano 014 §1).
 */
public interface WearTransfer {

    /** Esito immediato della spedizione; l'applicazione sul watch arriva nel data item di stato. */
    enum Result {
        SENT,
        NO_WATCH,
        NO_SERVICES,
        ERROR
    }

    interface Callback {
        void onResult(Result result);
    }

    interface StatusCallback {
        /** `null` se il watch non ha mai scritto uno stato. */
        void onStatus(CompanionStatus status);
    }

    interface CheckCallback {
        void onReport(WearConnectionReport report);
    }

    boolean isAvailable(Context context);

    /** Credenziali: sempre via `MessageClient`, mai persistite nello store del Data Layer. */
    void sendAccount(Context context, CompanionPayloads.AccountPayload account, Callback callback);

    void sendSettings(Context context, int limitGb, boolean wifiOnly, boolean autoEvict, Callback callback);

    /** Massimo {@link com.cappielloantonio.tempo.weartransfer.CompanionPayloads#MAX_ALBUMS} album. */
    void sendDownloadRequest(Context context, List<String> albumIds, List<String> albumNames, long estimatedBytes, Callback callback);

    void revoke(Context context, Callback callback);

    void fetchStatus(Context context, StatusCallback callback);

    /**
     * Diagnostica del collegamento: Play Services presente, orologio raggiungibile, stato mai
     * ricevuto. Serve perché `Result.SENT` dice solo che la scrittura locale è riuscita.
     */
    void checkConnection(Context context, CheckCallback callback);
}
