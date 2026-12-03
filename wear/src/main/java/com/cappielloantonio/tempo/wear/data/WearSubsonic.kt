package com.cappielloantonio.tempo.wear.data

import android.net.Uri
import com.cappielloantonio.tempo.subsonic.Subsonic
import com.cappielloantonio.tempo.subsonic.SubsonicPreferences

/**
 * Client Subsonic della sessione del watch.
 *
 * Gli URL di `stream`/`getCoverArt` portano le credenziali (p/t/s) come quelli costruiti in
 * `MusicUtil` sul telefono: non vanno mai loggati, nemmeno in debug.
 */
class WearSubsonic(private val sessionStore: SessionStore) {

    @Volatile
    private var subsonic: Subsonic? = null

    fun refresh(): Subsonic? {
        val session = sessionStore.session()
        subsonic = session?.let { createClient(it) }
        return subsonic
    }

    fun client(): Subsonic? = subsonic ?: refresh()

    fun params(): Map<String, String>? = client()?.params

    fun streamUrl(mediaId: String): String? = buildUrl("stream", mediaId, null)

    fun coverUrl(coverArtId: String?, size: Int = 300): String? {
        if (coverArtId.isNullOrBlank()) return null
        return buildUrl("getCoverArt", coverArtId, size)
    }

    private fun buildUrl(endpoint: String, id: String, size: Int?): String? {
        val client = client() ?: return null
        val params = client.params

        val builder = StringBuilder(client.url)
            .append(endpoint)
            .append("?u=")
            .append(Uri.encode(params["u"]))

        params["p"]?.let { builder.append("&p=").append(it) }
        params["s"]?.let { builder.append("&s=").append(it) }
        params["t"]?.let { builder.append("&t=").append(it) }
        params["v"]?.let { builder.append("&v=").append(it) }
        params["c"]?.let { builder.append("&c=").append(Uri.encode(it)) }

        if (size != null) builder.append("&size=").append(size)
        builder.append("&id=").append(Uri.encode(id))

        return builder.toString()
    }

    companion object {
        const val CLIENT_NAME = "Tempo Wear"

        fun createClient(session: SessionStore.Session): Subsonic =
            Subsonic(SubsonicPreferences().apply {
                serverUrl = session.serverUrl
                username = session.username
                clientName = CLIENT_NAME
                setAuthentication(session.password, session.token, session.salt, session.lowSecurity)
            })
    }
}
