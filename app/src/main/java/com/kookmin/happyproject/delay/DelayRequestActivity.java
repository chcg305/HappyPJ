package com.kookmin.happyproject.delay;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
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
    /** 처음 고를 범위 "팀 전체" | "팀장에게만". 없으면 "팀 전체" (일정 탭의 [팀장에게 기한 조정 요청] 이 "팀장에게만" 으로 연다) */
    public static final String EXTRA_SCOPE = "scope";

    /** 화면 사이에는 ID만 넘긴다 (마스터 8.6) */
    public static Intent intent(Context c, String teamId, String taskId) {
        return new Intent(c, DelayRequestActivity.class)
                .putExtra(EXTRA_TEAM_ID, teamId)
                .putExtra(EXTRA_TASK_ID, taskId);
    }

    public static Intent intent(Context c, String teamId, String taskId, String scope) {
        return intent(c, teamId, taskId).putExtra(EXTRA_SCOPE, scope);
    }

    private int generation;
    private int pickedPlus;
    private boolean sending;
    private AlertDialog scopeDialog;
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
        String firstScope = getIntent().getStringExtra(EXTRA_SCOPE);
        if ("팀장에게만".equals(firstScope)) scope = firstScope;
        // 회전 뒤 칩 표시와 전송값이 어긋나지 않게 같은 선택을 복원한다 (F-05, F-07, F-08).
        if (savedInstanceState != null) {
            pickedPlus = savedInstanceState.getInt("delayPlus", 0);
            reason = savedInstanceState.getString("delayReason", "");
            scope = savedInstanceState.getString("delayScope", "팀 전체");
        }
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnHome).setOnClickListener(v -> finish());
        findViewById(R.id.btnRetryDelay).setOnClickListener(v -> load());

        if (teamId == null || teamId.isEmpty() || taskId == null || taskId.isEmpty()) {
            showEmpty(R.string.delay_not_found);
            return;
        }
        load();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("delayPlus", pickedPlus);
        outState.putString("delayReason", reason);
        outState.putString("delayScope", scope);
        super.onSaveInstanceState(outState);
    }

    @Override protected void onDestroy() {
        generation++;
        if (scopeDialog != null) scopeDialog.dismiss();
        super.onDestroy();
    }

    private boolean alive(int gen) {
        return !isFinishing() && !isDestroyed() && gen == generation;
    }

    /** F-02: 업무 · 팀 · 팀원을 읽는다. 내 업무가 아니면 빈 상태 (E-3) */
    private void load() {
        final int gen = ++generation;
        findViewById(R.id.llEmptyDelay).setVisibility(View.GONE);
        findViewById(R.id.scrollDelay).setVisibility(View.GONE);
        findViewById(R.id.progressDelay).setVisibility(View.VISIBLE);
        FirestoreRepo repo = FirestoreRepo.get();
        repo.loadTask(teamId, taskId, new RepoCallback<Task>() {
            @Override public void onResult(Task t) {
                if (!alive(gen)) return;
                if (t == null || !repo.currentUid().equals(t.assigneeUid)) { showEmpty(R.string.delay_not_found); return; }
                if (t.dueDate == null) { showEmpty(R.string.delay_no_due); return; }
                task = t;
                repo.loadTeam(teamId, new RepoCallback<Team>() {
                    @Override public void onResult(Team tm) {
                        if (!alive(gen)) return;
                        team = tm;
                        repo.loadMembers(teamId, new RepoCallback<List<Member>>() {
                            @Override public void onResult(List<Member> ms) {
                                if (!alive(gen)) return;
                                for (Member m : ms) if (m.uid.equals(task.assigneeUid)) assigneeName = m.name;
                                bind();
                            }
                            @Override public void onError(Exception e) { if (alive(gen)) showReadError(e); }
                        });
                    }
                    @Override public void onError(Exception e) { if (alive(gen)) showReadError(e); }
                });
            }
            @Override public void onError(Exception e) { if (alive(gen)) showReadError(e); }
        });
    }

    private void bind() {
        String dueText = Ui.formatKo(getString(R.string.date_format_md_e), task.dueDate.toDate());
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
        // 한 마디(선택)는 칩 사유 뒤에 붙여 reason 하나로 보낸다. 모델을 바꾸지 않으려고 칸을 따로 두지 않는다
        btnSend.setOnClickListener(v -> trySend(withNote(reason)));
        btnSendNoReason.setOnClickListener(v -> trySend(""));   // F-13: 골라 둔 사유가 있어도 비운다

        findViewById(R.id.progressDelay).setVisibility(View.GONE);
        findViewById(R.id.scrollDelay).setVisibility(View.VISIBLE);
    }

    /** F-04 · F-05: 지금 기한 다음 날부터 사흘. 처음엔 아무것도 고르지 않는다 */
    private void bindDateChips() {
        LinearLayout row = findViewById(R.id.llDateChips);
        row.removeAllViews();
        newDue = null;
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
            boolean selected = pickedPlus == plus;
            chip.setSelected(selected);
            chip.setText(chipText(day, plus, selected));
            if (selected) newDue = day;
            chip.setOnClickListener(v -> {
                pickedPlus = plus;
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
        String d = Ui.formatKo(getString(R.string.delay_chip_day), day.getTime());
        String w = Ui.formatKo(getString(R.string.delay_chip_week), day.getTime());
        return selected ? getString(R.string.delay_chip_selected_format, d, w, plus)
                        : getString(R.string.delay_chip_format, d, w);
    }

    /** F-07: 하나만. 고른 칩을 다시 누르면 풀린다. 값은 스펙 7.2 의 네 가지 그대로 */
    private void bindReasonChips() {
        reasonChips = new TextView[]{findViewById(R.id.tvChipExam), findViewById(R.id.tvChipJob),
                findViewById(R.id.tvChipPersonal), findViewById(R.id.tvChipWait)};
        for (TextView chip : reasonChips) {
            chip.setSelected(chip.getText().toString().equals(reason));
            chip.setOnClickListener(v -> {
                String value = chip.getText().toString();
                reason = value.equals(reason) ? "" : value;
                for (TextView c : reasonChips) c.setSelected(c.getText().toString().equals(reason));
            });
        }
    }

    /** F-08: 둘 중 하나는 늘 골라져 있다. 처음은 팀 전체 */
    private void bindScopeChips() {
        TextView chipTeam = findViewById(R.id.tvChipScopeTeam);
        TextView chipLeader = findViewById(R.id.tvChipScopeLeader);
        chipTeam.setSelected("팀 전체".equals(scope));
        chipLeader.setSelected("팀장에게만".equals(scope));
        chipTeam.setOnClickListener(v -> { scope = "팀 전체"; chipTeam.setSelected(true); chipLeader.setSelected(false); });
        chipLeader.setOnClickListener(v -> { scope = "팀장에게만"; chipLeader.setSelected(true); chipTeam.setSelected(false); });
    }

    /** 칩 사유 + 한 마디. 둘 다 없으면 "" */
    private String withNote(String chipReason) {
        android.widget.EditText et = findViewById(R.id.etDelayNote);
        String note = et == null ? "" : et.getText().toString().trim();
        if (note.isEmpty()) return chipReason;
        if (chipReason == null || chipReason.isEmpty()) return note;
        return getString(R.string.delay_reason_with_note, chipReason, note);
    }

    /** F-09 ~ F-11 확인 뒤 보낸다 */
    private void trySend(String withReason) {
        // 확인 창에서도 연타로 요청을 여러 개 만들지 않는다 (F-11, F-15).
        if (sending || (scopeDialog != null && scopeDialog.isShowing())) return;
        if (newDue == null) { toast(getString(R.string.delay_need_date)); return; }
        if (!newDue.getTime().after(task.dueDate.toDate())) { toast(getString(R.string.delay_need_later)); return; }
        String me = FirestoreRepo.get().currentUid();
        String leaderUid = team.leaderUid == null ? "" : team.leaderUid;
        if ("팀장에게만".equals(scope) && leaderUid.isEmpty()) {
            scopeDialog = new AlertDialog.Builder(this)
                    .setMessage(R.string.delay_no_leader_ask)
                    .setPositiveButton(R.string.delay_btn_to_team, (d, w) -> {
                        scope = "팀 전체";
                        bindScopeChips();
                        send(withReason, scope);
                    })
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
        if (sending) return;
        final int gen = generation;
        DelayRequest req = new DelayRequest();
        req.taskId = taskId;
        req.newDue = new Timestamp(newDue.getTime());
        req.reason = withReason;
        req.scope = toScope;

        setSending(true);
        FirestoreRepo.get().sendDelayRequest(teamId, req, new RepoCallback<Void>() {
            @Override public void onResult(Void unused) {
                if (!alive(gen)) return;
                toast(getString(R.string.delay_sent));
                finish();
            }
            @Override public void onError(Exception e) {
                if (!alive(gen)) return;
                setSending(false);
                toast(Ui.errorText(DelayRequestActivity.this, e));
            }
        });
    }

    private void setSending(boolean sending) {
        this.sending = sending;
        btnSend.setEnabled(!sending);
        btnSendNoReason.setEnabled(!sending);
        btnSend.setText(sending ? R.string.delay_sending : R.string.delay_btn_send);
    }

    /** 당일 시각을 무시하여 홈·문서와 같은 날짜를 표시한다 (F-03, 역할 F-36). */
    private String dday(Timestamp due) {
        long days = Ui.daysUntil(due.toDate());
        if (days > 0) return getString(R.string.delay_dday_format, days);
        if (days == 0) return getString(R.string.delay_dday_today);
        return getString(R.string.delay_dday_over, -days);
    }

    private void showReadError(Exception error) {
        // 조회 실패를 없는 업무로 오인하지 않게 오류와 재시도를 따로 보인다 (F-02, 스펙 3.2).
        showEmpty(R.string.delay_read_error);
        TextView detail = findViewById(R.id.tvDelayErrorDetail);
        detail.setText(Ui.errorText(this, error));
        detail.setVisibility(View.VISIBLE);
        findViewById(R.id.btnRetryDelay).setVisibility(View.VISIBLE);
    }

    private void showEmpty(int msg) {
        findViewById(R.id.tvDelayErrorDetail).setVisibility(View.GONE);
        findViewById(R.id.btnRetryDelay).setVisibility(View.GONE);
        findViewById(R.id.progressDelay).setVisibility(View.GONE);
        findViewById(R.id.scrollDelay).setVisibility(View.GONE);
        findViewById(R.id.llEmptyDelay).setVisibility(View.VISIBLE);
        ((TextView) findViewById(R.id.tvEmptyDelay)).setText(msg);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
