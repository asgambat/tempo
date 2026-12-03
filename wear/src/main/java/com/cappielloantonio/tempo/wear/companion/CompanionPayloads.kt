package com.cappielloantonio.tempo.wear.companion

import com.google.gson.Gson

/**
 * Protocollo companion v1 (piano 014 §4). I nomi dei campi JSON sono il contratto con `:companion`
 * (`CompanionPayloads.java`): non rinominarli senza versionare il protocollo.
 */
object CompanionPayloads {

    const val PROTOCOL_VERSION = 1

    const val CAPABILITY = "tempo_wear_companion"

    const val PATH_ACCOUNT = "/tempo/account"
    const val PATH_SETTINGS = "/tempo/settings"
    const val PATH_DOWNLOAD_PREFIX = "/tempo/downloads/"
    const val PATH_REVOKE = "/tempo/revoke"
    const val PATH_STATUS = "/tempo/status"

    data class Account(
        val version: Int = 0,
        val serverUrl: String? = null,
        val serverId: String? = null,
        val username: String? = null,
        val password: String? = null,
        val token: String? = null,
        val salt: String? = null,
        val lowSecurity: Boolean = false,
        val serverName: String? = null,
        val requestId: String? = null,
        val sentAt: Long = 0L,
    )

    data class Settings(
        val version: Int = 0,
        val limitGb: Int = 8,
        val wifiOnly: Boolean = false,
        val autoEvict: Boolean = true,
        val requestId: String? = null,
        val updatedAt: Long = 0L,
    )

    data class DownloadRequest(
        val version: Int = 0,
        val requestId: String? = null,
        val albumIds: List<String>? = null,
        val albumNames: List<String>? = null,
        val estimatedBytes: Long = 0L,
        val requestedAt: Long = 0L,
    )

    data class Status(
        val version: Int = PROTOCOL_VERSION,
        val state: String? = null,
        val message: String? = null,
        val accountHash: String? = null,
        val limitGb: Int = 8,
        val wifiOnly: Boolean = false,
        val autoEvict: Boolean = true,
        val updatedAt: Long = System.currentTimeMillis(),
    )

    fun <T> decode(bytes: ByteArray?, type: Class<T>): T? = runCatching {
        Gson().fromJson(String(bytes ?: return null, Charsets.UTF_8), type)
    }.getOrNull()

    fun <T> decode(json: String?, type: Class<T>): T? = runCatching {
        Gson().fromJson(json ?: return null, type)
    }.getOrNull()

    fun encode(payload: Any): ByteArray = Gson().toJson(payload).toByteArray(Charsets.UTF_8)
}
