package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.util.List;
import java.util.Map;

/**
 * S-06 업무 자세히 보기. 이번 주 마감의 업무 카드를 누르면 아래에서 올라온다.  담당 : 망다흐바야르
 * 제목 · 단계와 상태 태그, 마감 카드(색 띠 · 큰 날짜 · D-day 알약), 정보 카드(담당 · 우선순위 · 예상 시간 · 상태), 먼저 할 일.
 * 목록 카드와 같은 규칙으로 급한 일(늦어짐 · 오늘 · 내일)만 late 색을 쓴다. 색은 띠와 작은 알약에만 둔다.
 * Task 에 시작일이 없어서 마감일만 보여 준다. 보기만 하고 고치는 일은 역할 탭이 맡는다.
 * 새 라이브러리 없이 이미 쓰는 Material Components 의 BottomSheetDialog 를 쓴다 (역할 탭 CreateTaskSheet 와 같은 방식)
 */
class ScheduleTaskSheet {

    private ScheduleTaskSheet() {}

    static void show(Context c, Task t, Map<String, String> names, List<Task> allTasks, long startOfToday) {
        BottomSheetDialog dialog = new BottomSheetDialog(c);
        View v = LayoutInflater.from(c).inflate(R.layout.sheet_schedule_task, null);
        String none = c.getString(R.string.schedule_task_none);

        ((TextView) v.findViewById(R.id.tvTaskTitle)).setText(t.title);
        TextView phase = v.findViewById(R.id.tvTaskPhase);
        phase.setText(t.phase);
        phase.setVisibility(empty(t.phase) ? View.GONE : View.VISIBLE);
        ScheduleRowAdapter.bindTag(c, v.findViewById(R.id.tvTaskTag), t, startOfToday);

        // 마감 카드
        boolean late = ScheduleRowAdapter.isLate(t, startOfToday);
        boolean urgent = ScheduleRowAdapter.isUrgent(t, startOfToday);
        int accent = ContextCompat.getColor(c, urgent ? R.color.late : R.color.primary);
        GradientDrawable bar = new GradientDrawable();
        bar.setCornerRadius(Ui.dp(c, 2));
        bar.setColor(accent);
        v.findViewById(R.id.viewTaskAccent).setBackground(bar);

        TextView due = v.findViewById(R.id.tvTaskDue);
        TextView dday = v.findViewById(R.id.tvTaskDday);
        if (t.dueDate == null) {
            due.setText(R.string.schedule_task_no_due);
            dday.setVisibility(View.GONE);
        } else {
            due.setText(ScheduleRowAdapter.dueLong(c, t));
            long days = ScheduleRowAdapter.daysLeft(t, startOfToday);
            if (days > 0) dday.setText(c.getString(R.string.schedule_dday_left, days));
            else if (days == 0) dday.setText(R.string.schedule_dday_today);
            else dday.setText(c.getString(R.string.schedule_dday_over, -days));
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(Ui.dp(c, 12));
            pill.setColor(ContextCompat.getColor(c, urgent ? R.color.late_tint : R.color.primary_tint));
            dday.setBackground(pill);
            dday.setTextColor(accent);
        }

        // 정보 카드
        LinearLayout info = v.findViewById(R.id.llTaskInfo);
        String who = empty(t.assigneeUid) ? null : names.get(t.assigneeUid);
        TextView whoView = addRow(c, info, R.string.schedule_task_assignee,
                who == null ? c.getString(R.string.schedule_no_assignee) : who);
        if (who != null) {
            // 이름 앞에 작은 얼굴
            TextView face = new TextView(c);
            face.setGravity(Gravity.CENTER);
            face.setTextColor(ContextCompat.getColor(c, R.color.on_primary));
            face.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, c.getResources().getDimension(R.dimen.text_label));
            face.setTypeface(null, android.graphics.Typeface.BOLD);
            Ui.bindAvatar(face, who, null);
            LinearLayout row = (LinearLayout) whoView.getParent();
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22));
            lp.setMarginEnd(Ui.dp(c, 8));
            row.addView(face, row.indexOfChild(whoView), lp);
            whoView.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        TextView prio = addRow(c, info, R.string.schedule_task_priority, empty(t.priority) ? none : t.priority);
        if (!empty(t.priority)) {
            // 높음 late · 보통 primary · 낮음 muted 점
            int dotColor = "높음".equals(t.priority) ? R.color.late
                    : "낮음".equals(t.priority) ? R.color.muted : R.color.primary;
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(ContextCompat.getColor(c, dotColor));
            int d = Ui.dp(c, 8);
            dot.setSize(d, d);
            prio.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
            prio.setCompoundDrawablePadding(Ui.dp(c, 8));
        }
        addRow(c, info, R.string.schedule_task_hours, t.estHours > 0
                ? c.getString(R.string.schedule_task_hours_value, t.estHours) : none);
        addRow(c, info, R.string.schedule_task_status, late
                ? c.getString(R.string.schedule_tag_late) : empty(t.status) ? none : t.status);

        // 먼저 끝나야 하는 일은 ID 대신 제목으로, 끝났으면 완료 표시. 지워진 업무는 건너뛴다
        LinearLayout depends = v.findViewById(R.id.llTaskDepends);
        if (t.dependsOn != null) {
            for (String id : t.dependsOn) {
                for (Task other : allTasks) {
                    if (!id.equals(other.taskId)) continue;
                    TextView row = new TextView(c);
                    row.setTextAppearance(R.style.Text_Body);
                    boolean done = "완료".equals(other.status);
                    row.setText(c.getString(done ? R.string.schedule_task_depend_done
                            : R.string.schedule_task_depend_todo, other.title));
                    row.setTextColor(ContextCompat.getColor(c, done ? R.color.done : R.color.ink));
                    row.setBackgroundResource(R.drawable.bg_card);
                    int pad = Ui.dp(c, 14);
                    row.setPadding(pad, pad, pad, pad);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = Ui.dp(c, 6);
                    depends.addView(row, lp);
                }
            }
        }
        if (depends.getChildCount() == 0) {
            TextView empty = new TextView(c);
            empty.setTextAppearance(R.style.Text_Caption);
            empty.setText(R.string.schedule_task_depend_none);
            depends.addView(empty);
        }

        dialog.setContentView(v);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.show();
    }

    /** 왼쪽 회색 이름 · 오른쪽 값 한 줄. 줄 사이에 얇은 선. 값 TextView 를 돌려준다 */
    private static TextView addRow(Context c, LinearLayout parent, int labelRes, String value) {
        if (parent.getChildCount() > 0) {
            View line = new View(c);
            line.setBackgroundColor(ContextCompat.getColor(c, R.color.border));
            parent.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(c, 1)));
        }
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(c, 14);
        row.setPadding(0, pad, 0, pad);

        TextView label = new TextView(c);
        label.setTextAppearance(R.style.Text_Caption);
        label.setText(labelRes);
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView val = new TextView(c);
        val.setTextAppearance(R.style.Text_CardTitle);
        val.setText(value);
        val.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        row.addView(val, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        parent.addView(row);
        return val;
    }

    private static boolean empty(String s) {
        return s == null || s.isEmpty();
    }
}
