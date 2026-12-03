package com.cappielloantonio.tempo.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.media3.common.util.UnstableApi;
import androidx.recyclerview.widget.RecyclerView;

import com.cappielloantonio.tempo.R;
import com.cappielloantonio.tempo.databinding.ItemActiveDownloadBinding;
import com.cappielloantonio.tempo.interfaces.DownloadProgressCallback;
import com.cappielloantonio.tempo.model.DownloadProgress;

import java.util.Collections;
import java.util.List;

/** Righe "in corso": titolo, album, percentuale e, se fallito, il pulsante per riprovare. */
@UnstableApi
public class ActiveDownloadAdapter extends RecyclerView.Adapter<ActiveDownloadAdapter.ViewHolder> {
    private final DownloadProgressCallback callback;

    private List<DownloadProgress> items = Collections.emptyList();

    public ActiveDownloadAdapter(DownloadProgressCallback callback) {
        this.callback = callback;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(ItemActiveDownloadBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        DownloadProgress item = items.get(position);
        Context context = holder.itemView.getContext();

        holder.item.activeDownloadTitle.setText(item.getTitle());
        holder.item.activeDownloadSubtitle.setText(stateLabel(context, item));

        if (item.getPercent() < 0) {
            holder.item.activeDownloadProgress.setIndeterminate(true);
        } else {
            holder.item.activeDownloadProgress.setIndeterminate(false);
            holder.item.activeDownloadProgress.setProgressCompat(item.getPercent(), true);
        }

        holder.item.activeDownloadRetry.setVisibility(item.getFailed() ? View.VISIBLE : View.GONE);
        holder.item.activeDownloadRetry.setOnClickListener(view -> callback.onDownloadRetry(item.getMediaId()));
        holder.item.activeDownloadCancel.setOnClickListener(view -> callback.onDownloadCancel(item.getMediaId()));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public void setItems(List<DownloadProgress> items) {
        this.items = items != null ? items : Collections.emptyList();
        notifyDataSetChanged();
    }

    private String stateLabel(Context context, DownloadProgress item) {
        if (item.getFailed()) {
            return item.getSubtitle().isEmpty()
                    ? context.getString(R.string.download_active_failed)
                    : context.getString(R.string.download_active_with_source, item.getSubtitle(), context.getString(R.string.download_active_failed));
        }

        String state = item.getPaused()
                ? context.getString(R.string.download_active_paused)
                : item.getPercent() < 0
                ? context.getString(R.string.download_active_queued)
                : context.getString(R.string.download_active_percent, item.getPercent());

        return item.getSubtitle().isEmpty()
                ? state
                : context.getString(R.string.download_active_with_source, item.getSubtitle(), state);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        ItemActiveDownloadBinding item;

        public ViewHolder(ItemActiveDownloadBinding item) {
            super(item.getRoot());
            this.item = item;

            item.activeDownloadTitle.setSelected(true);
        }
    }
}
