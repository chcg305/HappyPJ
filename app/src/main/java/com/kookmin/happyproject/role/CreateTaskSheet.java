package com.kookmin.happyproject.role;

import android.app.DatePickerDialog;
import android.content.Context;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.Timestamp;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * S-08b 업무 만들기 시트 (뼈대). 이름 · 단계 · 시간 · 우선순위 · 마감(선택)을 받아 createTask 를 한 번 부른다.
 * createTask 가 문서 탭 "미배치"에 빈 칸을 함께 만들므로 이 화면은 칸을 따로 만들지 않는다 (계약 3.2).
 * 담당 : 아이게림
 * TODO(역할 담당) [＋ 새 단계](addPhase) · 담당자 고르기 · 이름 글자 수 제한 · 스펙 4절의 빈/오류 상태
 */
public class CreateTaskSheet {

    public interface OnMade { void onMade(Task task); }

    private static final int MIN_HOURS = 1;
    private static final int MAX_HOURS = 40;

    private final Context context;
    private final String teamId;
    private final List<String> phases;
    private final OnMade onMade;

    private BottomSheetDialog dialog;
    private String phase = "";
    private String priority = "보통";
    private int hours = 1;
    private Calendar due;   // null 이면 마감 없음

    public CreateTaskSheet(Context context, String teamId, List<String> phases, OnMade onMade) {
        this.context = context;
        this.teamId = teamId;
        this.phases = phases == null ? new ArrayList<>() : phases;
        this.onMade = onMade;
    }

    public void show() {
        View v = LayoutInflater.from(context).inflate(R.layout.sheet_create_task, null, false);
        dialog = new BottomSheetDialog(context);
        dialog.setContentView(v);

        EditText etName = v.findViewById(R.id.etTaskName);
        bindPhaseChips(v.findViewById(R.id.llPhaseChips));

        TextView tvHours = v.findViewById(R.id.tvHours);
        tvHours.setText(context.getString(R.string.role_sheet_hours_format, hours));
        v.findViewById(R.id.btnHoursMinus).setOnClickListener(x -> {
            hours = Math.max(MIN_HOURS, hours - 1);
            tvHours.setText(context.getString(R.string.role_sheet_hours_format, hours));
        });
        v.findViewById(R.id.btnHoursPlus).setOnClickListener(x -> {
            hours = Math.min(MAX_HOURS, hours + 1);
            tvHours.setText(context.getString(R.string.role_sheet_hours_format, hours));
        });

        TextView high = v.findViewById(R.id.chipHigh);
        TextView mid = v.findViewById(R.id.chipMid);
        TextView low = v.findViewById(R.id.chipLow);
        TextView[] chips = {high, mid, low};
        String[] values = {"높음", "보통", "낮음"};
        for (int i = 0; i < chips.length; i++) {
            final int k = i;
            chips[i].setSelected(values[i].equals(priority));
            chips[i].setOnClickListener(x -> {
                priority = values[k];
                for (TextView t : chips) t.setSelected(t == chips[k]);
            });
        }

        TextView tvDue = v.findViewById(R.id.tvDue);
        tvDue.setOnClickListener(x -> pickDue(tvDue));

        Button btnMake = v.findViewById(R.id.btnMake);
        btnMake.setOnClickListener(x -> {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(context, R.string.role_sheet_need_name, Toast.LENGTH_SHORT).show();
                return;
            }
            btnMake.setEnabled(false);
            Task t = new Task();
            t.title = name;
            t.phase = phase;
            t.estHours = hours;
            t.priority = priority;
            t.status = "대기";
            t.assigneeUid = "";
            t.dueDate = due == null ? null : new Timestamp(due.getTime());
            FirestoreRepo.get().createTask(teamId, t, new RepoCallback<Task>() {
                @Override public void onResult(Task made) {
                    Toast.makeText(context, R.string.role_sheet_made, Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    onMade.onMade(made);
                }
                @Override public void onError(Exception e) {
                    btnMake.setEnabled(true);
                    Toast.makeText(context, Ui.errorText(context, e), Toast.LENGTH_SHORT).show();
                }
            });
        });

        dialog.show();
    }

    /** 단계 칩은 하나만 고른다. 처음엔 첫째 단계 (역할 스펙 F 만들기 처음 값) */
    private void bindPhaseChips(LinearLayout row) {
        if (!phases.isEmpty()) phase = phases.get(0);
        List<TextView> chips = new ArrayList<>();
        for (String p : phases) {
            TextView chip = new TextView(context, null, 0, R.style.Chip);
            chip.setText(p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Ui.dp(context, 8));
            chip.setLayoutParams(lp);
            chip.setSelected(p.equals(phase));
            chip.setOnClickListener(x -> {
                phase = p;
                for (TextView c : chips) c.setSelected(c == chip);
            });
            chips.add(chip);
            row.addView(chip);
        }
    }

    /** 오늘보다 이른 날은 고를 수 없다 (setMinDate) */
    private void pickDue(TextView tvDue) {
        Calendar now = Calendar.getInstance();
        Calendar base = due == null ? now : due;
        DatePickerDialog d = new DatePickerDialog(context, (picker, y, m, day) -> {
            due = Calendar.getInstance();
            due.set(y, m, day, 23, 59, 0);
            tvDue.setSelected(true);
            tvDue.setText(DateFormat.format(context.getString(R.string.date_format_md), due.getTime()));
        }, base.get(Calendar.YEAR), base.get(Calendar.MONTH), base.get(Calendar.DAY_OF_MONTH));
        d.getDatePicker().setMinDate(now.getTimeInMillis() - 1000);
        d.show();
    }
}
