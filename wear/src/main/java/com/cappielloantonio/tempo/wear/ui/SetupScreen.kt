package com.cappielloantonio.tempo.wear.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import com.cappielloantonio.tempo.wear.R
import com.cappielloantonio.tempo.wear.viewmodel.SetupError
import com.cappielloantonio.tempo.wear.viewmodel.SetupUiState
import com.cappielloantonio.tempo.wear.viewmodel.SetupViewModel
import com.cappielloantonio.tempo.wear.viewmodel.WearViewModelFactory
import com.cappielloantonio.tempo.wear.viewmodel.displayHost

@Composable
fun SetupScreen(
    factory: WearViewModelFactory,
    prefillServer: String?,
    prefillUser: String?,
    onDone: () -> Unit,
) {
    val viewModel: SetupViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(prefillServer, prefillUser) {
        viewModel.prefill(prefillServer, prefillUser)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            state.verified != null -> SetupSuccess(
                state = state,
                onDone = onDone,
                onEdit = viewModel::edit,
            )
            state.connecting -> SetupConnecting(state = state)
            else -> SetupStep(state = state, viewModel = viewModel)
        }
    }
}

@Composable
private fun SetupStep(state: SetupUiState, viewModel: SetupViewModel) {
    Text(
        text = stringResource(R.string.setup_step, state.step + 1),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(6.dp))

    when (state.step) {
        0 -> ServerStep(state = state, viewModel = viewModel)
        1 -> UserStep(state = state, viewModel = viewModel)
        else -> PasswordStep(state = state, viewModel = viewModel)
    }

    Spacer(modifier = Modifier.height(10.dp))

    if (state.error != null) {
        SetupErrorText(state.error)
        Spacer(modifier = Modifier.height(8.dp))
    }

    if (state.error == SetupError.INSECURE_CONFIRMATION) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.setup_insecure_title),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.setup_insecure_message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = viewModel::confirmInsecureAndConnect,
                label = { Text(stringResource(R.string.setup_insecure_confirm)) },
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = { viewModel.next() },
                label = { Text(stringResource(R.string.setup_edit)) },
            )
        }
        return
    }

    Button(
        onClick = viewModel::next,
        label = {
            Text(
                stringResource(
                    if (state.step == 2) R.string.setup_connect else R.string.setup_next
                )
            )
        },
    )

    if (state.step > 0) {
        Spacer(modifier = Modifier.height(6.dp))
        Button(
            onClick = viewModel::back,
            label = { Text(stringResource(R.string.setup_back)) },
        )
    }
}

@Composable
private fun ServerStep(state: SetupUiState, viewModel: SetupViewModel) {
    Text(text = stringResource(R.string.setup_server_title), style = MaterialTheme.typography.titleMedium)
    WearTextField(
        value = state.server,
        onValueChange = viewModel::onServerChange,
        placeholder = stringResource(R.string.setup_server_hint),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { viewModel.next() }),
    )
    Text(
        text = stringResource(R.string.setup_server_helper),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    state.normalizedUrl?.let { url ->
        Text(
            text = stringResource(R.string.setup_server_preview, url),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun UserStep(state: SetupUiState, viewModel: SetupViewModel) {
    Text(text = stringResource(R.string.setup_user_title), style = MaterialTheme.typography.titleMedium)
    WearTextField(
        value = state.username,
        onValueChange = viewModel::onUsernameChange,
        placeholder = stringResource(R.string.setup_user_hint),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
            autoCorrectEnabled = false,
        ),
        keyboardActions = KeyboardActions(onNext = { viewModel.next() }),
    )
    Text(
        text = stringResource(R.string.setup_user_helper),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun PasswordStep(state: SetupUiState, viewModel: SetupViewModel) {
    Text(text = stringResource(R.string.setup_password_title), style = MaterialTheme.typography.titleMedium)
    WearTextField(
        value = state.password,
        onValueChange = viewModel::onPasswordChange,
        placeholder = stringResource(R.string.setup_password_hint),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
            autoCorrectEnabled = false,
        ),
        keyboardActions = KeyboardActions(onDone = { viewModel.next() }),
    )

    SwitchButton(
        checked = state.lowSecurity,
        onCheckedChange = viewModel::onLowSecurityChange,
        label = { Text(stringResource(R.string.setup_low_security)) },
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        text = stringResource(R.string.setup_low_security_helper),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun SetupConnecting(state: SetupUiState) {
    CircularProgressIndicator()
    Spacer(modifier = Modifier.height(10.dp))
    Text(
        text = stringResource(R.string.setup_connecting),
        style = MaterialTheme.typography.titleSmall,
    )
    Text(
        text = state.normalizedUrl ?: displayHost(state.server),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun SetupSuccess(state: SetupUiState, onDone: () -> Unit, onEdit: () -> Unit) {
    val verified = state.verified ?: return

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = stringResource(R.string.setup_success), style = MaterialTheme.typography.titleMedium)
            Text(
                text = verified.session.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (verified.serverInfo.version != null) {
                Text(
                    text = "API ${verified.serverInfo.version}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (verified.serverInfo.openSubsonic) {
                Text(
                    text = stringResource(R.string.setup_open_subsonic),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))
    Button(onClick = onDone, label = { Text(stringResource(R.string.setup_finish)) })
    Spacer(modifier = Modifier.height(6.dp))
    Button(onClick = onEdit, label = { Text(stringResource(R.string.setup_edit)) })
}

@Composable
private fun SetupErrorText(error: SetupError?) {
    if (error == null) return
    Text(
        text = stringResource(error.messageRes()),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
    )
}

@StringRes
private fun SetupError.messageRes(): Int = when (this) {
    SetupError.EMPTY_SERVER -> R.string.error_empty_server
    SetupError.EMPTY_USER -> R.string.error_empty_user
    SetupError.EMPTY_PASSWORD -> R.string.error_empty_password
    SetupError.INVALID_URL -> R.string.error_invalid_url
    SetupError.UNSUPPORTED_SCHEME -> R.string.error_unsupported_scheme
    SetupError.QUERY_OR_FRAGMENT -> R.string.error_query_fragment
    SetupError.INSECURE_CONFIRMATION -> R.string.setup_insecure_title
    SetupError.AUTH -> R.string.error_auth
    SetupError.FORBIDDEN -> R.string.error_forbidden
    SetupError.NOT_FOUND -> R.string.error_not_found
    SetupError.NETWORK -> R.string.error_network
    SetupError.TLS -> R.string.error_tls
    SetupError.SERVER -> R.string.error_server
    SetupError.UNKNOWN -> R.string.error_unknown
}

