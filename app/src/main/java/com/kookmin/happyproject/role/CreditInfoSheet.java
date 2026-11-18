package com.kookmin.happyproject.role;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;

/**
 * 기여도 계산 방법 시트 (v1.8, 11/16 스프린트 리뷰).  크레딧 세그의 "계산 방법 ⓘ" 로 연다.
 * 지분이 어떻게 나온 숫자인지 팀원 누구나 확인할 수 있게, 수식 · 지금 이 팀의 양식 · 예시 한 줄을 보여 준다.
 * 읽기만 한다 — 양식은 팀장 메뉴에서 바꾼다. 숫자는 모두 CreditScore 에서 가져와 화면의 점수와 어긋나지 않는다.
 */
class CreditInfoSheet {

    // 예시에 쓰는 업무: 3시간짜리 난이도 상. 양식에서 꺼진 항목은 CreditScore 가 1시간 · 중으로 바꿔 계산한다
    private static final int EXAMPLE_HOURS = 3;

    private final Context c;
    private final Team form;

    CreditInfoSheet(Context c, Team form) {
        this.c = c;
        this.form = form;
    }

    void show() {
        BottomSheetDialog dialog = new BottomSheetDialog(c);
        View v = LayoutInflater.from(c).inflate(R.layout.sheet_credit_info, null);
        dialog.setContentView(v);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);

        boolean hours = CreditScore.hoursOn(form), difficulty = CreditScore.difficultyOn(form);
        LinearLayout ll = v.findViewById(R.id.llCreditInfoForm);
        field(ll, R.string.leader_form_hours, hours,
                hours ? R.string.credit_info_hours_on : R.string.credit_info_hours_off);
        field(ll, R.string.leader_form_difficulty, difficulty,
                difficulty ? R.string.credit_info_difficulty_on : R.string.credit_info_difficulty_off);
        field(ll, R.string.leader_form_priority, Team.fieldOn(form, Team.FIELD_PRIORITY), R.string.credit_info_sort_only);
        field(ll, R.string.leader_form_due, Team.fieldOn(form, Team.FIELD_DUE), R.string.credit_info_sort_only);

        TextView example = v.findViewById(R.id.tvCreditInfoExample);
        if (!hours && !difficulty) {
            example.setText(R.string.credit_info_example_count);
        } else {
            Task t = new Task();
            t.estHours = EXAMPLE_HOURS;
            t.difficulty = Task.DIFFICULTY_HIGH;
            t.difficultyApproved = true;
            int h = CreditScore.hours(t, form), level = CreditScore.level(t, form);
            example.setText(c.getString(R.string.credit_info_example, h,
                    CreateTaskSheet.difficultyLabel(c, level), CreditScore.weight(level), CreditScore.score(t, form)));
        }
        dialog.show();
    }

    private void field(LinearLayout parent, int name, boolean on, int note) {
        View row = LayoutInflater.from(c).inflate(R.layout.item_credit_info_field, parent, false);
        ((TextView) row.findViewById(R.id.tvFieldName)).setText(name);
        TextView state = row.findViewById(R.id.tvFieldState);
        state.setText(on ? R.string.credit_info_on : R.string.credit_info_off);
        state.setBackgroundResource(on ? R.drawable.bg_tag_primary : R.drawable.bg_tag_muted);
        state.setTextColor(ContextCompat.getColor(c, on ? R.color.primary : R.color.sub));
        ((TextView) row.findViewById(R.id.tvFieldNote)).setText(note);
        parent.addView(row);
    }
}
