package com.cappielloantonio.tempo.wear.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import com.cappielloantonio.tempo.wear.viewmodel.SettingsViewModel
import com.cappielloantonio.tempo.wear.viewmodel.WearViewModelFactory
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(
    factory: WearViewModelFactory,
    onLogout: () -> Unit,
) {
    val viewModel: SettingsViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmLogout by remember { mutableStateOf(false) }

    // Lo stato del companion arriva come data item: si rilegge ogni 2 s finché la schermata è
    // visibile, così la riga cambia da sola quando il telefono invia e non solo alla riapertura.
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refreshCompanion()
            delay(2_000L)
        }
    }

    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
    }

    WearList {
        item {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
            )
        }

        item { SectionHeader(stringResource(R.string.settings_account)) }

        item {
            LabeledRow(
                label = stringResource(R.string.settings_server),
                value = state.session?.displayName ?: "—",
            )
        }
        item {
            LabeledRow(
                label = stringResource(R.string.settings_user),
                value = state.session?.username ?: "—",
            )
        }

        item {
            Button(
                onClick = viewModel::ping,
                enabled = !state.checking,
                label = {
                    Text(
                        stringResource(
                            if (state.checking) R.string.settings_checking else R.string.settings_check
                        )
                    )
                },
            )
        }

        if (state.info != null) {
            item {
                LabeledRow(
                    label = stringResource(R.string.settings_api),
                    value = buildString {
                        append(state.info?.version ?: "?")
                        state.info?.type?.let { append(" · ").append(it) }
                        if (state.info?.openSubsonic == true) append(" · OpenSubsonic")
                    },
                )
            }
        }

        if (state.error != null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(state.error!!.messageRes()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                    )
                }
            }
        }

        item { SectionHeader(stringResource(R.string.settings_downloads)) }
        item {
            LabeledRow(
                label = stringResource(R.string.settings_space),
                value = stringResource(
                    R.string.download_summary,
                    formatSize(downloads.usedBytes),
                    formatSize(downloads.limitBytes),
                ),
            )
        }
        item {
            Button(
                onClick = viewModel::cycleDownloadLimit,
                label = { Text(stringResource(R.string.settings_limit, downloads.limitGb)) },
            )
        }
        item {
            SwitchButton(
                checked = state.wifiOnly,
                onCheckedChange = viewModel::setWifiOnly,
                label = { Text(stringResource(R.string.settings_wifi_only)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            SwitchButton(
                checked = state.autoEvict,
                onCheckedChange = viewModel::setAutoEvict,
                label = { Text(stringResource(R.string.settings_auto_evict)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item { SectionHeader(stringResource(R.string.companion_section)) }
        item {
            // Con l'ora accanto: un "Credenziali incomplete" vecchio di giorni si distingue da un
            // invio appena fatto, senza dover leggere logcat.
            val status = state.companion
            val value = if (status == null) {
                stringResource(R.string.companion_none)
            } else {
                val time = remember(status.updatedAt) {
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(Date(status.updatedAt))
                }
                "${status.message ?: stringResource(R.string.companion_none)} · $time"
            }

            LabeledRow(
                label = stringResource(R.string.companion_status_label),
                value = value,
                // Il messaggio può essere lungo: scorre invece di troncarsi, così si legge tutto.
                marquee = value.length > COMPANION_VALUE_MARQUEE,
            )
        }
        if (state.companion != null) {
            item {
                Button(
                    onClick = viewModel::forgetCompanion,
                    label = { Text(stringResource(R.string.companion_forget)) },
                )
            }
        } else {
            // Il collegamento parte solo dal telefono: qui si dice quale voce cercare, invece di
            // lasciare il watch in attesa senza spiegazioni.
            item {
                Text(
                    text = stringResource(R.string.companion_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                )
            }
        }

        item { SectionHeader(stringResource(R.string.settings_info)) }
        item {
            LabeledRow(
                label = stringResource(R.string.settings_version),
                value = appVersion,
            )
        }
        item {
            LabeledRow(
                label = stringResource(R.string.settings_license),
                value = "GPLv3",
            )
        }

        if (!confirmLogout) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = { confirmLogout = true },
                    label = { Text(stringResource(R.string.settings_logout)) },
                )
            }
        } else {
            item {
                ConfirmCard(
                    message = stringResource(
                        R.string.settings_logout_confirm,
                        state.session?.displayName ?: "—",
                    ),
                    confirmLabel = stringResource(R.string.common_confirm),
                    onConfirm = {
                        viewModel.logout()
                        onLogout()
                    },
                    onCancel = { confirmLogout = false },
                )
            }
        }

        if (state.checking) {
            item {
                CircularProgressIndicator()
            }
        }
    }
}

/** Sopra questa lunghezza la riga del companion scorre invece di troncarsi. */
private const val COMPANION_VALUE_MARQUEE = 22
