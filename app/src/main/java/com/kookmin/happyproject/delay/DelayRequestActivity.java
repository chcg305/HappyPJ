package com.kookmin.happyproject.delay;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.Calendar;
import java.util.List;

/**
 * S-14 기한 조정 요청.  담당 : 망다흐바야르
 * 홈 "내 할 일"에서 내 업무를 누르면 열린다. 인텐트로 teamId · taskId 두 개만 받는다 (스펙 F-01).
 *
 * 뼈대(11/2): 업무 줄 · 날짜 칩 셋(+1 · +2 · +3일) · 사유 칩 넷(선택) · 알릴 범위 · 보내기 · 사유 없이 보내기.
 * TODO(기한 조정 담당) "보낸 요청" 카드와 확인 n명(F-18 ~ F-20), 칩 배지 모양 다듬기, 스펙 6절 확인 기준 매기기
 */
public class DelayRequestActivity extends AppCompatActivity {

    public static final String EXTRA_TEAM_ID = "teamId";
    public static final String EXTRA_TASK_ID = "taskId";

    /** 화면 사이에는 ID만 넘긴다 (마스터 8.6) */
    public static Intent intent(Context c, String teamId, String taskId) {
        return new Intent(c, DelayRequestActivity.class)
                .putExtra(EXTRA_TEAM_ID, teamId)
                .putExtra(EXTRA_TASK_ID, taskId);
    }

    private String teamId, taskId;
    private Task task;
    private Team team;
    private String assigneeName = "";

    private Calendar newDue;          // 고른 날짜 칩. null 이면 아직 안 고름 (F-05)
    private String reason = "";       // 고른 사유. "" 이면 사유 없음 (F-06 · F-07)
    private String scope = "팀 전체"; // 늘 하나는 골라져 있다 (F-08)

    private TextView[] dateChips;
    private TextView[] reasonChips;
    private Button btnSend;
    private TextView btnSendNoReason;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_delay_request);

        teamId = getIntent().getStringExtra(EXTRA_TEAM_ID);
        taskId = getIntent().getStringExtra(EXTRA_TASK_ID);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnHome).setOnClickListener(v -> finish());

        if (teamId == null || teamId.isEmpty() || taskId == null || taskId.isEmpty()) {
            showEmpty(R.string.delay_not_found);
            return;
        }
        load();
    }

    /** F-02: 업무 · 팀 · 팀원을 읽는다. 내 업무가 아니면 빈 상태 (E-3) */
    private void load() {
        FirestoreRepo repo = FirestoreRepo.get();
        repo.loadTask(teamId, taskId, new RepoCallback<Task>() {
            @Override public void onResult(Task t) {
                if (isFinishing()) return;
                if (t == null || !repo.currentUid().equals(t.assigneeUid)) { showEmpty(R.string.delay_not_found); return; }
                if (t.dueDate == null) { showEmpty(R.string.delay_no_due); return; }
                task = t;
                repo.loadTeam(teamId, new RepoCallback<Team>() {
                    @Override public void onResult(Team tm) {
                        if (isFinishing()) return;
                        team = tm;
                        repo.loadMembers(teamId, new RepoCallback<List<Member>>() {
                            @Override public void onResult(List<Member> ms) {
                                if (isFinishing()) return;
                                for (Member m : ms) if (m.uid.equals(task.assigneeUid)) assigneeName = m.name;
                                bind();
                            }
                            @Override public void onError(Exception e) { showEmpty(R.string.delay_not_found); }
                        });
                    }
                    @Override public void onError(Exception e) { showEmpty(R.string.delay_not_found); }
                });
            }
            @Override public void onError(Exception e) { showEmpty(R.string.delay_not_found); }
        });
    }

    private void bind() {
        String dueText = DateFormat.format(getString(R.string.date_format_md_e), task.dueDate.toDate()).toString();
        ((TextView) findViewById(R.id.tvTaskTag)).setText(getString(R.string.delay_task_tag_format, task.status, dday(task.dueDate)));
        ((TextView) findViewById(R.id.tvTaskTitle)).setText(task.title);
        ((TextView) findViewById(R.id.tvTaskSub)).setText(getString(R.string.delay_task_sub_format,
                task.phase == null ? "" : task.phase, assigneeName, dueText));
        ((TextView) findViewById(R.id.tvNowDue)).setText(getString(R.string.delay_now_due_format, dueText));

        bindDateChips();
        bindReasonChips();
        bindScopeChips();

        btnSend = findViewById(R.id.btnSend);
        btnSendNoReason = findViewById(R.id.btnSendNoReason);
        btnSend.setOnClickListener(v -> trySend(reason));
        btnSendNoReason.setOnClickListener(v -> trySend(""));   // F-13: 골라 둔 사유가 있어도 비운다

        findViewById(R.id.progressDelay).setVisibility(View.GONE);
        findViewById(R.id.scrollDelay).setVisibility(View.VISIBLE);
    }

    /** F-04 · F-05: 지금 기한 다음 날부터 사흘. 처음엔 아무것도 고르지 않는다 */
    private void bindDateChips() {
        LinearLayout row = findViewById(R.id.llDateChips);
        dateChips = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int plus = i + 1;
            Calendar day = Calendar.getInstance();
            day.setTime(task.dueDate.toDate());
            day.add(Calendar.DAY_OF_MONTH, plus);

            TextView chip = new TextView(this, null, 0, R.style.Chip);
            chip.setGravity(android.view.Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 8));
            chip.setLayoutParams(lp);
            chip.setText(chipText(day, plus, false));
            chip.setOnClickListener(v -> {
                newDue = day;
                for (int k = 0; k < dateChips.length; k++) {
                    Calendar d = Calendar.getInstance();
                    d.setTime(task.dueDate.toDate());
                    d.add(Calendar.DAY_OF_MONTH, k + 1);
                    dateChips[k].setSelected(k == plus - 1);
                    dateChips[k].setText(chipText(d, k + 1, k == plus - 1));
                }
            });
            dateChips[i] = chip;
            row.addView(chip);
        }
    }

    private String chipText(Calendar day, int plus, boolean selected) {
        String d = DateFormat.format(getString(R.string.delay_chip_day), day.getTime()).toString();
        String w = DateFormat.format(getString(R.string.delay_chip_week), day.getTime()).toString();
        return selected ? getString(R.string.delay_chip_selected_format, d, w, plus)
                        : getString(R.string.delay_chip_format, d, w);
    }

    /** F-07: 하나만. 고른 칩을 다시 누르면 풀린다. 값은 스펙 7.2 의 네 가지 그대로 */
    private void bindReasonChips() {
        reasonChips = new TextView[]{findViewById(R.id.chipExam), findViewById(R.id.chipJob),
                findViewById(R.id.chipPersonal), findViewById(R.id.chipWait)};
        for (TextView chip : reasonChips) {
            chip.setOnClickListener(v -> {
                String value = chip.getText().toString();
                reason = value.equals(reason) ? "" : value;
                for (TextView c : reasonChips) c.setSelected(c.getText().toString().equals(reason));
            });
        }
    }

    /** F-08: 둘 중 하나는 늘 골라져 있다. 처음은 팀 전체 */
    private void bindScopeChips() {
        TextView chipTeam = findViewById(R.id.chipScopeTeam);
        TextView chipLeader = findViewById(R.id.chipScopeLeader);
        chipTeam.setSelected(true);
        chipTeam.setOnClickListener(v -> { scope = "팀 전체"; chipTeam.setSelected(true); chipLeader.setSelected(false); });
        chipLeader.setOnClickListener(v -> { scope = "팀장에게만"; chipLeader.setSelected(true); chipTeam.setSelected(false); });
    }

    /** F-09 ~ F-11 확인 뒤 보낸다 */
    private void trySend(String withReason) {
        if (newDue == null) { toast(getString(R.string.delay_need_date)); return; }
        if (!newDue.getTime().after(task.dueDate.toDate())) { toast(getString(R.string.delay_need_later)); return; }
        String me = FirestoreRepo.get().currentUid();
        String leaderUid = team.leaderUid == null ? "" : team.leaderUid;
        if ("팀장에게만".equals(scope) && leaderUid.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setMessage(R.string.delay_no_leader_ask)
                    .setPositiveButton(R.string.delay_btn_to_team, (d, w) -> send(withReason, "팀 전체"))
                    .setNegativeButton(R.string.delay_btn_cancel, null)
                    .show();
            return;
        }
        if ("팀장에게만".equals(scope) && leaderUid.equals(me)) {
            toast(getString(R.string.err_leader_self));
            return;
        }
        send(withReason, scope);
    }

    /** F-12 · F-14 ~ F-17: 네 칸만 채워 sendDelayRequest 를 한 번. 나머지는 저장소가 채운다 */
    private void send(String withReason, String toScope) {
        DelayRequest req = new DelayRequest();
        req.taskId = taskId;
        req.newDue = new Timestamp(newDue.getTime());
        req.reason = withReason;
        req.scope = toScope;

        setSending(true);
        FirestoreRepo.get().sendDelayRequest(teamId, req, new RepoCallback<Void>() {
            @Override public void onResult(Void unused) {
                if (isFinishing()) return;
                toast(getString(R.string.delay_sent));
                finish();
            }
            @Override public void onError(Exception e) {
                if (isFinishing()) return;
                setSending(false);
                toast(Ui.errorText(DelayRequestActivity.this, e));
            }
        });
    }

    private void setSending(boolean sending) {
        btnSend.setEnabled(!sending);
        btnSendNoReason.setEnabled(!sending);
        btnSend.setText(sending ? R.string.delay_sending : R.string.delay_btn_send);
    }

    /** 홈 D-day 와 같은 계산 (홈 스펙 F-05) */
    private String dday(Timestamp due) {
        Calendar today = Calendar.getInstance();
        Calendar d = Calendar.getInstance();
        d.setTime(due.toDate());
        for (Calendar k : new Calendar[]{today, d}) {
            k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0);
            k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        }
        long days = java.util.concurrent.TimeUnit.MILLISECONDS.toDays(d.getTimeInMillis() - today.getTimeInMillis());
        if (days > 0) return getString(R.string.home_dday_format, days);
        if (days == 0) return getString(R.string.home_dday_today);
        return getString(R.string.home_dday_over, -days);
    }

    private void showEmpty(int msg) {
        findViewById(R.id.progressDelay).setVisibility(View.GONE);
        findViewById(R.id.scrollDelay).setVisibility(View.GONE);
        findViewById(R.id.llEmptyDelay).setVisibility(View.VISIBLE);
        ((TextView) findViewById(R.id.tvEmptyDelay)).setText(msg);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
