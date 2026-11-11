package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.delay.DelayRequestActivity;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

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
    private boolean showDate = true;
    private String myUid = "", teamId = "";

    /** 내 일 표시와 [팀장에게 기한 조정 요청] 에 쓴다 */
    public void setMine(String myUid, String teamId) {
        this.myUid = myUid == null ? "" : myUid;
        this.teamId = teamId == null ? "" : teamId;
    }

    /** 하루로 거른 목록은 모든 줄이 같은 날이라 날짜를 숨긴다 */
    public void setShowDate(boolean show) {
        showDate = show;
    }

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
        return new SimpleDateFormat(c.getString(R.string.schedule_due_long), Locale.KOREAN).format(t.dueDate.toDate());
    }

    /** 스타일은 실행 중에 바꿀 수 없어서 Tag.* 와 같은 바탕 · 글자색을 직접 고른다 (UI 규격 9.2) */
    static void bindTag(Context c, TextView tag, Task t, long startOfToday) {
        if (isLate(t, startOfToday)) {
            tag.setText(R.string.schedule_tag_late);
            tag.setBackgroundResource(R.drawable.bg_tag_late);
            tag.setTextColor(ContextCompat.getColor(c, R.color.late));
        } else if ("진행".equals(t.status)) {
            tag.setText(t.status);
            tag.setBackgroundResource(R.drawable.bg_tag_primary);
            tag.setTextColor(ContextCompat.getColor(c, R.color.primary));
        } else {
            tag.setText(t.status);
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

        // 급한 일(늦어짐 · 오늘 · 내일)은 late, 아니면 primary. 색은 얇은 띠와 작은 알약에만 쓴다
        boolean urgent = isUrgent(t, startOfToday);
        int accent = ContextCompat.getColor(c, urgent ? R.color.late : R.color.primary);
        // 맨 앞 D-day. 급한 일만 빨강, 나머지는 검정
        long days = daysLeft(t, startOfToday);
        holder.tvDday.setText(days > 0 ? c.getString(R.string.schedule_dday_left, days)
                : days == 0 ? c.getString(R.string.schedule_dday_dday)
                : c.getString(R.string.schedule_dday_over, -days));
        holder.tvDday.setTextColor(urgent ? accent : ContextCompat.getColor(c, R.color.ink));

        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(Ui.dp(c, 8));
        pill.setColor(ContextCompat.getColor(c, urgent ? R.color.late_tint : R.color.primary_tint));
        holder.tvRel.setBackground(pill);
        holder.tvRel.setText(relativeDue(c, t, startOfToday));
        holder.tvRel.setTextColor(accent);

        holder.tvDate.setText(dueLong(c, t));
        holder.tvDate.setVisibility(showDate ? View.VISIBLE : View.GONE);

        String who = t.assigneeUid == null || t.assigneeUid.isEmpty() ? null : names.get(t.assigneeUid);
        if (who == null) {
            holder.tvAvatar.setVisibility(View.GONE);
            holder.tvSub.setText(R.string.schedule_no_assignee);
        } else {
            holder.tvAvatar.setVisibility(View.VISIBLE);
            Ui.bindAvatar(holder.tvAvatar, who, null);
            holder.tvSub.setText(who);
        }
        bindTag(c, holder.tvTag, t, startOfToday);

        // 내 일은 "내 일" 태그. 늦어졌거나 오늘 · 내일 마감이면 팀장에게 기한 조정 요청 버튼 (S-14 를 "팀장에게만" 으로 연다)
        boolean mine = !myUid.isEmpty() && myUid.equals(t.assigneeUid);
        holder.tvMine.setVisibility(mine ? View.VISIBLE : View.GONE);
        boolean canDelay = mine && urgent && !teamId.isEmpty();
        holder.btnDelay.setVisibility(canDelay ? View.VISIBLE : View.GONE);
        holder.btnDelay.setOnClickListener(canDelay ? v -> c.startActivity(
                DelayRequestActivity.intent(c, teamId, t.taskId, "팀장에게만")) : null);

        holder.itemView.setContentDescription(c.getString(R.string.schedule_row_desc, t.title,
                dueLong(c, t)));
        holder.itemView.setOnClickListener(v -> ScheduleTaskSheet.show(c, t, names, allTasks, startOfToday));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle, tvSub, tvTag, tvRel, tvDate, tvAvatar, tvMine, btnDelay, tvDday;
        final View accent;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvRowTitle);
            tvSub = itemView.findViewById(R.id.tvRowSub);
            tvTag = itemView.findViewById(R.id.tvRowTag);
            tvRel = itemView.findViewById(R.id.tvRowRel);
            tvDate = itemView.findViewById(R.id.tvRowDate);
            tvAvatar = itemView.findViewById(R.id.tvRowAvatar);
            accent = itemView.findViewById(R.id.viewRowAccent);
            tvMine = itemView.findViewById(R.id.tvRowMine);
            tvDday = itemView.findViewById(R.id.tvRowDday);
            btnDelay = itemView.findViewById(R.id.btnRowDelay);
        }
    }
}
