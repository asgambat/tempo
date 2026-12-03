package com.cappielloantonio.tempo.wear.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cappielloantonio.tempo.wear.AppContainer
import com.cappielloantonio.tempo.wear.data.ErrorKind
import com.cappielloantonio.tempo.wear.data.NormalizedServer
import com.cappielloantonio.tempo.wear.data.SubsonicException
import com.cappielloantonio.tempo.wear.data.UrlError
import com.cappielloantonio.tempo.wear.data.VerifiedSession
import com.cappielloantonio.tempo.wear.data.normalizeServerUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URI

enum class SetupError {
    EMPTY_SERVER,
    EMPTY_USER,
    EMPTY_PASSWORD,
    INVALID_URL,
    UNSUPPORTED_SCHEME,
    QUERY_OR_FRAGMENT,
    INSECURE_CONFIRMATION,
    AUTH,
    FORBIDDEN,
    NOT_FOUND,
    NETWORK,
    TLS,
    SERVER,
    UNKNOWN,
}

data class SetupUiState(
    val step: Int = 0,
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val lowSecurity: Boolean = false,
    val normalizedUrl: String? = null,
    val insecure: Boolean = false,
    val connecting: Boolean = false,
    val error: SetupError? = null,
    val verified: VerifiedSession? = null,
)

/**
 * Wizard in 4 passi (server, utente, password, verifica): un solo campo focusable per schermata,
 * account salvato solo dopo un `ping` riuscito.
 */
class SetupViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(SetupUiState())
    val state: StateFlow<SetupUiState> = _state.asStateFlow()

    private var verifying = false

    fun prefill(server: String?, username: String?) {
        _state.update {
            it.copy(
                server = server?.takeIf(String::isNotBlank) ?: it.server,
                username = username?.takeIf(String::isNotBlank) ?: it.username,
            )
        }
        updatePreview()
    }

    fun onServerChange(value: String) {
        _state.update { it.copy(server = value, error = null) }
        updatePreview()
    }

    fun onUsernameChange(value: String) {
        _state.update { it.copy(username = value, error = null) }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, error = null) }
    }

    fun onLowSecurityChange(value: Boolean) {
        _state.update { it.copy(lowSecurity = value) }
    }

    fun next() {
        when (_state.value.step) {
            0 -> {
                val normalized = normalizeServerUrl(_state.value.server)
                if (normalized is NormalizedServer.Ok) {
                    _state.update {
                        it.copy(
                            step = 1,
                            normalizedUrl = normalized.url,
                            insecure = normalized.insecure,
                            error = null,
                        )
                    }
                } else {
                    _state.update { it.copy(error = (normalized as NormalizedServer.Error).kind.asSetupError()) }
                }
            }

            1 -> {
                if (_state.value.username.isBlank()) {
                    _state.update { it.copy(error = SetupError.EMPTY_USER) }
                } else {
                    _state.update { it.copy(step = 2, error = null) }
                }
            }

            2 -> {
                if (_state.value.password.isBlank()) {
                    _state.update { it.copy(error = SetupError.EMPTY_PASSWORD) }
                } else {
                    _state.update { it.copy(step = 3, error = null) }
                    connect()
                }
            }
        }
    }

    fun back() {
        if (_state.value.connecting) return
        when (_state.value.step) {
            0 -> Unit
            3 -> _state.update { it.copy(step = 2, verified = null, error = null) }
            else -> _state.update { it.copy(step = it.step - 1, error = null) }
        }
    }

    fun edit() {
        _state.update { it.copy(step = 2, verified = null, error = null) }
    }

    /**
     * L'utente conferma esplicitamente l'uso di HTTP: solo allora il wizard prosegue.
     * Una modifica successiva dell'URL resetta la conferma in `updatePreview`.
     */
    fun confirmInsecureAndConnect() {
        _state.update { it.copy(error = null) }
        connect(confirmedInsecure = true)
    }

    fun retry() {
        connect()
    }

    private fun connect(confirmedInsecure: Boolean = false) {
        if (verifying) return

        val current = _state.value
        val normalized = normalizeServerUrl(current.server)
        if (normalized !is NormalizedServer.Ok) {
            _state.update { it.copy(error = (normalized as NormalizedServer.Error).kind.asSetupError(), step = 0) }
            return
        }
        if (normalized.insecure && !confirmedInsecure) {
            _state.update { it.copy(error = SetupError.INSECURE_CONFIRMATION) }
            return
        }

        verifying = true
        _state.update { it.copy(connecting = true, error = null, step = 3) }

        viewModelScope.launch {
            try {
                val verified = container.music.verify(
                    normalizedUrl = normalized.url,
                    username = current.username.trim(),
                    plainPassword = current.password,
                    lowSecurity = current.lowSecurity,
                )

                container.sessionStore.save(verified.session)
                container.refreshSession()

                _state.update {
                    it.copy(
                        connecting = false,
                        verified = verified,
                        normalizedUrl = normalized.url,
                        insecure = normalized.insecure,
                        error = null,
                    )
                }
            } catch (exception: SubsonicException) {
                _state.update { it.copy(connecting = false, verified = null, error = exception.kind.asSetupError()) }
            } catch (exception: Exception) {
                _state.update { it.copy(connecting = false, verified = null, error = SetupError.UNKNOWN) }
            } finally {
                verifying = false
            }
        }
    }

    private fun updatePreview() {
        val normalized = normalizeServerUrl(_state.value.server)
        _state.update {
            when (normalized) {
                is NormalizedServer.Ok -> it.copy(
                    normalizedUrl = normalized.url,
                    insecure = normalized.insecure,
                    error = null,
                )

                is NormalizedServer.Error -> it.copy(normalizedUrl = null, insecure = false)
            }
        }
    }
}

private fun UrlError.asSetupError(): SetupError = when (this) {
    UrlError.EMPTY -> SetupError.EMPTY_SERVER
    UrlError.MALFORMED -> SetupError.INVALID_URL
    UrlError.UNSUPPORTED_SCHEME -> SetupError.UNSUPPORTED_SCHEME
    UrlError.QUERY_OR_FRAGMENT -> SetupError.QUERY_OR_FRAGMENT
}

private fun ErrorKind.asSetupError(): SetupError = when (this) {
    ErrorKind.AUTH -> SetupError.AUTH
    ErrorKind.FORBIDDEN -> SetupError.FORBIDDEN
    ErrorKind.NOT_FOUND -> SetupError.NOT_FOUND
    ErrorKind.NETWORK -> SetupError.NETWORK
    ErrorKind.TLS -> SetupError.TLS
    ErrorKind.SERVER -> SetupError.SERVER
    ErrorKind.UNKNOWN -> SetupError.UNKNOWN
}

/** Usata anche dal wizard per mostrare l'host derivato, come `SessionStore.hostOf`. */
fun displayHost(url: String): String = try {
    URI(url).host ?: url
} catch (exception: Exception) {
    url
}
