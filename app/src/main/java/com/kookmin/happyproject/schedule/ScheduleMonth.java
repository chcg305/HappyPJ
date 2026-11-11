package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.util.Calendar;
import java.util.List;

/**
 * S-06 마감 달력 (11/11).  담당 : 망다흐바야르
 * 한 달 격자에 완료가 아닌 업무의 마감을 찍는다. 내 업무는 primary 개수 알약, 다른 사람 업무는 회색 점, 확정 회의 날은 done 점.
 * 칸을 누르면 그날 0시(ms)를, 같은 칸을 다시 누르면 -1 을 돌려준다. ‹ › 는 달을 옮긴다
 */
class ScheduleMonth {

    interface Listener {
        void onDayPick(long dayStart);
        void onMonthMove(int delta);
    }

    private static final String[] DOW = {"일", "월", "화", "수", "목", "금", "토"};

    private final Context context;
    private final TextView tvTitle;
    private final LinearLayout llWeeks;

    ScheduleMonth(View root, Listener listener) {
        context = root.getContext();
        tvTitle = root.findViewById(R.id.tvMonthTitle);
        llWeeks = root.findViewById(R.id.llMonthWeeks);
        root.findViewById(R.id.btnMonthPrev).setOnClickListener(v -> listener.onMonthMove(-1));
        root.findViewById(R.id.btnMonthNext).setOnClickListener(v -> listener.onMonthMove(1));
        this.listener = listener;

        LinearLayout dow = root.findViewById(R.id.llMonthDow);
        for (int i = 0; i < DOW.length; i++) {
            TextView t = new TextView(context);
            t.setTextAppearance(R.style.Text_Label);
            t.setText(DOW[i]);
            t.setGravity(Gravity.CENTER);
            if (i == 0) t.setTextColor(color(R.color.late));
            dow.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.findViewById(R.id.viewLegendMine).setBackground(oval(R.color.primary));
        root.findViewById(R.id.viewLegendOthers).setBackground(oval(R.color.muted));
        root.findViewById(R.id.viewLegendMeet).setBackground(oval(R.color.done));
    }

    private final Listener listener;

    /**
     * monthOffset 은 이번 달에서 몇 달 옮겼는지. meetingDay 는 확정 회의 날 0시(ms), 없으면 -1.
     * selectedDay 칸은 primary 테두리, 오늘은 primary 원
     */
    void bind(List<Task> tasks, String myUid, long meetingDay, long selectedDay, int monthOffset, long today) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(today);
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.add(Calendar.MONTH, monthOffset);
        tvTitle.setText(Ui.formatKo(context.getString(R.string.schedule_month_title), c.getTime()));
        int month = c.get(Calendar.MONTH);
        // 첫 주의 일요일로 돌아간다
        c.add(Calendar.DAY_OF_MONTH, -(c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY));

        llWeeks.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(context);
        for (int w = 0; w < 6; w++) {
            // 다음 달로 넘어간 주는 그리지 않는다 (5주 달은 5줄)
            if (w > 0 && c.get(Calendar.MONTH) != month) break;
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int d = 0; d < 7; d++) {
                long start = c.getTimeInMillis();
                boolean inMonth = c.get(Calendar.MONTH) == month;
                int dayOfMonth = c.get(Calendar.DAY_OF_MONTH);
                c.add(Calendar.DAY_OF_MONTH, 1);
                long end = c.getTimeInMillis();

                View cell = inflater.inflate(R.layout.item_schedule_month_day, row, false);
                row.addView(cell);
                if (!inMonth) {
                    cell.setVisibility(View.INVISIBLE);
                    continue;
                }
                int mine = 0, others = 0;
                for (Task t : tasks) {
                    if ("완료".equals(t.status) || t.dueDate == null) continue;
                    long ms = t.dueDate.toDate().getTime();
                    if (ms < start || ms >= end) continue;
                    if (myUid.equals(t.assigneeUid)) mine++;
                    else others++;
                }
                TextView num = cell.findViewById(R.id.tvMonthDay);
                num.setText(String.valueOf(dayOfMonth));
                if (d == 0) num.setTextColor(color(R.color.late));
                if (start == today) {
                    num.setBackground(oval(R.color.primary));
                    num.setTextColor(color(R.color.on_primary));
                    num.setTypeface(null, Typeface.BOLD);
                } else if (start < today) {
                    num.setTextColor(color(R.color.muted));
                }

                TextView pill = cell.findViewById(R.id.tvMonthMine);
                if (mine > 0) {
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(Ui.dp(context, 8));
                    // 내 일 중 오늘 · 내일 · 지난 날은 late 로 급함을 알린다
                    bg.setColor(color(start <= today + 24L * 60 * 60 * 1000 ? R.color.late : R.color.primary));
                    pill.setBackground(bg);
                    pill.setText(String.valueOf(mine));
                    pill.setVisibility(View.VISIBLE);
                }
                View o = cell.findViewById(R.id.viewMonthOthers);
                o.setBackground(oval(R.color.muted));
                o.setVisibility(others > 0 ? View.VISIBLE : View.GONE);
                View m = cell.findViewById(R.id.viewMonthMeet);
                m.setBackground(oval(R.color.done));
                m.setVisibility(start == meetingDay ? View.VISIBLE : View.GONE);

                boolean selected = start == selectedDay;
                if (selected) {
                    GradientDrawable ring = new GradientDrawable();
                    ring.setCornerRadius(Ui.dp(context, 10));
                    ring.setStroke(Ui.dp(context, 2), color(R.color.primary));
                    ring.setColor(color(R.color.primary_tint));
                    cell.setBackground(ring);
                }
                cell.setClickable(true);
                cell.setFocusable(true);
                cell.setOnClickListener(v -> listener.onDayPick(selected ? -1 : start));
                StringBuilder desc = new StringBuilder(context.getString(R.string.schedule_month_desc, dayOfMonth));
                if (mine > 0) desc.append(context.getString(R.string.schedule_month_desc_mine, mine));
                if (others > 0) desc.append(context.getString(R.string.schedule_month_desc_others, others));
                if (start == meetingDay) desc.append(context.getString(R.string.schedule_day_desc_meeting));
                cell.setContentDescription(desc);
            }
            llWeeks.addView(row);
        }
    }

    private GradientDrawable oval(@ColorRes int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color(fill));
        return d;
    }

    private int color(@ColorRes int res) {
        return ContextCompat.getColor(context, res);
    }
}
