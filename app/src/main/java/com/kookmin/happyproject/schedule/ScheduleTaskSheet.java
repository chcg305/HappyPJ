package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.util.List;
import java.util.Map;

/**
 * S-06 업무 자세히 보기. 이번 주 마감의 업무 카드를 누르면 아래에서 올라온다.  담당 : 망다흐바야르
 * 위에서부터 단계 · 상태 태그와 제목, D-day 를 크게 쓴 마감 상자, 담당 · 우선순위 · 예상 시간 · 상태 네 칸, 먼저 할 일.
 * Task 에 시작일이 없어서 마감일만 보여 준다. 보기만 하고 고치는 일은 역할 탭이 맡는다.
 * 새 라이브러리 없이 이미 쓰는 Material Components 의 BottomSheetDialog 를 쓴다 (역할 탭 CreateTaskSheet 와 같은 방식)
 */
class ScheduleTaskSheet {

    private ScheduleTaskSheet() {}

    static void show(Context c, Task t, Map<String, String> names, List<Task> allTasks, long startOfToday) {
        BottomSheetDialog dialog = new BottomSheetDialog(c);
        View v = LayoutInflater.from(c).inflate(R.layout.sheet_schedule_task, null);
        String none = c.getString(R.string.schedule_task_none);

        // 단계 · 상태 태그와 제목
        TextView phase = v.findViewById(R.id.tvTaskPhase);
        phase.setText(t.phase);
        phase.setVisibility(empty(t.phase) ? View.GONE : View.VISIBLE);
        ScheduleRowAdapter.bindTag(c, v.findViewById(R.id.tvTaskTag), t, startOfToday);
        ((TextView) v.findViewById(R.id.tvTaskTitle)).setText(t.title);

        // 마감 상자. 급한 일(늦어짐 · 오늘 · 내일)은 late 계열, 아니면 바탕 bg 에 검정 글자 (카드 목록과 같은 규칙)
        boolean late = ScheduleRowAdapter.isLate(t, startOfToday);
        boolean urgent = ScheduleRowAdapter.isUrgent(t, startOfToday);
        int accent = ContextCompat.getColor(c, urgent ? R.color.late : R.color.ink);
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(c.getResources().getDimension(R.dimen.card_radius));
        box.setColor(ContextCompat.getColor(c, urgent ? R.color.late_tint : R.color.bg));
        v.findViewById(R.id.boxTaskDue).setBackground(box);
        View line = v.findViewById(R.id.viewTaskDueLine);
        line.setBackgroundColor(accent);
        line.setAlpha(0.25f);

        TextView dday = v.findViewById(R.id.tvTaskDday);
        TextView due = v.findViewById(R.id.tvTaskDue);
        TextView rel = v.findViewById(R.id.tvTaskDueRel);
        dday.setTextColor(accent);
        if (t.dueDate == null) {
            dday.setText(none);
            due.setText(R.string.schedule_task_no_due);
            rel.setVisibility(View.GONE);
        } else {
            long days = ScheduleRowAdapter.daysLeft(t, startOfToday);
            if (days > 0) dday.setText(c.getString(R.string.schedule_dday_left, days));
            else if (days == 0) dday.setText(R.string.schedule_dday_today);
            else dday.setText(c.getString(R.string.schedule_dday_over, -days));
            due.setText(ScheduleRowAdapter.dueLong(c, t));
            // 왼쪽 큰 D-day 와 같은 말("오늘" · "3일 뒤")이 두 번 나오지 않게 남은 날 줄은 숨긴다
            rel.setVisibility(View.GONE);
        }

        // 담당: 얼굴 + 이름
        String who = empty(t.assigneeUid) ? null : names.get(t.assigneeUid);
        TextView avatar = v.findViewById(R.id.tvTaskAvatar);
        if (who == null) {
            avatar.setVisibility(View.GONE);
            ((TextView) v.findViewById(R.id.tvTaskAssignee)).setText(empty(t.assigneeUid)
                    ? R.string.schedule_no_assignee : R.string.account_deleted_user);
        } else {
            Ui.bindAvatar(avatar, who, null);
            ((TextView) v.findViewById(R.id.tvTaskAssignee)).setText(who);
        }

        // 우선순위: 높음 late · 보통 primary · 낮음 muted 점
        int dotColor = "높음".equals(t.priority) ? R.color.late
                : "낮음".equals(t.priority) ? R.color.muted : R.color.primary;
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(ContextCompat.getColor(c, dotColor));
        View dotView = v.findViewById(R.id.viewTaskPriorityDot);
        dotView.setBackground(dot);
        dotView.setVisibility(empty(t.priority) ? View.GONE : View.VISIBLE);
        ((TextView) v.findViewById(R.id.tvTaskPriority)).setText(empty(t.priority) ? none : DisplayText.priority(c, t.priority));

        ((TextView) v.findViewById(R.id.tvTaskHours)).setText(t.estHours > 0
                ? c.getString(R.string.schedule_task_hours_value, t.estHours) : none);
        ((TextView) v.findViewById(R.id.tvTaskStatus)).setText(late
                ? c.getString(R.string.schedule_tag_late) : empty(t.status) ? none : DisplayText.status(c, t.status));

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
                    int pad = Ui.dp(c, 12);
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

    private static boolean empty(String s) {
        return s == null || s.isEmpty();
    }
}
