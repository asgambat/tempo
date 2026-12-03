package com.cappielloantonio.tempo.wear.companion

import android.content.Context

/**
 * Stato locale del companion: account in attesa di conferma e ultimo stato scritto verso il telefono.
 * Non contiene password aggiuntive rispetto a `SessionStore`: il pending esiste solo tra il
 * messaggio del telefono e la conferma dell'utente, e viene cancellato appena applicato o ignorato.
 */
class CompanionStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun pending(): CompanionPayloads.Account? =
        CompanionPayloads.decode(prefs.getString(KEY_PENDING, null), CompanionPayloads.Account::class.java)

    fun setPending(account: CompanionPayloads.Account?) {
        val value = account?.let { String(CompanionPayloads.encode(it), Charsets.UTF_8) }
        prefs.edit().putString(KEY_PENDING, value).apply()
    }

    fun lastStatus(): CompanionPayloads.Status? =
        CompanionPayloads.decode(prefs.getString(KEY_STATUS, null), CompanionPayloads.Status::class.java)

    fun saveStatus(status: CompanionPayloads.Status) {
        prefs.edit().putString(KEY_STATUS, String(CompanionPayloads.encode(status), Charsets.UTF_8)).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val NAME = "wear_companion"
        private const val KEY_PENDING = "pending_account"
        private const val KEY_STATUS = "last_status"
    }
}
