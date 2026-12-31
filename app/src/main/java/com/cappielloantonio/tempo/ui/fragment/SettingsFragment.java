package com.cappielloantonio.tempo.ui.fragment;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.audiofx.AudioEffect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.os.LocaleListCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreference;

import com.cappielloantonio.tempo.BuildConfig;
import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.helper.ThemeHelper;
import com.cappielloantonio.tempo.interfaces.DialogClickCallback;
import com.cappielloantonio.tempo.interfaces.ScanCallback;
import com.cappielloantonio.tempo.model.Server;
import com.cappielloantonio.tempo.ui.activity.MainActivity;
import com.cappielloantonio.tempo.ui.dialog.DeleteDownloadStorageDialog;
import com.cappielloantonio.tempo.ui.dialog.DownloadStorageDialog;
import com.cappielloantonio.tempo.ui.dialog.ServerConfigDialog;
import com.cappielloantonio.tempo.ui.dialog.StarredSyncDialog;
import com.cappielloantonio.tempo.ui.dialog.StreamingCacheStorageDialog;
import com.cappielloantonio.tempo.util.DownloadUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.util.UIUtil;
import com.cappielloantonio.tempo.util.WearBridgeUi;
import com.cappielloantonio.tempo.weartransfer.CompanionPayloads;
import com.cappielloantonio.tempo.weartransfer.WearConnectionReport;
import com.cappielloantonio.tempo.weartransfer.WearTransfer;
import com.cappielloantonio.tempo.weartransfer.WearTransferHolder;
import com.cappielloantonio.tempo.viewmodel.LoginViewModel;
import com.cappielloantonio.tempo.viewmodel.SettingViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@OptIn(markerClass = UnstableApi.class)
public class SettingsFragment extends PreferenceFragmentCompat {
    private static final String TAG = "SettingsFragment";

    private MainActivity activity;
    private SettingViewModel settingViewModel;
    private LoginViewModel loginViewModel;
    private List<Server> serverList = new ArrayList<>();

    private ActivityResultLauncher<Intent> someActivityResultLauncher;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        someActivityResultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        activity = (MainActivity) getActivity();

        View view = super.onCreateView(inflater, container, savedInstanceState);
        settingViewModel = new ViewModelProvider(requireActivity()).get(SettingViewModel.class);

        if (view != null) {
            getListView().setPadding(0, 0, 0, (int) getResources().getDimension(R.dimen.global_padding_bottom));
        }

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        activity.setBottomNavigationBarVisibility(false);
        activity.setBottomSheetVisibility(false);
    }

    @Override
    public void onResume() {
        super.onResume();

        checkEqualizer();
        checkCacheStorage();
        checkStorage();

        setStreamingCacheSize();
        setAppLanguage();
        setVersion();
        refreshWearStatus();
        updateServerSettingsSummary();

        actionLogout();
        actionScan();
        actionSyncStarredTracks();
        actionChangeStreamingCacheStorage();
        actionChangeDownloadStorage();
        actionDeleteDownloadStorage();
        actionKeepScreenOn();
        initNotificationPermissionPreference();
    }

    @Override
    public void onStop() {
        super.onStop();
        activity.setBottomSheetVisibility(true);
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.global_preferences, rootKey);
        ListPreference themePreference = findPreference(Preferences.THEME);
        if (themePreference != null) {
            themePreference.setOnPreferenceChangeListener(
                    (preference, newValue) -> {
                        String themeOption = (String) newValue;
                        ThemeHelper.applyTheme(themeOption);
                        return true;
                    });
        }

        initWearCategory();
        initServerCategory();
    }

    /**
     * Categoria Server (solo flavor tempo): elenca i server salvati con tutte le configurazioni
     * leggibili; toccando un server si apre il dialog di modifica esistente.
     */
    private void initServerCategory() {
        PreferenceCategory category = findPreference("server_category");

        if (category == null) return;

        if (!getResources().getBoolean(R.bool.server_settings_enabled)) {
            getPreferenceScreen().removePreference(category);
            return;
        }

        loginViewModel = new ViewModelProvider(requireActivity()).get(LoginViewModel.class);
        loginViewModel.getServerList().observe(this, servers -> {
            serverList = servers != null ? new ArrayList<>(servers) : new ArrayList<>();
            updateServerSettingsSummary();
        });

        Preference serverSettings = findPreference("server_settings");
        if (serverSettings != null) {
            serverSettings.setOnPreferenceClickListener(preference -> {
                showServerConfigDialog();
                return true;
            });
        }
    }

    private void updateServerSettingsSummary() {
        Preference serverSettings = findPreference("server_settings");

        if (serverSettings == null) return;

        if (serverList.isEmpty()) {
            serverSettings.setSummary(R.string.settings_server_summary_none);
            return;
        }

        String activeServerId = Preferences.getServerId();
        Server activeServer = null;

        if (activeServerId != null) {
            for (Server server : serverList) {
                if (activeServerId.equals(server.getServerId())) {
                    activeServer = server;
                    break;
                }
            }
        }

        if (activeServer != null) {
            serverSettings.setSummary(getString(R.string.settings_server_summary_active, activeServer.getServerName()));
        } else {
            serverSettings.setSummary(getString(R.string.settings_server_summary_count, serverList.size()));
        }
    }

    private void showServerConfigDialog() {
        if (serverList.isEmpty()) {
            Toast.makeText(requireContext(), R.string.settings_server_summary_none, Toast.LENGTH_SHORT).show();
            return;
        }

        ServerConfigDialog dialog = new ServerConfigDialog();
        dialog.show(activity.getSupportFragmentManager(), null);
    }

    /**
     * Categoria Wear OS (piano 014 §10): senza bridge registrato (notquitemy o Play Services
     * assenti) la categoria sparisce del tutto, nessuna voce morta.
     */
    private void initWearCategory() {
        PreferenceCategory category = findPreference("wear_category");

        if (category == null) return;

        if (!WearTransferHolder.isAvailable(requireContext())) {
            getPreferenceScreen().removePreference(category);
            return;
        }

        Preference sendAccount = findPreference("wear_send_account");
        if (sendAccount != null) {
            sendAccount.setOnPreferenceClickListener(preference -> {
                confirmSendWearAccount();
                return true;
            });
        }

        Preference check = findPreference("wear_check");
        if (check != null) {
            check.setOnPreferenceClickListener(preference -> {
                checkWearConnection();
                return true;
            });
        }

        Preference sendSettings = findPreference("wear_send_settings");
        if (sendSettings != null) {
            sendSettings.setOnPreferenceClickListener(preference -> {
                sendWearSettings();
                return true;
            });
        }

        Preference revoke = findPreference("wear_revoke");
        if (revoke != null) {
            revoke.setOnPreferenceClickListener(preference -> {
                confirmWearRevoke();
                return true;
            });
        }
    }

    /**
     * Collegamento del watch: invia le credenziali del server in uso (piano 014 §6). È l'unico
     * passo necessario sul telefono; da lì il watch è autonomo.
     */
    private void confirmSendWearAccount() {
        CompanionPayloads.AccountPayload account = WearBridgeUi.accountPayload();

        if (account == null) {
            Toast.makeText(requireContext(), R.string.wear_send_no_account, Toast.LENGTH_SHORT).show();
            return;
        }

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_wear_send_account)
                .setMessage(getString(R.string.wear_send_account_confirm, account.username, account.serverName))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.settings_wear_send_account, (dialog, which) -> sendWearAccount(account))
                .show();
    }

    private void sendWearAccount(CompanionPayloads.AccountPayload account) {
        WearTransfer transfer = WearTransferHolder.get();

        if (transfer == null) return;

        transfer.sendAccount(requireContext(), account, result -> requireActivity().runOnUiThread(() -> {
            Toast.makeText(requireContext(), WearBridgeUi.resultMessage(result), Toast.LENGTH_SHORT).show();

            // Il watch risponde con `/tempo/status` anche quando rifiuta l'account: si rilegge la
            // riga "Stato del watch" invece di lasciarla su "Nessuno stato ricevuto".
            if (result == WearTransfer.Result.SENT) scheduleWearStatusRefresh();
        }));
    }

    /** Rilegge lo stato dopo qualche istante: il Data Layer non è immediato. */
    private void scheduleWearStatusRefresh() {
        new Handler().postDelayed(() -> {
            if (isAdded()) refreshWearStatus();
        }, 3000);
    }

    private void sendWearSettings() {
        WearTransfer transfer = WearTransferHolder.get();

        if (transfer == null) return;

        ListPreference limit = findPreference("wear_download_limit");
        SwitchPreference wifiOnly = findPreference("wear_wifi_only");
        SwitchPreference autoEvict = findPreference("wear_auto_evict");

        int limitGb = 8;
        try {
            limitGb = Integer.parseInt(limit != null && limit.getValue() != null ? limit.getValue() : "8");
        } catch (NumberFormatException exception) {
            Log.e(TAG, "Invalid wear download limit", exception);
        }

        transfer.sendSettings(
                requireContext(),
                limitGb,
                wifiOnly != null && wifiOnly.isChecked(),
                autoEvict == null || autoEvict.isChecked(),
                result -> requireActivity().runOnUiThread(() -> {
                    Toast.makeText(requireContext(), WearBridgeUi.resultMessage(result), Toast.LENGTH_SHORT).show();

                    if (result == WearTransfer.Result.SENT) scheduleWearStatusRefresh();
                }));
    }

    private void confirmWearRevoke() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_wear_revoke)
                .setMessage(R.string.settings_wear_revoke_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.settings_wear_revoke, (dialog, which) -> revokeWearWatch())
                .show();
    }

    private void revokeWearWatch() {
        WearTransfer transfer = WearTransferHolder.get();

        if (transfer == null) return;

        transfer.revoke(requireContext(), result -> requireActivity().runOnUiThread(() ->
                Toast.makeText(requireContext(), WearBridgeUi.resultMessage(result), Toast.LENGTH_SHORT).show()));
    }

    private void refreshWearStatus() {
        WearTransfer transfer = WearTransferHolder.get();
        Preference status = findPreference("wear_status");

        if (transfer == null || status == null) return;

        transfer.fetchStatus(requireContext(), companionStatus -> {
            if (!isAdded()) return;

            requireActivity().runOnUiThread(() -> {
                Preference preference = findPreference("wear_status");
                if (!isAdded() || preference == null) return;

                if (companionStatus == null) {
                    preference.setSummary(R.string.settings_wear_status_unknown);
                    return;
                }

                String time = DateFormat.getTimeFormat(requireContext())
                        .format(new Date(companionStatus.updatedAt));
                preference.setSummary(getString(
                        R.string.settings_wear_status_summary,
                        describeWearState(companionStatus.state),
                        time));
            });
        });
    }

    /**
     * Diagnostica del collegamento (piano 014 §6): "Inviato" dice solo che la scrittura locale è
     * riuscita, non che il watch ha ricevuto. Qui si legge lo stato vero del Data Layer.
     */
    private void checkWearConnection() {
        WearTransfer transfer = WearTransferHolder.get();

        if (transfer == null) return;

        transfer.checkConnection(requireContext(), report -> {
            if (!isAdded()) return;

            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;

                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.settings_wear_check_title)
                        .setMessage(describeWearConnection(report))
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
            });
        });
    }

    private String describeWearConnection(WearConnectionReport report) {
        StringBuilder text = new StringBuilder();

        text.append(getString(report.playServices
                ? R.string.settings_wear_check_services_ok
                : R.string.settings_wear_check_services_no));

        if (!report.playServices) return text.toString();

        text.append('\n').append(report.nodes > 0
                ? getString(R.string.settings_wear_check_watch_ok, report.nodeName != null ? report.nodeName : String.valueOf(report.nodes))
                : getString(R.string.settings_wear_check_watch_no));

        text.append('\n').append(report.statusSeen
                ? getString(R.string.settings_wear_check_status_ok, DateFormat.getTimeFormat(requireContext())
                .format(new Date(report.statusUpdatedAt)))
                : getString(R.string.settings_wear_check_status_no));

        return text.toString();
    }

    private String describeWearState(String state) {
        if (state == null) return getString(R.string.settings_wear_state_unknown);

        switch (state) {
            case "applied":
                return getString(R.string.settings_wear_state_applied);
            case "needs_confirmation":
                return getString(R.string.settings_wear_state_confirm);
            case "rejected":
                return getString(R.string.settings_wear_state_rejected);
            case "queued":
                return getString(R.string.settings_wear_state_queued);
            case "no_space":
                return getString(R.string.settings_wear_state_no_space);
            case "revoked":
                return getString(R.string.settings_wear_state_revoked);
            case "alive":
                return getString(R.string.settings_wear_state_alive);
            default:
                return getString(R.string.settings_wear_state_unknown);
        }
    }

    private void checkEqualizer() {
        Preference equalizer = findPreference("equalizer");

        if (equalizer == null) return;

        Intent intent = new Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL);

        if ((intent.resolveActivity(requireActivity().getPackageManager()) != null)) {
            equalizer.setOnPreferenceClickListener(preference -> {
                someActivityResultLauncher.launch(intent);
                return true;
            });
        } else {
            equalizer.setVisible(false);
        }
    }

    private void checkCacheStorage() {
        Preference storage = findPreference("streaming_cache_storage");

        if (storage == null) return;

        try {
            if (requireContext().getExternalFilesDirs(null)[1] == null) {
                storage.setVisible(false);
            } else {
                storage.setSummary(Preferences.getDownloadStoragePreference() == 0 ? R.string.download_storage_internal_dialog_negative_button : R.string.download_storage_external_dialog_positive_button);
            }
        } catch (Exception exception) {
            storage.setVisible(false);
        }
    }

    private void checkStorage() {
        Preference storage = findPreference("download_storage");

        if (storage == null) return;

        try {
            if (requireContext().getExternalFilesDirs(null)[1] == null) {
                storage.setVisible(false);
            } else {
                storage.setSummary(Preferences.getDownloadStoragePreference() == 0 ? R.string.download_storage_internal_dialog_negative_button : R.string.download_storage_external_dialog_positive_button);
            }
        } catch (Exception exception) {
            storage.setVisible(false);
        }
    }

    private void setStreamingCacheSize() {
        ListPreference streamingCachePreference = findPreference("streaming_cache_size");

        if (streamingCachePreference != null) {
            streamingCachePreference.setSummaryProvider(new Preference.SummaryProvider<ListPreference>() {
                @Nullable
                @Override
                public CharSequence provideSummary(@NonNull ListPreference preference) {
                    CharSequence entry = preference.getEntry();

                    if (entry == null) return null;

                    long currentSizeMb = DownloadUtil.getStreamingCacheSize(requireActivity()) / (1024 * 1024);

                    return getString(R.string.settings_summary_streaming_cache_size, entry, String.valueOf(currentSizeMb));
                }
            });
        }
    }

    private void setAppLanguage() {
        ListPreference localePref = (ListPreference) findPreference("language");

        Map<String, String> locales = UIUtil.getLangPreferenceDropdownEntries(requireContext());

        CharSequence[] entries = locales.keySet().toArray(new CharSequence[locales.size()]);
        CharSequence[] entryValues = locales.values().toArray(new CharSequence[locales.size()]);

        localePref.setEntries(entries);
        localePref.setEntryValues(entryValues);

        localePref.setDefaultValue(entryValues[0]);
        localePref.setSummary(localePref.getValue() != null ? Locale.forLanguageTag(localePref.getValue()).getDisplayLanguage() : "");

        localePref.setOnPreferenceChangeListener((preference, newValue) -> {
            LocaleListCompat appLocale = LocaleListCompat.forLanguageTags((String) newValue);
            AppCompatDelegate.setApplicationLocales(appLocale);
            return true;
        });
    }

    private void setVersion() {
        findPreference("version").setSummary(BuildConfig.VERSION_NAME);
    }

    private void actionLogout() {
        findPreference("logout").setOnPreferenceClickListener(preference -> {
            activity.quit();
            return true;
        });
    }

    private void actionScan() {
        findPreference("scan_library").setOnPreferenceClickListener(preference -> {
            settingViewModel.launchScan(new ScanCallback() {
                @Override
                public void onError(Exception exception) {
                    findPreference("scan_library").setSummary(exception.getMessage());
                }

                @Override
                public void onSuccess(boolean isScanning, long count) {
                    findPreference("scan_library").setSummary("Scanning: counting " + count + " tracks");
                    if (isScanning) getScanStatus();
                }
            });

            return true;
        });
    }

    private void actionSyncStarredTracks() {
        findPreference("sync_starred_tracks_for_offline_use").setOnPreferenceChangeListener((preference, newValue) -> {
            if (newValue instanceof Boolean) {
                if ((Boolean) newValue) {
                    StarredSyncDialog dialog = new StarredSyncDialog();
                    dialog.show(activity.getSupportFragmentManager(), null);
                }
            }
            return true;
        });
    }

    private void actionChangeStreamingCacheStorage() {
        findPreference("streaming_cache_storage").setOnPreferenceClickListener(preference -> {
            StreamingCacheStorageDialog dialog = new StreamingCacheStorageDialog(new DialogClickCallback() {
                @Override
                public void onPositiveClick() {
                    findPreference("streaming_cache_storage").setSummary(R.string.streaming_cache_storage_external_dialog_positive_button);
                }

                @Override
                public void onNegativeClick() {
                    findPreference("streaming_cache_storage").setSummary(R.string.streaming_cache_storage_internal_dialog_negative_button);
                }
            });
            dialog.show(activity.getSupportFragmentManager(), null);
            return true;
        });
    }

    private void actionChangeDownloadStorage() {
        findPreference("download_storage").setOnPreferenceClickListener(preference -> {
            DownloadStorageDialog dialog = new DownloadStorageDialog(new DialogClickCallback() {
                @Override
                public void onPositiveClick() {
                    findPreference("download_storage").setSummary(R.string.download_storage_external_dialog_positive_button);
                }

                @Override
                public void onNegativeClick() {
                    findPreference("download_storage").setSummary(R.string.download_storage_internal_dialog_negative_button);
                }
            });
            dialog.show(activity.getSupportFragmentManager(), null);
            return true;
        });
    }

    private void actionDeleteDownloadStorage() {
        findPreference("delete_download_storage").setOnPreferenceClickListener(preference -> {
            DeleteDownloadStorageDialog dialog = new DeleteDownloadStorageDialog();
            dialog.show(activity.getSupportFragmentManager(), null);
            return true;
        });
    }

    private void getScanStatus() {
        settingViewModel.getScanStatus(new ScanCallback() {
            @Override
            public void onError(Exception exception) {
                findPreference("scan_library").setSummary(exception.getMessage());
            }

            @Override
            public void onSuccess(boolean isScanning, long count) {
                findPreference("scan_library").setSummary("Scanning: counting " + count + " tracks");
                if (isScanning) getScanStatus();
            }
        });
    }

    private void initNotificationPermissionPreference() {
        Preference notificationPermission = findPreference("notification_permission");

        if (notificationPermission == null) return;

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.setVisible(false);
            return;
        }

        boolean granted = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;

        notificationPermission.setSummary(granted ? R.string.settings_notification_permission_summary_enabled : R.string.settings_notification_permission_summary_disabled);
        notificationPermission.setOnPreferenceClickListener(preference -> {
            openNotificationSettings();
            return true;
        });
    }

    private void openNotificationSettings() {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().getPackageName());

        try {
            startActivity(intent);
        } catch (Exception exception) {
            Log.e(TAG, "Unable to open the notification settings", exception);
        }
    }

    private void actionKeepScreenOn() {
        findPreference("always_on_display").setOnPreferenceChangeListener((preference, newValue) -> {
            if (newValue instanceof Boolean) {
                if ((Boolean) newValue) {
                    activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                } else {
                    activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            }
            return true;
        });
    }
}
