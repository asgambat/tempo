package com.cappielloantonio.tempo.wear.companion

import android.content.Context
import android.util.Log
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.container
import com.cappielloantonio.tempo.wear.data.SessionStore
import com.cappielloantonio.tempo.wear.data.WearPreferences
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Riceve le intenzioni del telefono (piano 014). Il companion è opzionale: tutto quello che arriva
 * qui è replicabile a mano dal watch, e nessuna funzione core dipende da questa classe.
 */
class CompanionBridge(private val context: Context) {

    private val store = CompanionStore(context)
    private val notifier = CompanionNotifier(context)
    private val container = context.container()

    fun handleAccount(bytes: ByteArray?) {
        val account = CompanionPayloads.decode(bytes, CompanionPayloads.Account::class.java)

        if (account == null || account.version > CompanionPayloads.PROTOCOL_VERSION) {
            return status("rejected", context.getString(R.string.companion_rejected))
        }

        // Il rifiuto dice **quale** dato manca: "Credenziali incomplete" da solo non aiutava a
        // capire se il problema fosse il telefono, l'account o il payload.
        val missing = missingField(account)
        if (missing != null) {
            Log.w(TAG, "Account rejected, missing: $missing")
            return status("rejected", context.getString(R.string.companion_invalid_reason, missing))
        }

        val incoming = toSession(account)
            ?: return status("rejected", context.getString(R.string.companion_invalid))

        val current = container.sessionStore.session()

        when {
            current == null || sameAccount(current, incoming) -> apply(account, incoming)
            else -> {
                store.setPending(account)
                notifier.askConfirmation(incoming.displayName)
                status(
                    "needs_confirmation",
                    context.getString(R.string.companion_needs_confirmation, incoming.displayName),
                    hash(account),
                )
            }
        }
    }

    /** "Sostituisci" dalla notifica: applica l'account in attesa. */
    fun applyPending() {
        val account = store.pending() ?: return
        val session = toSession(account) ?: return status("rejected", context.getString(R.string.companion_invalid))

        apply(account, session)
    }

    /** "Ignora": nessuna modifica all'account del watch. */
    fun ignorePending() {
        store.setPending(null)
        status("rejected", context.getString(R.string.companion_ignored))
    }

    fun handleSettings(bytes: ByteArray?) {
        val settings = CompanionPayloads.decode(bytes, CompanionPayloads.Settings::class.java)

        if (settings == null) {
            Log.w(TAG, "Unreadable settings payload")
            return
        }

        Log.i(TAG, "Settings received: limit ${settings.limitGb} GB, Wi-Fi only ${settings.wifiOnly}, auto evict ${settings.autoEvict}")

        if (settings.version > CompanionPayloads.PROTOCOL_VERSION) {
            return status("rejected", context.getString(R.string.companion_rejected))
        }

        container.preferences.downloadLimitGb =
            settings.limitGb.takeIf { it in WearPreferences.LIMIT_OPTIONS }
                ?: container.preferences.downloadLimitGb
        container.preferences.wifiOnly = settings.wifiOnly
        container.preferences.autoEvict = settings.autoEvict
        container.downloads.refresh()

        val message = context.getString(R.string.companion_settings)
        notifier.message(message)
        status("applied", message)
    }

    suspend fun handleDownloads(bytes: ByteArray?) = withContext(Dispatchers.IO) {
        val request = CompanionPayloads.decode(bytes, CompanionPayloads.DownloadRequest::class.java)
            ?: return@withContext

        if (request.version > CompanionPayloads.PROTOCOL_VERSION) {
            return@withContext status("rejected", context.getString(R.string.companion_rejected))
        }

        var queued = 0
        var failed = 0

        for (albumId in request.albumIds.orEmpty().take(MAX_ALBUMS)) {
            val album = runCatching { container.music.album(albumId) }.getOrNull()
            if (album == null) {
                failed++
                continue
            }

            if (container.downloads.downloadAlbum(album, allowMetered = true) == null) queued++ else failed++
        }

        val message = if (failed == 0) {
            context.getString(R.string.companion_downloads, queued)
        } else {
            context.getString(R.string.companion_downloads_partial, queued, failed)
        }

        notifier.message(message)
        status(if (queued == 0 && failed > 0) "no_space" else "queued", message)
    }

    /** "Scollega" dal telefono: cancella il pending e lo stato, **non** l'account del watch. */
    fun revoke() {
        store.setPending(null)
        val message = context.getString(R.string.companion_revoked)
        notifier.message(message)
        status("revoked", message)
    }

    private fun apply(account: CompanionPayloads.Account, session: SessionStore.Session) {
        container.sessionStore.save(session)
        container.refreshSession()
        store.setPending(null)
        notifier.applied(session.displayName)
        status("applied", context.getString(R.string.companion_applied, session.displayName), hash(account))
    }

    /** Nome tradotto del primo dato indispensabile che manca; `null` se c'è tutto. */
    private fun missingField(account: CompanionPayloads.Account): String? = when {
        account.serverUrl.isNullOrBlank() -> context.getString(R.string.companion_missing_url)
        account.username.isNullOrBlank() -> context.getString(R.string.companion_missing_user)
        account.password.isNullOrBlank() &&
            (account.token.isNullOrBlank() || account.salt.isNullOrBlank()) ->
            context.getString(R.string.companion_missing_auth)
        else -> null
    }

    private fun toSession(account: CompanionPayloads.Account): SessionStore.Session? {
        val url = account.serverUrl?.takeIf { it.isNotBlank() } ?: return null
        val user = account.username?.takeIf { it.isNotBlank() } ?: return null
        val hasPassword = !account.password.isNullOrBlank()
        if (!hasPassword && (account.token.isNullOrBlank() || account.salt.isNullOrBlank())) return null

        return SessionStore.Session(
            serverUrl = url,
            username = user,
            password = account.password,
            token = account.token,
            salt = account.salt,
            lowSecurity = account.lowSecurity,
            displayName = account.serverName?.takeIf { it.isNotBlank() } ?: SessionStore.hostOf(url),
        )
    }

    /**
     * Riscrive `/tempo/status` all'avvio dell'app. Senza questo il telefono vedeva uno stato solo
     * dopo un invio riuscito: un canale rotto e un canale mai usato sembravano la stessa cosa.
     * Non cambia l'esito già salvato (se c'è): aggiorna ora e valori correnti.
     */
    fun publishStatus(target: String? = null) {
        val last = store.lastStatus()

        status(
            state = last?.state ?: "alive",
            message = last?.message ?: context.getString(R.string.companion_alive),
            accountHash = last?.accountHash,
            target = target,
        )
    }

    /**
     * Il watch non salva il `serverId`: l'identità dell'account è server + utente (scostamento
     * documentato in `plans/014-wear-companion.md`).
     */
    private fun sameAccount(current: SessionStore.Session, incoming: SessionStore.Session): Boolean =
        current.serverUrl == incoming.serverUrl && current.username == incoming.username

    private fun hash(account: CompanionPayloads.Account): String = runCatching {
        MessageDigest.getInstance("SHA-256")
            .digest("${account.serverId.orEmpty()}${account.username.orEmpty()}".toByteArray())
            .joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    private fun status(state: String, message: String, accountHash: String? = null, target: String? = null) {
        val status = CompanionPayloads.Status(
            state = state,
            message = message,
            accountHash = accountHash,
            limitGb = container.preferences.downloadLimitGb,
            wifiOnly = container.preferences.wifiOnly,
            autoEvict = container.preferences.autoEvict,
            updatedAt = System.currentTimeMillis(),
        )

        store.saveStatus(status)

        val bytes = CompanionPayloads.encode(status)

        // Best effort: senza GMS o fuori rete lo stato resta solo locale. `setUrgent` chiede la
        // consegna immediata invece della sincronizzazione differita.
        runCatching {
            Wearable.getDataClient(context).putDataItem(
                PutDataRequest.create(CompanionPayloads.PATH_STATUS)
                    .setData(bytes)
                    .setUrgent()
            ).addOnSuccessListener { Log.i(TAG, "Status item written") }
                .addOnFailureListener { Log.w(TAG, "Status item not written", it) }
        }.onFailure { Log.w(TAG, "Status item not written", it) }

        // Lo stato viaggia **anche** come messaggio: gli item possono restare fermi per firma,
        // account o risparmio energetico, i messaggi arrivano subito al telefono.
        sendStatusMessage(bytes, target)
    }

    /**
     * Invio del messaggio di stato. Con `target` si risponde al nodo che ha chiesto lo stato;
     * senza `target` si manda a tutti i nodi collegati (avvio dell'app).
     */
    private fun sendStatusMessage(bytes: ByteArray, target: String? = null) {
        runCatching {
            val messages = Wearable.getMessageClient(context)

            if (target != null) {
                sendTo(messages, target, bytes)
                return@runCatching
            }

            Wearable.getNodeClient(context).getConnectedNodes()
                .addOnSuccessListener { nodes: List<Node> ->
                    for (node in nodes) sendTo(messages, node.id, bytes)
                }
                .addOnFailureListener { exception ->
                    Log.w(TAG, "No connected node for the status", exception)
                }
        }.onFailure { exception -> Log.w(TAG, "Status message not sent", exception) }
    }

    private fun sendTo(messages: MessageClient, nodeId: String, bytes: ByteArray) {
        messages.sendMessage(nodeId, CompanionPayloads.PATH_STATUS, bytes)
            .addOnSuccessListener { Log.i(TAG, "Status sent to $nodeId") }
            .addOnFailureListener { exception -> Log.w(TAG, "Status not sent to $nodeId", exception) }
    }

    companion object {
        private const val TAG = "CompanionBridge"
        private const val MAX_ALBUMS = 20
    }
}
