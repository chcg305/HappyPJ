package com.kookmin.happyproject.role;

import android.content.Context;
import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Task;

import java.util.ArrayList;
import java.util.List;

/**
 * 나누기(S-08)의 업무 카드 목록. 주인 없는 업무와 내 업무가 같은 카드 모양을 쓰고, mine 으로 버튼과 체크만 바꾼다.
 * 담당 : 아이게림 (뼈대)
 */
public class RoleTaskAdapter extends RecyclerView.Adapter<RoleTaskAdapter.Holder> {

    public interface Listener {
        void onAction(Task task);   // 주인 없는 업무는 가져가기, 내 업무는 놓기
        void onCheck(Task task);    // 내 업무만. 완료 ↔ 진행 (F-13)
    }

    private final boolean mine;
    private final Listener listener;
    private final List<Task> items = new ArrayList<>();
    private String newTaskId = "";
    private final java.util.Set<String> busy = new java.util.HashSet<>();

    public void setBusy(String taskId, boolean value) {
        if (value) busy.add(taskId); else busy.remove(taskId);
        notifyDataSetChanged();
    }

    public void setBusyTasks(java.util.Set<String> taskIds) {
        busy.clear();
        busy.addAll(taskIds);
    }

    public RoleTaskAdapter(boolean mine, Listener listener) {
        this.mine = mine;
        this.listener = listener;
    }

    /** newTaskId: 이 화면에서 방금 만든 업무. 그 카드에만 NEW 를 단다 (F-05) */
    public void setItems(List<Task> tasks, String newTaskId) {
        items.clear();
        items.addAll(tasks);
        this.newTaskId = newTaskId == null ? "" : newTaskId;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_role_task, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Task t = items.get(position);
        Context c = h.itemView.getContext();

        h.tvTitle.setText(t.title);
        String phase = t.phase == null || t.phase.isEmpty() ? c.getString(R.string.role_phase_none) : t.phase;
        // NEW의 안내도 같은 리소스로 그려 세그를 떠나면 함께 지운다 (F-05).
        String sub = c.getString(R.string.role_task_sub_format, phase, t.estHours);
        if (!mine && newTaskId.equals(t.taskId)) sub = c.getString(R.string.role_task_new_sub_format, sub);
        h.tvSub.setText(sub);
        h.btnAction.setEnabled(!busy.contains(t.taskId));
        h.tvCheck.setEnabled(!busy.contains(t.taskId));
        h.tvPriority.setVisibility("높음".equals(t.priority) ? View.VISIBLE : View.GONE);

        boolean isNew = !mine && newTaskId.equals(t.taskId);
        h.tvNew.setVisibility(isNew ? View.VISIBLE : View.GONE);
        h.card.setBackgroundResource(isNew ? R.drawable.bg_dashed : R.drawable.bg_card);

        boolean done = "완료".equals(t.status);
        if (mine) {
            h.tvCheck.setVisibility(View.VISIBLE);
            // 완료 체크는 상태색 done으로 구분한다 (F-03, F-13).
            h.tvCheck.setSelected(done);
            h.tvCheck.setBackgroundResource(done ? R.drawable.bg_tag_done : R.drawable.bg_chip_select);
            h.tvCheck.setTextColor(ContextCompat.getColor(c, R.color.done));
            h.tvCheck.setText(done ? c.getString(R.string.role_check_done) : "");
            h.tvCheck.setOnClickListener(v -> listener.onCheck(t));
            h.btnAction.setText(R.string.role_btn_release);
        } else {
            h.tvCheck.setVisibility(View.GONE);
            h.btnAction.setText(R.string.role_btn_take);
        }
        // 끝낸 업무는 취소선과 흐린 글자로 (S-08 표)
        if (done) {
            h.tvTitle.setPaintFlags(h.tvTitle.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            h.tvTitle.setTextColor(ContextCompat.getColor(c, R.color.muted));
        } else {
            h.tvTitle.setPaintFlags(h.tvTitle.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
            h.tvTitle.setTextColor(ContextCompat.getColor(c, R.color.ink));
        }
        h.btnAction.setOnClickListener(v -> listener.onAction(t));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final View card;
        final TextView tvCheck, tvTitle, tvPriority, tvNew, tvSub;
        final Button btnAction;

        Holder(@NonNull View v) {
            super(v);
            card = v.findViewById(R.id.llTaskCard);
            tvCheck = v.findViewById(R.id.tvCheck);
            tvTitle = v.findViewById(R.id.tvTitle);
            tvPriority = v.findViewById(R.id.tvPriority);
            tvNew = v.findViewById(R.id.tvNew);
            tvSub = v.findViewById(R.id.tvSub);
            btnAction = v.findViewById(R.id.btnAction);
        }
    }
}
