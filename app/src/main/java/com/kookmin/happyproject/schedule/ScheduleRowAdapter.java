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
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * S-06 "이번 주 마감" 목록.  담당 : 망다흐바야르
 * 고르기 · 정렬은 ScheduleFragment 가 하고, 여기는 한 줄을 그리기만 한다 (F-07, F-08)
 * 카드를 누르면 업무 자세히 보기 시트를 띄운다 (ScheduleTaskSheet)
 */
public class ScheduleRowAdapter extends RecyclerView.Adapter<ScheduleRowAdapter.ViewHolder> {

    private List<Task> items = new ArrayList<>();
    private List<Task> allTasks = new ArrayList<>();
    private final Map<String, String> names = new HashMap<>();
    private long startOfToday;

    /** allTasks 는 자세히 보기에서 "먼저 할 일" 의 제목을 찾는 데만 쓴다 */
    public void setData(List<Task> tasks, List<Task> allTasks, List<Member> members, long startOfToday) {
        this.items = tasks;
        this.allTasks = allTasks;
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

    /** 마감까지 남은 날. "오늘" · "내일" · "모레" · "n일 뒤" · 지났으면 "n일 지남" */
    static String relativeDue(Context c, Task t, long startOfToday) {
        long days = daysLeft(t, startOfToday);
        if (days < 0) return c.getString(R.string.schedule_rel_over, -days);
        return ScheduleOverview.relativeDay(c, (int) days);
    }

    /** 오늘 0, 내일 1, 어제 -1 */
    static long daysLeft(Task t, long startOfToday) {
        return Math.floorDiv(t.dueDate.toDate().getTime() - startOfToday, 24L * 60 * 60 * 1000);
    }

    /** 늦어졌거나 오늘 · 내일이 마감이면 급한 일. 마감 날짜를 late(빨강)로, 아니면 ink(검정)로 쓴다 */
    static boolean isUrgent(Task t, long startOfToday) {
        return t.dueDate != null && !"완료".equals(t.status) && daysLeft(t, startOfToday) <= 1;
    }

    /** "11월 9일 (월)" — 요일은 한국어로 고정 */
    static String dueLong(Context c, Task t) {
        return new SimpleDateFormat(c.getString(R.string.schedule_due_long), c.getResources().getConfiguration().getLocales().get(0)).format(t.dueDate.toDate());
    }

    /** 스타일은 실행 중에 바꿀 수 없어서 Tag.* 와 같은 바탕 · 글자색을 직접 고른다 (UI 규격 9.2) */
    static void bindTag(Context c, TextView tag, Task t, long startOfToday) {
        if (isLate(t, startOfToday)) {
            tag.setText(R.string.schedule_tag_late);
            tag.setBackgroundResource(R.drawable.bg_tag_late);
            tag.setTextColor(ContextCompat.getColor(c, R.color.late));
        } else if ("진행".equals(t.status)) {
            tag.setText(DisplayText.status(c, t.status));
            tag.setBackgroundResource(R.drawable.bg_tag_primary);
            tag.setTextColor(ContextCompat.getColor(c, R.color.primary));
        } else {
            tag.setText(DisplayText.status(c, t.status));
            tag.setBackgroundResource(R.drawable.bg_tag_muted);
            tag.setTextColor(ContextCompat.getColor(c, R.color.sub));
        }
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

        // 마감 날짜를 왼쪽에 크게: "11월" / "9" / "월". 급한 일(늦어짐 · 오늘 · 내일)은 빨강, 나머지는 검정
        int dateColor = ContextCompat.getColor(c, isUrgent(t, startOfToday) ? R.color.late : R.color.ink);
        holder.tvMonth.setText(DateFormat.format(c.getString(R.string.schedule_row_month), t.dueDate.toDate()));
        holder.tvDay.setText(DateFormat.format("d", t.dueDate.toDate()));
        holder.tvDay.setTextColor(dateColor);
        // 기기 언어가 영어여도 앱 글과 맞게 한국어 요일을 쓴다
        holder.tvDow.setText(new SimpleDateFormat("E", c.getResources().getConfiguration().getLocales().get(0)).format(t.dueDate.toDate()));

        String who = t.assigneeUid == null || t.assigneeUid.isEmpty() ? null : names.get(t.assigneeUid);
        if (who == null) who = c.getString(R.string.schedule_no_assignee);
        // 남은 날을 크게, 담당은 그 옆에 작게
        holder.tvRel.setText(relativeDue(c, t, startOfToday));
        holder.tvRel.setTextColor(dateColor);
        holder.tvSub.setText(who);
        bindTag(c, holder.tvTag, t, startOfToday);

        holder.itemView.setContentDescription(c.getString(R.string.schedule_row_desc, t.title,
                dueLong(c, t)));
        holder.itemView.setOnClickListener(v -> ScheduleTaskSheet.show(c, t, names, allTasks, startOfToday));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle, tvSub, tvTag, tvMonth, tvDay, tvDow, tvRel;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvRowTitle);
            tvSub = itemView.findViewById(R.id.tvRowSub);
            tvTag = itemView.findViewById(R.id.tvRowTag);
            tvMonth = itemView.findViewById(R.id.tvRowMonth);
            tvDay = itemView.findViewById(R.id.tvRowDay);
            tvDow = itemView.findViewById(R.id.tvRowDow);
            tvRel = itemView.findViewById(R.id.tvRowRel);
        }
    }
}
