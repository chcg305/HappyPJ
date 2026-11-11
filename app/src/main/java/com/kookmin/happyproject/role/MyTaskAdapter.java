package com.kookmin.happyproject.role;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** S-08 "내가 맡은 업무" 카드 목록. 왼쪽 완료 체크 · 오른쪽 [되돌리기] · [수정] (F-02, F-03, F-11, F-13, v1.6) */
public class MyTaskAdapter extends RecyclerView.Adapter<MyTaskAdapter.ViewHolder> {

    public interface Listener {
        void onToggleDone(Task task);
        void onRelease(Task task);
        void onEdit(Task task);     // 팀장이 아니면 수정 요청으로 간다 (v1.6)
    }

    private final List<Task> items = new ArrayList<>();
    private final Listener listener;
    private boolean busy;
    // 팀장 승인을 기다리는 수정 요청이 있는 업무 (v1.6)
    private final Set<String> pending = new HashSet<>();

    public MyTaskAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<Task> tasks, Set<String> pendingTaskIds) {
        items.clear();
        items.addAll(tasks);
        pending.clear();
        pending.addAll(pendingTaskIds);
        notifyDataSetChanged();
    }

    public void setBusy(boolean busy) {
        this.busy = busy;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_my_task, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder h, int position) {
        Task task = items.get(position);
        Context c = h.itemView.getContext();
        boolean done = "완료".equals(task.status);

        h.tvTitle.setText(task.title);
        h.tvPriority.setVisibility("높음".equals(task.priority) ? View.VISIBLE : View.GONE);
        String phase = task.phase == null ? "" : task.phase;
        h.tvSub.setText(c.getString(R.string.role_task_sub, phase, task.estHours));

        // 완료면 체크를 done 색으로 채우고 제목에 취소선 + 흐린 글자 (F-03)
        bindCheck(h.ivCheck, done);
        if (done) {
            h.tvTitle.setPaintFlags(h.tvTitle.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            h.tvTitle.setTextColor(ContextCompat.getColor(c, R.color.muted));
        } else {
            h.tvTitle.setPaintFlags(h.tvTitle.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
            h.tvTitle.setTextColor(ContextCompat.getColor(c, R.color.ink));
        }

        h.ivCheck.setEnabled(!busy);
        h.btnRelease.setEnabled(!busy);
        h.ivCheck.setOnClickListener(v -> listener.onToggleDone(task));
        h.btnRelease.setOnClickListener(v -> listener.onRelease(task));
        h.tvEdit.setEnabled(!busy);
        h.tvEdit.setOnClickListener(v -> listener.onEdit(task));
        h.tvPending.setVisibility(pending.contains(task.taskId) ? View.VISIBLE : View.GONE);
    }

    // 체크 바탕 drawable 토큰이 없어서 색 토큰으로 여기서 칠한다 (Q-20 ③ 은 체크 표시 ic_check_mark 만 정했다)
    private void bindCheck(ImageView iv, boolean done) {
        Context c = iv.getContext();
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (done) {
            bg.setColor(ContextCompat.getColor(c, R.color.done));
            iv.setImageResource(R.drawable.ic_check_mark);
        } else {
            bg.setColor(ContextCompat.getColor(c, R.color.surface));
            bg.setStroke(Ui.dp(c, 2), ContextCompat.getColor(c, R.color.border));
            iv.setImageDrawable(null);
        }
        iv.setBackground(bg);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivCheck;
        final TextView tvTitle, tvPriority, tvSub, tvEdit, tvPending;
        final Button btnRelease;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivCheck = itemView.findViewById(R.id.ivCheck);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvPriority = itemView.findViewById(R.id.tvPriority);
            tvSub = itemView.findViewById(R.id.tvSub);
            btnRelease = itemView.findViewById(R.id.btnRelease);
            tvEdit = itemView.findViewById(R.id.tvEdit);
            tvPending = itemView.findViewById(R.id.tvPending);
        }
    }
}
