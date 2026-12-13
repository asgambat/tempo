package com.cappielloantonio.tempo.util;

import androidx.annotation.StringRes;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.weartransfer.CompanionPayloads;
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

    /**
     * Credenziali del server in uso, pronte per il watch (piano 014 §6): `null` se il telefono non
     * ha ancora un account. Stesso payload usato dal menu della pagina server e dalle impostazioni.
     */
    public static CompanionPayloads.AccountPayload accountPayload() {
        String server = Preferences.getServer();
        String user = Preferences.getUser();
        String address = Preferences.getInUseServerAddress();

        if (server == null || user == null || address == null) return null;

        CompanionPayloads.AccountPayload account = new CompanionPayloads.AccountPayload();
        account.serverUrl = address;
        account.serverId = Preferences.getServerId();
        account.username = user;
        account.password = Preferences.getPassword();
        account.token = Preferences.getToken();
        account.salt = Preferences.getSalt();
        account.lowSecurity = Preferences.isLowScurity();
        account.serverName = server;

        return account;
    }
}
