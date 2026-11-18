package com.kookmin.happyproject.role;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;

import java.util.ArrayList;
import java.util.List;

/** S-08 "주인 없는 업무" 카드 목록. 카드마다 [가져가기] (F-01, F-03, F-05, F-06) */
public class UnassignedTaskAdapter extends RecyclerView.Adapter<UnassignedTaskAdapter.ViewHolder> {

    public interface Listener {
        void onTake(Task task);
        void onEdit(Task task);     // 잘못 만든 업무 고치기 (v1.6)
    }

    private final List<Task> items = new ArrayList<>();
    private final Listener listener;
    private String newTaskId = "";
    // 가져가기 응답이 오기 전에 또 누르면 같은 요청이 두 번 간다 (F-06)
    private boolean busy;

    public UnassignedTaskAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<Task> tasks, String newTaskId) {
        items.clear();
        items.addAll(tasks);
        this.newTaskId = newTaskId == null ? "" : newTaskId;
        notifyDataSetChanged();
    }

    // 팀의 기여도 양식. 난이도 항목이 켜져 있을 때만 줄에 난이도를 보인다 (v1.8)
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
                .inflate(R.layout.item_unassigned_task, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder h, int position) {
        Task task = items.get(position);
        Context c = h.itemView.getContext();
        boolean isNew = !newTaskId.isEmpty() && newTaskId.equals(task.taskId);

        h.tvTitle.setText(task.title);
        h.tvPriority.setVisibility("높음".equals(task.priority) ? View.VISIBLE : View.GONE);
        String detail = task.detail == null ? "" : task.detail.trim();
        h.tvDetail.setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
        h.tvDetail.setText(detail);
        String phase = task.phase == null || task.phase.isEmpty()
                ? c.getString(R.string.role_phase_none) : task.phase;
        h.tvSub.setText(CreateTaskSheet.withDifficulty(c,
                c.getString(isNew ? R.string.role_task_sub_new : R.string.role_task_sub, phase, task.estHours), task, form));

        // 방금 만든 카드는 점선 테두리 + NEW 로 눈에 띄게 한다 (F-05, 스펙 9절 bg_dashed · Tag.Primary)
        h.llCard.setBackgroundResource(isNew ? R.drawable.bg_dashed : R.drawable.bg_card);
        h.tvNew.setVisibility(isNew ? View.VISIBLE : View.GONE);

        h.btnTake.setEnabled(!busy);
        h.btnTake.setOnClickListener(v -> listener.onTake(task));
        h.tvEdit.setEnabled(!busy);
        h.tvEdit.setOnClickListener(v -> listener.onEdit(task));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final LinearLayout llCard;
        final TextView tvNew, tvTitle, tvPriority, tvSub, tvEdit, tvDetail;
        final Button btnTake;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            llCard = itemView.findViewById(R.id.llCard);
            tvNew = itemView.findViewById(R.id.tvNew);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvPriority = itemView.findViewById(R.id.tvPriority);
            tvSub = itemView.findViewById(R.id.tvSub);
            btnTake = itemView.findViewById(R.id.btnTake);
            tvEdit = itemView.findViewById(R.id.tvEdit);
            tvDetail = itemView.findViewById(R.id.tvDetail);
        }
    }
}
