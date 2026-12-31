package com.cappielloantonio.tempo.ui.adapter;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.ItemServerConfigBinding;
import com.cappielloantonio.tempo.interfaces.ClickCallback;
import com.cappielloantonio.tempo.model.Server;

import java.util.ArrayList;
import java.util.List;

public class ServerConfigAdapter extends RecyclerView.Adapter<ServerConfigAdapter.ViewHolder> {
    private final ClickCallback click;

    private List<Server> servers;

    public ServerConfigAdapter(ClickCallback click) {
        this.click = click;
        this.servers = new ArrayList<>();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemServerConfigBinding view = ItemServerConfigBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(ViewHolder holder, int position) {
        Server server = servers.get(position);
        Context context = holder.item.getRoot().getContext();

        holder.item.serverNameTextView.setText(server.getServerName());
        holder.item.serverAddressTextView.setText(context.getString(R.string.server_config_url, server.getAddress()));
        holder.item.serverUsernameTextView.setText(context.getString(R.string.server_config_username, server.getUsername()));
        holder.item.serverPasswordTextView.setText(context.getString(
                R.string.server_config_password,
                context.getString(R.string.server_config_password_masked)));

        if (!TextUtils.isEmpty(server.getLocalAddress())) {
            holder.item.serverLocalAddressTextView.setVisibility(View.VISIBLE);
            holder.item.serverLocalAddressTextView.setText(context.getString(R.string.server_config_local_url, server.getLocalAddress()));
        } else {
            holder.item.serverLocalAddressTextView.setVisibility(View.GONE);
        }

        holder.item.serverLowSecurityTextView.setVisibility(server.isLowSecurity() ? View.VISIBLE : View.GONE);
    }

    @Override
    public int getItemCount() {
        return servers.size();
    }

    public void setItems(List<Server> servers) {
        this.servers = servers != null ? servers : new ArrayList<>();
        notifyDataSetChanged();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        ItemServerConfigBinding item;

        ViewHolder(ItemServerConfigBinding item) {
            super(item.getRoot());

            this.item = item;

            item.serverNameTextView.setSelected(true);
            item.serverAddressTextView.setSelected(true);
            item.serverLocalAddressTextView.setSelected(true);
            item.serverUsernameTextView.setSelected(true);

            itemView.setOnClickListener(v -> onClick());
        }

        public void onClick() {
            int position = getBindingAdapterPosition();
            if (position == RecyclerView.NO_POSITION) return;

            Bundle bundle = new Bundle();
            bundle.putParcelable("server_object", servers.get(position));

            click.onServerClick(bundle);
        }
    }
}
