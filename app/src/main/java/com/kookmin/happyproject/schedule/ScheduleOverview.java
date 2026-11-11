package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * S-06 일정 보강 (11/04) — 프로젝트 일정 카드 · 7칸 날짜 줄 · 다음 마감 · 기한 없는 업무 수.  담당 : 망다흐바야르
 * ScheduleFragment 가 이미 읽은 팀 · 업무 · 회의만으로 그린다. 저장소를 따로 부르지 않는다 (F-39~F-45).
 */
final class ScheduleOverview {

    private static final int DAYS_SHOWN = 7;     // 오늘부터 6일 뒤까지 (F-43)
    private static final int LATER_MAX = 3;      // 다음 마감은 세 개까지 (F-44)
    private static final int STEP_MIN_DP = 64;   // 단계가 많아 이보다 좁아지면 이 너비로 두고 옆으로 민다 (F-40)

    private final Context context;
    private final View boxOverview, scrollPhases, boxDays, boxLater;
    private final TextView tvFinalDday, tvFinalDate, tvPhaseNow, tvNoDue, tvDayFilter;
    private final LinearLayout llPhases, llDays;
    private final ScheduleRowAdapter laterAdapter = new ScheduleRowAdapter();

    ScheduleOverview(View root) {
        context = root.getContext();
        boxOverview = root.findViewById(R.id.boxOverview);
        scrollPhases = root.findViewById(R.id.scrollPhases);
        boxDays = root.findViewById(R.id.boxDays);
        boxLater = root.findViewById(R.id.boxLater);
        tvFinalDday = root.findViewById(R.id.tvFinalDday);
        tvFinalDate = root.findViewById(R.id.tvFinalDate);
        tvPhaseNow = root.findViewById(R.id.tvPhaseNow);
        tvNoDue = root.findViewById(R.id.tvNoDue);
        tvDayFilter = root.findViewById(R.id.tvDayFilter);
        llPhases = root.findViewById(R.id.llPhases);
        llDays = root.findViewById(R.id.llDays);

        RecyclerView rvLater = root.findViewById(R.id.rvLater);
        rvLater.setLayoutManager(new LinearLayoutManager(context));
        rvLater.setAdapter(laterAdapter);
        root.findViewById(R.id.viewLegendMeeting).setBackground(oval(R.color.done));
    }

    /** 읽는 동안에는 지난 팀의 값이 남아 보이지 않게 숨긴다 */
    void hide() {
        boxOverview.setVisibility(View.GONE);
        boxDays.setVisibility(View.GONE);
        boxLater.setVisibility(View.GONE);
        tvNoDue.setVisibility(View.GONE);
    }

    // ── 프로젝트 일정 카드 (F-39 ~ F-41) ──

    void bindProject(Team team, List<Task> tasks) {
        if (team.dueDate == null) {
            tvFinalDday.setVisibility(View.GONE);
            tvFinalDate.setText(R.string.schedule_final_due_none);
        } else {
            long days = Ui.daysUntil(team.dueDate.toDate());
            if (days > 0) tvFinalDday.setText(context.getString(R.string.schedule_dday_left, days));
            else if (days == 0) tvFinalDday.setText(R.string.schedule_dday_today);
            else tvFinalDday.setText(context.getString(R.string.schedule_dday_over, -days));
            // 홈 카드와 같은 기준으로 칠한다 — 2일 이하 · 지남은 late (홈 F-05a)
            tvFinalDday.setTextColor(color(days <= 2 ? R.color.late : R.color.primary));
            tvFinalDday.setVisibility(View.VISIBLE);
            tvFinalDate.setText(context.getString(R.string.schedule_final_due,
                    Ui.formatKo(context.getString(R.string.date_format_md_e), team.dueDate.toDate())));
        }
        bindPhases(team.phases == null ? Collections.emptyList() : team.phases, tasks, startOfToday());
        boxOverview.setVisibility(View.VISIBLE);
    }

    private void bindPhases(List<String> phases, List<Task> tasks, long today) {
        llPhases.removeAllViews();
        int n = phases.size();
        scrollPhases.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        tvPhaseNow.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        if (n == 0) return;

        boolean[] done = new boolean[n];
        Timestamp[] due = new Timestamp[n];
        int current = -1;
        for (int i = 0; i < n; i++) {
            int count = 0, finished = 0;
            for (Task t : tasks) {
                if (!phases.get(i).equals(t.phase)) continue;
                count++;
                if ("완료".equals(t.status)) finished++;
                // 단계 마감은 그 단계 업무 중 가장 늦은 기한이다 (F-40)
                if (t.dueDate != null && (due[i] == null || t.dueDate.compareTo(due[i]) > 0)) due[i] = t.dueDate;
            }
            // 업무가 하나도 없는 단계는 끝난 것으로 치지 않는다. 아직 할 일을 안 넣은 단계다
            done[i] = count > 0 && finished == count;
            if (current < 0 && !done[i]) current = i;
        }

        int width = Math.max(Ui.dp(context, STEP_MIN_DP), stepAreaWidth() / n);
        LayoutInflater inflater = LayoutInflater.from(context);
        for (int i = 0; i < n; i++) {
            View step = inflater.inflate(R.layout.item_schedule_step, llPhases, false);
            step.getLayoutParams().width = width;
            boolean late = !done[i] && due[i] != null && due[i].toDate().getTime() < today;

            View left = step.findViewById(R.id.viewStepLineLeft);
            View right = step.findViewById(R.id.viewStepLineRight);
            left.setVisibility(i == 0 ? View.INVISIBLE : View.VISIBLE);
            right.setVisibility(i == n - 1 ? View.INVISIBLE : View.VISIBLE);
            // 끝난 단계까지 이어진 선을 done 으로 칠해 어디까지 왔는지 보이게 한다
            left.setBackgroundColor(color(i > 0 && done[i - 1] ? R.color.done : R.color.border));
            right.setBackgroundColor(color(done[i] ? R.color.done : R.color.border));

            TextView dot = step.findViewById(R.id.tvStepDot);
            TextView name = step.findViewById(R.id.tvStepName);
            name.setText(phases.get(i));
            if (done[i]) {
                dot.setBackground(oval(R.color.done));
                dot.setText(R.string.schedule_step_done_mark);
                name.setTextColor(color(R.color.sub));
            } else if (i == current) {
                dot.setBackground(oval(late ? R.color.late : R.color.primary));
                dot.setText("");
                name.setTextColor(color(late ? R.color.late : R.color.primary));
                name.setTypeface(null, Typeface.BOLD);
            } else {
                dot.setBackground(ring(R.color.surface, R.color.border));
                dot.setText("");
                name.setTextColor(color(R.color.muted));
            }

            TextView date = step.findViewById(R.id.tvStepDate);
            date.setText(due[i] == null ? context.getString(R.string.schedule_step_none)
                    : Ui.formatKo(context.getString(R.string.schedule_step_date_format), due[i].toDate()));
            date.setTextColor(color(late ? R.color.late : R.color.muted));
            llPhases.addView(step);
        }
        bindPhaseNow(phases, due, current, today);
    }

    /** 단계 줄 아래 한 줄 요약 — 지금 단계 · 늦어짐 · 모두 끝남 (F-41) */
    private void bindPhaseNow(List<String> phases, Timestamp[] due, int current, long today) {
        if (current < 0) {
            tvPhaseNow.setText(R.string.schedule_phase_all_done);
            tvPhaseNow.setTextColor(color(R.color.done));
            return;
        }
        String phase = phases.get(current);
        Timestamp d = due[current];
        if (d == null) {
            tvPhaseNow.setText(context.getString(R.string.schedule_phase_now, phase));
            tvPhaseNow.setTextColor(color(R.color.sub));
            return;
        }
        String date = Ui.formatKo(context.getString(R.string.date_format_md), d.toDate());
        boolean late = d.toDate().getTime() < today;
        tvPhaseNow.setText(context.getString(late ? R.string.schedule_phase_late : R.string.schedule_phase_now_due, phase, date));
        tvPhaseNow.setTextColor(color(late ? R.color.late : R.color.sub));
    }

    /** 카드 안쪽 너비. 화면 폭에서 좌우 여백과 카드 안 여백을 뺀다 */
    private int stepAreaWidth() {
        int screen = context.getResources().getDisplayMetrics().widthPixels;
        int margin = context.getResources().getDimensionPixelSize(R.dimen.screen_margin);
        int padding = context.getResources().getDimensionPixelSize(R.dimen.card_padding);
        return screen - 2 * margin - 2 * padding;
    }

    // ── 7칸 날짜 줄 (F-43) ──

    interface OnDayPick {
        /** dayStart 는 그날 0시(ms). 같은 날을 다시 누르면 -1 */
        void onDayPick(long dayStart);
    }

    /** 오늘부터 7칸. 큰 날짜 아래 마감 개수(급한 날은 late), 회의 날은 done 점. selectedDay 칸은 primary 테두리 */
    void bindDays(List<Task> tasks, String meetingSlot, long selectedDay, OnDayPick pick) {
        llDays.removeAllViews();
        int meetingDay = meetingSlot == null || meetingSlot.isEmpty() ? -1 : daysUntilSlot(meetingSlot);
        LayoutInflater inflater = LayoutInflater.from(context);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(startOfToday());
        String selectedLabel = null;
        for (int i = 0; i < DAYS_SHOWN; i++) {
            Date day = c.getTime();
            int dayOfMonth = c.get(Calendar.DAY_OF_MONTH);
            long start = c.getTimeInMillis();
            c.add(Calendar.DAY_OF_MONTH, 1);
            long end = c.getTimeInMillis();
            // 목록(F-06)과 같은 기준 — 완료가 아니고 기한이 그날인 업무
            int dueCount = 0;
            for (Task t : tasks) {
                if ("완료".equals(t.status) || t.dueDate == null) continue;
                long ms = t.dueDate.toDate().getTime();
                if (ms >= start && ms < end) dueCount++;
            }

            View cell = inflater.inflate(R.layout.item_schedule_day, llDays, false);
            TextView name = cell.findViewById(R.id.tvDayName);
            TextView num = cell.findViewById(R.id.tvDayNum);
            TextView count = cell.findViewById(R.id.tvDayCount);
            name.setText(i == 0 ? context.getString(R.string.schedule_day_today)
                    : Ui.formatKo(context.getString(R.string.schedule_day_name_format), day));
            num.setText(String.valueOf(dayOfMonth));
            if (i == 0) {
                name.setTextColor(color(R.color.primary));
                num.setTextColor(color(R.color.primary));
            }
            // 개수 알약: 오늘 · 내일은 late, 그 뒤는 primary. 없으면 자리만 남긴다
            if (dueCount > 0) {
                GradientDrawable pill = new GradientDrawable();
                pill.setCornerRadius(Ui.dp(context, 10));
                pill.setColor(color(i <= 1 ? R.color.late : R.color.primary));
                count.setBackground(pill);
                count.setText(String.valueOf(dueCount));
            } else {
                count.setBackground(null);
                count.setText("");
            }
            View meeting = cell.findViewById(R.id.viewDayMeeting);
            meeting.setBackground(oval(R.color.done));
            meeting.setVisibility(i == meetingDay ? View.VISIBLE : View.INVISIBLE);

            boolean selected = start == selectedDay;
            cell.setSelected(selected);
            if (selected) selectedLabel = Ui.formatKo(context.getString(R.string.schedule_due_long), day);
            cell.setOnClickListener(v -> pick.onDayPick(selected ? -1 : start));

            // 점과 알약은 색으로만 구분되므로 읽어 주는 글에 마감 수와 회의를 적는다
            StringBuilder desc = new StringBuilder(Ui.formatKo(context.getString(R.string.schedule_day_desc_format), day));
            if (dueCount > 0) desc.append(context.getString(R.string.schedule_day_desc_due, dueCount));
            if (i == meetingDay) desc.append(context.getString(R.string.schedule_day_desc_meeting));
            cell.setContentDescription(desc);
            llDays.addView(cell);
        }
        tvDayFilter.setVisibility(selectedLabel == null ? View.GONE : View.VISIBLE);
        if (selectedLabel != null) tvDayFilter.setText(context.getString(R.string.schedule_day_filter, selectedLabel));
        boxDays.setVisibility(View.VISIBLE);
    }

    // ── 다음 마감 · 기한 없는 업무 수 (F-44, F-45) ──

    /** limit 은 이번 주 마감 목록(F-06)이 끝나는 때. 그보다 뒤의 마감만 "다음 마감" 이 된다 */
    void bindLater(List<Task> tasks, List<Member> members, long today, long limit, boolean weekEmpty) {
        List<Task> later = new ArrayList<>();
        int noDue = 0;
        for (Task t : tasks) {
            if ("완료".equals(t.status)) continue;
            if (t.dueDate == null) noDue++;
            else if (t.dueDate.toDate().getTime() >= limit) later.add(t);
        }
        // 이번 주가 비었을 때만 그 뒤를 미리 보여 준다. 이번 주가 있으면 그 목록이 먼저다 (F-44)
        boolean showLater = weekEmpty && !later.isEmpty();
        if (showLater) {
            Collections.sort(later, (a, b) -> a.dueDate.compareTo(b.dueDate));
            laterAdapter.setData(new ArrayList<>(later.subList(0, Math.min(LATER_MAX, later.size()))), tasks, members, today);
        }
        boxLater.setVisibility(showLater ? View.VISIBLE : View.GONE);

        // 기한이 없는 업무는 어느 목록에도 안 나오므로 빠졌다는 것을 알린다 (F-45)
        tvNoDue.setVisibility(noDue > 0 ? View.VISIBLE : View.GONE);
        if (noDue > 0) tvNoDue.setText(context.getString(R.string.schedule_no_due, noDue));
    }

    // ── 함께 쓰는 계산 ──

    /** 확정 칸("화-15")의 요일이 오늘부터 며칠 뒤인지. 오늘이 그 요일이면 0 (F-03 과 같은 계산) */
    static int daysUntilSlot(String slotKey) {
        int dayIndex = Arrays.asList(TimeGridAdapter.DAYS).indexOf(slotKey.split("-")[0]);
        int target = Calendar.MONDAY + dayIndex;   // 월~금은 Calendar 에서 연달아 있다
        return (target - Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 7) % 7;
    }

    /** 오늘 · 내일 · 모레 · n일 뒤 (F-42) */
    static String relativeDay(Context c, int days) {
        if (days == 0) return c.getString(R.string.schedule_rel_today);
        if (days == 1) return c.getString(R.string.schedule_rel_tomorrow);
        if (days == 2) return c.getString(R.string.schedule_rel_day_after);
        return c.getString(R.string.schedule_rel_days, days);
    }

    private static long startOfToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** 원은 이 모듈 안에서 코드로 칠한다. 공용 drawable 을 늘리지 않는다 (일정 스펙 9.2) */
    private GradientDrawable oval(@ColorRes int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color(fill));
        return d;
    }

    private GradientDrawable ring(@ColorRes int fill, @ColorRes int stroke) {
        GradientDrawable d = oval(fill);
        d.setStroke(Ui.dp(context, 2), color(stroke));
        return d;
    }

    private int color(@ColorRes int res) {
        return ContextCompat.getColor(context, res);
    }
}
