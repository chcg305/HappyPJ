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
import com.kookmin.happyproject.ui.Ui;

import java.util.List;

public class TaskRowAdapter extends RecyclerView.Adapter<TaskRowAdapter.ViewHolder> {

    private final List<Task> items;
    private OnTaskClick onTaskClick;

    /** 내 할 일 한 줄을 누르면 기한 조정 화면을 연다 (기한 조정 스펙 7.4) */
    public interface OnTaskClick { void onClick(Task task); }

    public TaskRowAdapter(List<Task> items) {
        this.items = items;
    }

    public TaskRowAdapter setOnTaskClick(OnTaskClick l) {
        this.onTaskClick = l;
        return this;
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

        android.content.Context c = holder.itemView.getContext();
        String due = task.dueDate == null
                ? c.getString(R.string.join_due_unset)
                : DateFormat.format(c.getString(R.string.date_format_md), task.dueDate.toDate()).toString();
        holder.tvSub.setText(c.getString(R.string.home_task_sub_format, task.status, due));
        // 당일 마감은 시각이 지났어도 늦어짐이 아니다 (역할 F-36, 일정 F-08).
        boolean late = task.dueDate != null && !"완료".equals(task.status)
                && Ui.daysUntil(task.dueDate.toDate()) < 0;

        int statusColor;
        if ("완료".equals(task.status)) {
            statusColor = holder.itemView.getResources().getColor(R.color.done);
        } else if (late) {
            statusColor = holder.itemView.getResources().getColor(R.color.late);
        } else {
            statusColor = holder.itemView.getResources().getColor(R.color.muted);
        }
        holder.dotStatus.setBackgroundTintList(ColorStateList.valueOf(statusColor));
        if (onTaskClick != null) holder.itemView.setOnClickListener(v -> onTaskClick.onClick(task));
        else holder.itemView.setOnClickListener(null);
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
