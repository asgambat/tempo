package com.cappielloantonio.tempo.wear.data

import java.net.URI

/** Normalizzazione dell'URL del server decisa nel wizard di setup (docs/WEAR-SCREENS.md §12.3). */
sealed interface NormalizedServer {
    data class Ok(val url: String, val insecure: Boolean) : NormalizedServer
    data class Error(val kind: UrlError) : NormalizedServer
}

enum class UrlError {
    EMPTY,
    MALFORMED,
    UNSUPPORTED_SCHEME,
    QUERY_OR_FRAGMENT,
}

fun normalizeServerUrl(raw: String): NormalizedServer {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return NormalizedServer.Error(UrlError.EMPTY)

    val withScheme = if (SCHEME_REGEX.containsMatchIn(trimmed)) trimmed else "https://$trimmed"

    val uri = try {
        URI(withScheme)
    } catch (exception: Exception) {
        return NormalizedServer.Error(UrlError.MALFORMED)
    }

    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") {
        return NormalizedServer.Error(UrlError.UNSUPPORTED_SCHEME)
    }
    if (uri.rawQuery != null || uri.rawFragment != null) {
        return NormalizedServer.Error(UrlError.QUERY_OR_FRAGMENT)
    }
    if (uri.userInfo != null || uri.host.isNullOrBlank()) {
        return NormalizedServer.Error(UrlError.MALFORMED)
    }

    var path = (uri.path ?: "").trimEnd('/')
    // `Subsonic.getUrl()` aggiunge già `/rest/`: incollare l'endpoint completo è l'errore più comune.
    if (path.endsWith("/rest")) path = path.removeSuffix("/rest").trimEnd('/')

    val port = if (uri.port != -1) ":${uri.port}" else ""
    val url = "$scheme://${uri.host}$port$path"

    return NormalizedServer.Ok(url = url, insecure = scheme == "http")
}

private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

/** Stesso formato del telefono: hex dei codepoint, prefisso `enc:`. */
fun passwordHexEncoding(plainPassword: String): String =
    "enc:" + plainPassword.map { Integer.toHexString(it.code) }.joinToString("")
