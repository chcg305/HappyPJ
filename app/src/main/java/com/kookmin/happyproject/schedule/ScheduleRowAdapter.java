package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * S-06 "이번 주 마감" 목록.  담당 : 망다흐바야르
 * 고르기 · 정렬은 ScheduleFragment 가 하고, 여기는 한 줄을 그리기만 한다 (F-07, F-08)
 */
public class ScheduleRowAdapter extends RecyclerView.Adapter<ScheduleRowAdapter.ViewHolder> {

    private List<Task> items = new ArrayList<>();
    private final Map<String, String> names = new HashMap<>();
    private long startOfToday;

    public void setData(List<Task> tasks, List<Member> members, long startOfToday) {
        this.items = tasks;
        this.startOfToday = startOfToday;
        names.clear();
        for (Member m : members) names.put(m.uid, m.name);
        notifyDataSetChanged();
    }

    /** "늦어짐" 은 저장하는 값이 아니라 화면에서 계산한다. 기한이 오늘보다 이르고 완료가 아니면 늦어진 것 (F-08) */
    static boolean isLate(Task t, long startOfToday) {
        return t.dueDate != null && !"완료".equals(t.status)
                && t.dueDate.toDate().getTime() < startOfToday;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_schedule_row, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Task t = items.get(position);
        Context c = holder.itemView.getContext();
        holder.tvTitle.setText(t.title);

        String due = DateFormat.format(c.getString(R.string.date_format_md), t.dueDate.toDate()).toString();
        String who = t.assigneeUid == null || t.assigneeUid.isEmpty() ? null : names.get(t.assigneeUid);
        if (who == null) who = c.getString(R.string.schedule_no_assignee);
        holder.tvSub.setText(c.getString(R.string.schedule_row_sub, due, who));

        // 스타일은 실행 중에 바꿀 수 없어서 Tag.* 와 같은 바탕 · 글자색을 직접 고른다 (UI 규격 9.2)
        if (isLate(t, startOfToday)) {
            holder.tvTag.setText(R.string.schedule_tag_late);
            holder.tvTag.setBackgroundResource(R.drawable.bg_tag_late);
            holder.tvTag.setTextColor(ContextCompat.getColor(c, R.color.late));
        } else if ("진행".equals(t.status)) {
            holder.tvTag.setText(t.status);
            holder.tvTag.setBackgroundResource(R.drawable.bg_tag_primary);
            holder.tvTag.setTextColor(ContextCompat.getColor(c, R.color.primary));
        } else {
            holder.tvTag.setText(t.status);
            holder.tvTag.setBackgroundResource(R.drawable.bg_tag_muted);
            holder.tvTag.setTextColor(ContextCompat.getColor(c, R.color.sub));
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle, tvSub, tvTag;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvRowTitle);
            tvSub = itemView.findViewById(R.id.tvRowSub);
            tvTag = itemView.findViewById(R.id.tvRowTag);
        }
    }
}
