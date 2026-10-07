package com.kookmin.happyproject.home;

import android.content.res.ColorStateList;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Task;

import java.util.List;

public class TaskRowAdapter extends RecyclerView.Adapter<TaskRowAdapter.ViewHolder> {

    private final List<Task> items;

    public TaskRowAdapter(List<Task> items) {
        this.items = items;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_task_row, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Task task = items.get(position);
        holder.tvTitle.setText(task.title);

        String due = task.dueDate == null
                ? ""
                : DateFormat.format("M월 d일", task.dueDate.toDate()).toString();
        holder.tvSub.setText(task.status + " · " + due);

        int statusColor;
        if ("완료".equals(task.status)) {
            statusColor = holder.itemView.getResources().getColor(R.color.done);
        } else if ("지연".equals(task.status)) {
            statusColor = holder.itemView.getResources().getColor(R.color.late);
        } else {
            statusColor = holder.itemView.getResources().getColor(R.color.muted);
        }
        holder.dotStatus.setBackgroundTintList(ColorStateList.valueOf(statusColor));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle;
        final TextView tvSub;
        final View dotStatus;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvTaskTitle);
            tvSub = itemView.findViewById(R.id.tvTaskSub);
            dotStatus = itemView.findViewById(R.id.dotStatus);
        }
    }
}
