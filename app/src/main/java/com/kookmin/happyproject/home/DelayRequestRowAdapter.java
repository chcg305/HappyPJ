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

public class DelayRequestRowAdapter extends RecyclerView.Adapter<DelayRequestRowAdapter.ViewHolder> {

    private final List<DelayRequest> items;

    public DelayRequestRowAdapter(List<DelayRequest> items) {
        this.items = items;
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
        holder.tvTitle.setText(request.requesterUid + " 님의 기한 조정 요청");
        holder.tvSub.setText(request.reason == null ? "사유 없음" : request.reason);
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
