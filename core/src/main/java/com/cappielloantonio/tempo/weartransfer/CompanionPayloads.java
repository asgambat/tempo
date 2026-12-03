package com.cappielloantonio.tempo.weartransfer;

import java.util.List;

/** Costanti del protocollo v1 (piano 014 §4). I nomi dei campi JSON sono il contratto con `:wear`. */
public final class CompanionPayloads {

    public static final int PROTOCOL_VERSION = 1;
    public static final int MAX_ALBUMS = 20;

    public static final String CAPABILITY = "tempo_wear_companion";

    public static final String PATH_ACCOUNT = "/tempo/account";
    public static final String PATH_SETTINGS = "/tempo/settings";
    public static final String PATH_DOWNLOAD_PREFIX = "/tempo/downloads/";
    public static final String PATH_REVOKE = "/tempo/revoke";
    public static final String PATH_STATUS = "/tempo/status";

    /** Credenziali del server in uso sul telefono. */
    public static class AccountPayload {
        public int version = PROTOCOL_VERSION;
        public String serverUrl;
        public String serverId;
        public String username;
        public String password;
        public String token;
        public String salt;
        public boolean lowSecurity;
        public String serverName;
        public String requestId;
        public long sentAt;
    }

    public static class SettingsPayload {
        public int version = PROTOCOL_VERSION;
        public int limitGb;
        public boolean wifiOnly;
        public boolean autoEvict;
        public String requestId;
        public long updatedAt;
    }

    public static class DownloadPayload {
        public int version = PROTOCOL_VERSION;
        public String requestId;
        public List<String> albumIds;
        public List<String> albumNames;
        public long estimatedBytes;
        public long requestedAt;
    }

    public static class RevokePayload {
        public int version = PROTOCOL_VERSION;
        public String requestId;
    }

    private CompanionPayloads() {
    }
}
