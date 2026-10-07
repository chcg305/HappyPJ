package com.kookmin.happyproject.feature.home;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.core.model.Task;

import java.util.ArrayList;
import java.util.List;

/** 내 할 일 한 줄.  담당 : 홈 담당자 */
public class TaskAdapter extends RecyclerView.Adapter<TaskAdapter.VH> {

    public interface OnTaskClick { void onClick(Task task); }

    private final List<Task> items = new ArrayList<>();
    private OnTaskClick listener;

    public void setItems(List<Task> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public void setOnTaskClick(OnTaskClick l) { this.listener = l; }

    @NonNull @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_task, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        Task t = items.get(pos);
        h.title.setText(t.title);
        h.sub.setText(t.phase + " · 약 " + t.estHours + "시간");
        h.itemView.setOnClickListener(v -> { if (listener != null) listener.onClick(t); });
    }

    @Override public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final TextView title, sub;
        VH(View v) {
            super(v);
            title = v.findViewById(R.id.tvTitle);
            sub = v.findViewById(R.id.tvSub);
        }
    }
}
