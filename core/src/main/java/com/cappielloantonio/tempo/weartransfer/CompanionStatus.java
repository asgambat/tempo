package com.cappielloantonio.tempo.weartransfer;

/** Ultimo stato scritto dal watch in `/tempo/status`. */
public class CompanionStatus {

    public int version;
    /** `applied`, `needs_confirmation`, `rejected`, `queued`, `no_space`, `revoked`. */
    public String state;
    public String message;
    /** SHA-256(serverId + username) dell'account del watch: nessun'altra informazione. */
    public String accountHash;
    public int limitGb;
    public boolean wifiOnly;
    public boolean autoEvict;
    public long updatedAt;

    public boolean isApplied() {
        return "applied".equals(state) || "queued".equals(state);
    }
}
