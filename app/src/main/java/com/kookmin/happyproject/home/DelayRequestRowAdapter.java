package com.kookmin.happyproject.home;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.DelayRequest;

import java.util.List;
import java.util.Map;

public class DelayRequestRowAdapter extends RecyclerView.Adapter<DelayRequestRowAdapter.ViewHolder> {

    private final List<DelayRequest> items;
    private final Map<String, String> names;

    public DelayRequestRowAdapter(List<DelayRequest> items, Map<String, String> names) {
        this.items = items;
        this.names = names;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_delay_row, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        DelayRequest request = items.get(position);
        String name = names.containsKey(request.requesterUid) ? names.get(request.requesterUid) : "";
        holder.tvTitle.setText(holder.itemView.getContext().getString(R.string.home_delay_title, name));
        holder.tvSub.setText(request.reason == null || request.reason.isEmpty()
                ? holder.itemView.getContext().getString(R.string.home_delay_no_reason) : request.reason);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle;
        final TextView tvSub;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvDelayTitle);
            tvSub = itemView.findViewById(R.id.tvDelaySub);
        }
    }
}
