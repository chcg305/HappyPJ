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
import com.kookmin.happyproject.model.Team;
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
        void onRequestChange(Task task);   // 확정된 업무의 수정 요청 — 정보 수정 · 되돌리기 중 고른다 (v1.7)
    }

    private final List<Task> items = new ArrayList<>();
    private final Listener listener;
    private boolean busy;
    private boolean iAmLeader;   // 팀장은 내 업무도 승인 없이 바로 고친다 (v1.7)
    // 팀장 승인을 기다리는 수정 요청이 있는 업무 (v1.6)
    private final Set<String> pending = new HashSet<>();

    public MyTaskAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<Task> tasks, Set<String> pendingTaskIds, boolean iAmLeader) {
        this.iAmLeader = iAmLeader;
        items.clear();
        items.addAll(tasks);
        pending.clear();
        pending.addAll(pendingTaskIds);
        notifyDataSetChanged();
    }

    // 팀의 기여도 양식. 난이도를 줄에 보일지, 빈 값을 채우라고 할지를 정한다. 못 읽었으면 null — 모두 켠 것으로 본다 (v1.8)
    private Team form;

    public void setForm(Team form) {
        this.form = form;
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
        String phase = task.phase == null || task.phase.isEmpty()
                ? c.getString(R.string.role_phase_none) : task.phase;
        h.tvSub.setText(CreateTaskSheet.withDifficulty(c,
                c.getString(R.string.role_task_sub, phase, task.estHours), task, form));

        // 완료면 체크를 done 색으로 채우고 제목에 취소선 + 흐린 글자 (F-03)
        bindCheck(h.ivCheck, done);
        if (done) {
            h.tvTitle.setPaintFlags(h.tvTitle.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            h.tvTitle.setTextColor(ContextCompat.getColor(c, R.color.muted));
        } else {
            h.tvTitle.setPaintFlags(h.tvTitle.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
            h.tvTitle.setTextColor(ContextCompat.getColor(c, R.color.ink));
        }

        String detail = task.detail == null ? "" : task.detail.trim();
        h.tvDetail.setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
        h.tvDetail.setText(detail);

        boolean waiting = pending.contains(task.taskId);
        h.tvConfirmed.setVisibility(task.confirmed ? View.VISIBLE : View.GONE);
        h.ivCheck.setEnabled(!busy);
        h.ivCheck.setOnClickListener(v -> listener.onToggleDone(task));
        h.tvEdit.setEnabled(!busy);
        h.tvEdit.setOnClickListener(v -> listener.onEdit(task));
        if (task.confirmed && !iAmLeader) {
            // 확정된 업무는 되돌릴 수 없다. 바꾸려면 수정 요청(정보 수정 · 되돌리기)을 보낸다 (v1.7)
            h.btnRelease.setText(R.string.role_btn_change_request);
            h.btnRelease.setEnabled(!busy && !waiting);
            h.btnRelease.setOnClickListener(v -> listener.onRequestChange(task));
            h.tvEdit.setVisibility(View.GONE);
        } else {
            // 확정 전에는 [되돌리기]로 내려놓고 위 목록에서 고친다. 팀장만 내 업무를 바로 고칠 수 있다
            h.btnRelease.setText(R.string.role_btn_release);
            h.btnRelease.setEnabled(!busy);
            h.btnRelease.setOnClickListener(v -> listener.onRelease(task));
            // 양식에 새 항목이 켜져 값이 빈 업무는 팀원도 값을 적어 팀장에게 수정 요청을 보낼 수 있다.
            // 되돌려서 고치게 하면 끝낸 업무가 "대기"로 돌아가 버린다 (v1.8)
            boolean fill = !iAmLeader && !waiting && CreditScore.hasBlank(task, form);
            h.tvEdit.setText(fill ? R.string.role_btn_fill_request : R.string.role_btn_edit);
            h.tvEdit.setVisibility(iAmLeader || fill ? View.VISIBLE : View.GONE);
        }
        h.tvPending.setVisibility(waiting ? View.VISIBLE : View.GONE);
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
        final TextView tvTitle, tvPriority, tvSub, tvEdit, tvPending, tvDetail, tvConfirmed;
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
            tvDetail = itemView.findViewById(R.id.tvDetail);
            tvConfirmed = itemView.findViewById(R.id.tvConfirmed);
        }
    }
}
