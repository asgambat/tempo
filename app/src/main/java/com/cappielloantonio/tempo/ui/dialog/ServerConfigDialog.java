package com.cappielloantonio.tempo.ui.dialog;

import android.app.Dialog;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.DialogServerConfigBinding;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.ui.adapter.ServerConfigAdapter;
import com.cappielloantonio.tempo.viewmodel.LoginViewModel;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class ServerConfigDialog extends DialogFragment {
    private static final String TAG = "ServerConfigDialog";

    private DialogServerConfigBinding bind;
    private LoginViewModel loginViewModel;
    private ServerConfigAdapter adapter;

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        bind = DialogServerConfigBinding.inflate(getLayoutInflater());

        loginViewModel = new ViewModelProvider(requireActivity()).get(LoginViewModel.class);

        adapter = new ServerConfigAdapter(new ClickCallback() {
            @Override
            public void onServerClick(Bundle bundle) {
                dismiss();

                ServerSignupDialog dialog = new ServerSignupDialog();
                dialog.setArguments(bundle);
                dialog.show(getParentFragmentManager(), null);
            }
        });

        bind.serverConfigRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        bind.serverConfigRecyclerView.setAdapter(adapter);

        loginViewModel.getServerList().observe(this, servers -> adapter.setItems(servers));

        return new MaterialAlertDialogBuilder(requireContext())
                .setView(bind.getRoot())
                .setTitle(R.string.settings_server_dialog_title)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        bind = null;
    }
}
