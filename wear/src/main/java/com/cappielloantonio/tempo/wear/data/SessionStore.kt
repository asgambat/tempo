package com.cappielloantonio.tempo.wear.data

import android.content.Context
import android.content.SharedPreferences
import java.net.URI

/**
 * Sessione Subsonic del watch.
 *
 * Come sul telefono non salviamo mai la password in chiaro: con l'autenticazione token si
 * persistono solo `token` e `salt`. Con "bassa sicurezza" si salva la password codificata
 * `enc:<hex>` (stesso formato di `MusicUtil.passwordHexEncoding`), perché il server vecchio
 * la vuole nel parametro `p`.
 */
class SessionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val searchPrefs: SharedPreferences =
        context.getSharedPreferences(SEARCH_PREFS_NAME, Context.MODE_PRIVATE)

    data class Session(
        val serverUrl: String,
        val username: String,
        val password: String?,
        val token: String?,
        val salt: String?,
        val lowSecurity: Boolean,
        val displayName: String,
    )

    fun session(): Session? {
        val url = prefs.getString(KEY_URL, null) ?: return null
        val username = prefs.getString(KEY_USER, null) ?: return null
        val password = prefs.getString(KEY_PASSWORD, null)
        val token = prefs.getString(KEY_TOKEN, null)
        val salt = prefs.getString(KEY_SALT, null)

        if (password == null && (token == null || salt == null)) return null

        return Session(
            serverUrl = url,
            username = username,
            password = password,
            token = token,
            salt = salt,
            lowSecurity = prefs.getBoolean(KEY_LOW_SECURITY, false),
            displayName = prefs.getString(KEY_NAME, null) ?: hostOf(url),
        )
    }

    fun save(session: Session) {
        prefs.edit()
            .putString(KEY_URL, session.serverUrl)
            .putString(KEY_USER, session.username)
            .putString(KEY_PASSWORD, session.password)
            .putString(KEY_TOKEN, session.token)
            .putString(KEY_SALT, session.salt)
            .putBoolean(KEY_LOW_SECURITY, session.lowSecurity)
            .putString(KEY_NAME, session.displayName)
            .apply()
    }

    /** Logout: rimuove solo la sessione, non le ricerche recenti. */
    fun clear() {
        prefs.edit().clear().apply()
    }

    fun recentSearches(): List<String> =
        searchPrefs.getString(KEY_RECENT_SEARCHES, null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            ?: emptyList()

    fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return

        val updated = (listOf(clean) + recentSearches().filterNot { it.equals(clean, ignoreCase = true) })
            .take(MAX_RECENT_SEARCHES)

        searchPrefs.edit().putString(KEY_RECENT_SEARCHES, updated.joinToString("\n")).apply()
    }

    fun clearRecentSearches() {
        searchPrefs.edit().remove(KEY_RECENT_SEARCHES).apply()
    }

    companion object {
        private const val PREFS_NAME = "wear_session"
        private const val SEARCH_PREFS_NAME = "wear_search"
        private const val KEY_URL = "server_url"
        private const val KEY_USER = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_TOKEN = "token"
        private const val KEY_SALT = "salt"
        private const val KEY_LOW_SECURITY = "low_security"
        private const val KEY_NAME = "display_name"
        private const val KEY_RECENT_SEARCHES = "recent_searches"
        private const val MAX_RECENT_SEARCHES = 5

        fun hostOf(serverUrl: String): String =
            try {
                URI(serverUrl).host ?: serverUrl
            } catch (exception: Exception) {
                serverUrl
            }
    }
}
