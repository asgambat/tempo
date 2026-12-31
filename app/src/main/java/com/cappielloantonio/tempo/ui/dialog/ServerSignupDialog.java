package com.cappielloantonio.tempo.ui.dialog;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;

import com.cappielloantonio.tempo.App;
import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.DialogServerSignupBinding;
import com.cappielloantonio.tempo.interfaces.SystemCallback;
import com.cappielloantonio.tempo.model.Server;
import com.cappielloantonio.tempo.repository.SystemRepository;
import com.cappielloantonio.tempo.service.MediaManager;
import com.cappielloantonio.tempo.util.MusicUtil;
import com.cappielloantonio.tempo.util.Preferences;
import com.cappielloantonio.tempo.viewmodel.LoginViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Objects;
import java.util.UUID;

public class ServerSignupDialog extends DialogFragment {
    private static final String TAG = "ServerSignupDialog";

    private DialogServerSignupBinding bind;
    private LoginViewModel loginViewModel;

    private String serverName;
    private String username;
    private String password;
    private String server;
    private String localAddress;
    private boolean lowSecurity = false;

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        bind = DialogServerSignupBinding.inflate(getLayoutInflater());

        loginViewModel = new ViewModelProvider(requireActivity()).get(LoginViewModel.class);

        int title = getArguments() != null
                ? R.string.server_signup_dialog_edit_title
                : R.string.server_signup_dialog_title;

        return new MaterialAlertDialogBuilder(getActivity())
                .setView(bind.getRoot())
                .setTitle(title)
                .setNeutralButton(R.string.server_signup_dialog_neutral_button, (dialog, id) -> { })
                .setPositiveButton(R.string.server_signup_dialog_positive_button, (dialog, id) -> { })
                .setNegativeButton(R.string.server_signup_dialog_negative_button, (dialog, id) -> dialog.cancel())
                .create();
    }

    @Override
    public void onStart() {
        super.onStart();

        setServerInfo();
        setButtonAction();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }

    private void setServerInfo() {
        if (getArguments() != null) {
            loginViewModel.setServerToEdit(requireArguments().getParcelable("server_object"));

            if (loginViewModel.getServerToEdit() != null) {
                Server serverToEdit = loginViewModel.getServerToEdit();

                bind.serverNameTextView.setText(serverToEdit.getServerName());
                bind.usernameTextView.setText(serverToEdit.getUsername());
                // Il campo password ha inputType textPassword: il valore è mascherato e
                // l'icona a forma di occhio lo mostra in chiaro.
                bind.passwordTextView.setText(MusicUtil.passwordHexDecoding(serverToEdit.getPassword()));
                bind.serverTextView.setText(serverToEdit.getAddress());
                bind.localAddressTextView.setText(serverToEdit.getLocalAddress());
                bind.lowSecurityCheckbox.setChecked(serverToEdit.isLowSecurity());
            }
        } else {
            loginViewModel.setServerToEdit(null);
        }
    }

    private void setButtonAction() {
        androidx.appcompat.app.AlertDialog alertDialog = (androidx.appcompat.app.AlertDialog) Objects.requireNonNull(getDialog());

        alertDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (validateInput()) {
                saveServerPreference();
                Objects.requireNonNull(getDialog()).dismiss();
            }
        });

        alertDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> Toast.makeText(requireContext(), R.string.server_signup_dialog_action_delete_toast, Toast.LENGTH_SHORT).show());

        alertDialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setOnLongClickListener(v -> {
            loginViewModel.deleteServer(null);
            Objects.requireNonNull(getDialog()).dismiss();
            return true;
        });
    }

    private boolean validateInput() {
        serverName = Objects.requireNonNull(bind.serverNameTextView.getText()).toString().trim();
        username = Objects.requireNonNull(bind.usernameTextView.getText()).toString().trim();
        lowSecurity = bind.lowSecurityCheckbox.isChecked();
        password = normalizePassword(Objects.requireNonNull(bind.passwordTextView.getText()).toString(), lowSecurity);
        server = bind.serverTextView.getText() != null && !bind.serverTextView.getText().toString().trim().isBlank() ? bind.serverTextView.getText().toString().trim() : null;
        localAddress = bind.localAddressTextView.getText() != null && !bind.localAddressTextView.getText().toString().trim().isBlank() ? bind.localAddressTextView.getText().toString().trim() : null;

        if (TextUtils.isEmpty(serverName)) {
            bind.serverNameTextView.setError(getString(R.string.error_required));
            return false;
        }

        if (TextUtils.isEmpty(username)) {
            bind.usernameTextView.setError(getString(R.string.error_required));
            return false;
        }

        if (TextUtils.isEmpty(server)) {
            bind.serverTextView.setError(getString(R.string.error_required));
            return false;
        }

        if (!TextUtils.isEmpty(localAddress) && !localAddress.matches("^https?://(.*)")) {
            bind.localAddressTextView.setError(getString(R.string.error_server_prefix));
            return false;
        }

        if (!server.matches("^https?://(.*)")) {
            bind.serverTextView.setError(getString(R.string.error_server_prefix));
            return false;
        }

        return true;
    }

    /**
     * La password dei server a bassa sicurezza è salvata come "enc:<hex>". Il campo mostra la
     * password decodificata, quindi va ricodificata solo se l'utente non ha lasciato il valore già
     * codificato (es. decodifica non riuscita).
     */
    private String normalizePassword(String enteredPassword, boolean lowSecurity) {
        if (lowSecurity) {
            return enteredPassword.startsWith("enc:") ? enteredPassword : MusicUtil.passwordHexEncoding(enteredPassword);
        } else {
            return enteredPassword.startsWith("enc:") ? MusicUtil.passwordHexDecoding(enteredPassword) : enteredPassword;
        }
    }

    private void saveServerPreference() {
        String serverID = loginViewModel.getServerToEdit() != null ? loginViewModel.getServerToEdit().getServerId() : UUID.randomUUID().toString();
        Server savedServer = new Server(serverID, this.serverName, this.username, this.password, this.server, this.localAddress, System.currentTimeMillis(), this.lowSecurity);
        loginViewModel.addServer(savedServer);

        promptApplyIfActive(savedServer);
    }

    /** Dopo il salvataggio chiede se applicare subito le modifiche al server attualmente in uso. */
    private void promptApplyIfActive(Server savedServer) {
        if (!savedServer.getServerId().equals(Preferences.getServerId())) return;

        boolean hasSession = Preferences.getPassword() != null || (Preferences.getToken() != null && Preferences.getSalt() != null);
        if (!hasSession) return;

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_server_apply_title)
                .setMessage(R.string.settings_server_apply_message)
                .setNegativeButton(R.string.settings_server_apply_later, null)
                .setPositiveButton(R.string.settings_server_apply_now, (dialog, which) -> applyServerToSession(savedServer))
                .show();
    }

    private void applyServerToSession(Server savedServer) {
        final String previousServerId = Preferences.getServerId();
        final String previousServer = Preferences.getServer();
        final String previousLocalAddress = Preferences.getLocalAddress();
        final String previousUser = Preferences.getUser();
        final String previousPassword = Preferences.getPassword();
        final String previousToken = Preferences.getToken();
        final String previousSalt = Preferences.getSalt();
        final boolean previousLowSecurity = Preferences.isLowScurity();
        final String previousInUseAddress = Preferences.getInUseServerAddress();

        Preferences.setServerId(savedServer.getServerId());
        Preferences.setServer(savedServer.getAddress());
        Preferences.setLocalAddress(savedServer.getLocalAddress());
        Preferences.setUser(savedServer.getUsername());
        Preferences.setPassword(savedServer.getPassword());
        Preferences.setLowSecurity(savedServer.isLowSecurity());
        Preferences.setToken(null);
        Preferences.setSalt(null);
        Preferences.setInUseServerAddress(null);

        App.getSubsonicClientInstance(true);
        MediaManager.notifyLibraryChanged();

        new SystemRepository().checkUserCredential(new SystemCallback() {
            @Override
            public void onError(Exception exception) {
                restoreServerSession(previousServerId, previousServer, previousLocalAddress, previousUser, previousPassword, previousToken, previousSalt, previousLowSecurity, previousInUseAddress);

                Context context = App.getContext();
                Toast.makeText(context, context.getString(R.string.settings_server_apply_error, exception.getMessage()), Toast.LENGTH_LONG).show();
            }

            @Override
            public void onSuccess(String password, String token, String salt) {
                Toast.makeText(App.getContext(), R.string.settings_server_apply_success, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void restoreServerSession(String serverId, String server, String localAddress, String user, String password, String token, String salt, boolean lowSecurity, String inUseAddress) {
        Preferences.setServerId(serverId);
        Preferences.setServer(server);
        Preferences.setLocalAddress(localAddress);
        Preferences.setUser(user);
        Preferences.setPassword(password);
        Preferences.setToken(token);
        Preferences.setSalt(salt);
        Preferences.setLowSecurity(lowSecurity);
        Preferences.setInUseServerAddress(inUseAddress);

        App.getSubsonicClientInstance(true);
        MediaManager.notifyLibraryChanged();
    }
}
