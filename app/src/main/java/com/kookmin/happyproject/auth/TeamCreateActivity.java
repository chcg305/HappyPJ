package com.kookmin.happyproject.auth;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.Templates;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.Calendar;
import java.util.List;

/** S-02 (G02) 팀 만들기 — 템플릿을 고르면 업무와 제출 칸이 함께 생긴다.  담당 : 몸통(박재현) */
public class TeamCreateActivity extends AppCompatActivity {

    private static final String STATE_PICKED = "createPicked";
    private static final String STATE_DUE = "createDue";
    private static final String[] TEMPLATES = {Templates.MID, Templates.FINAL, Templates.CUSTOM};

    private View[] cards;
    private ImageView[] radios;
    private LinearLayout boxPhases;
    private TextView tvSlotInfo, tvDueLabel;
    private EditText etDue;
    private int picked = 0;
    private Timestamp due;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_team_create);

        cards = new View[]{findViewById(R.id.cardMid), findViewById(R.id.cardFinal), findViewById(R.id.cardCustom)};
        radios = new ImageView[]{findViewById(R.id.radioMid), findViewById(R.id.radioFinal), findViewById(R.id.radioCustom)};
        boxPhases = findViewById(R.id.boxPhases);
        tvSlotInfo = findViewById(R.id.tvSlotInfo);
        tvDueLabel = findViewById(R.id.tvDueLabel);
        etDue = findViewById(R.id.etDue);

        for (int i = 0; i < cards.length; i++) {
            final int idx = i;
            cards[i].setOnClickListener(v -> pick(idx));
        }
        // 회전 뒤 표시된 템플릿·마감과 실제 생성값이 달라지지 않게 복원한다 (홈 F-15, S-02).
        if (b != null) {
            picked = b.getInt(STATE_PICKED, 0);
            if (b.containsKey(STATE_DUE)) due = new Timestamp(new java.util.Date(b.getLong(STATE_DUE)));
        }
        pick(picked);
        etDue.setSaveEnabled(false);
        renderDue();

        // 날짜를 글자로 받으면 형식이 제각각이라 달력에서 고르게 한다
        etDue.setFocusable(false);
        etDue.setOnClickListener(v -> pickDate());

        findViewById(R.id.btnMake).setOnClickListener(v -> make());
        findViewById(R.id.btnBack).setOnClickListener(v -> back());
        findViewById(R.id.btnGoJoin).setOnClickListener(v ->
                startActivity(new Intent(this, TeamJoinActivity.class)));
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(STATE_PICKED, picked);
        if (due != null) outState.putLong(STATE_DUE, due.toDate().getTime());
        super.onSaveInstanceState(outState);
    }

    private void renderDue() {
        etDue.setText(due == null ? "" : Ui.formatKo(getString(R.string.date_format_md_e), due.toDate()));
    }

    /** 프로젝트가 하나도 없는 사람에게는 돌아갈 홈이 없다. 그때는 로그인 화면으로 돌린다 */
    private void back() {
        FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
            @Override public void onResult(List<Team> teams) {
                // 사라진 화면의 응답으로 로그아웃하거나 이동하지 않는다 (홈 F-15, S-02).
                if (isFinishing() || isDestroyed()) return;
                if (teams.isEmpty()) {
                    FirestoreRepo.get().signOut();
                    Intent i = new Intent(TeamCreateActivity.this, LoginActivity.class);
                    i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                } else {
                    finish();
                }
            }
            @Override public void onError(Exception e) { if (!isFinishing() && !isDestroyed()) finish(); }
        });
    }

    private void pick(int idx) {
        picked = idx;
        for (int i = 0; i < cards.length; i++) {
            cards[i].setSelected(i == idx);
            radios[i].setImageResource(i == idx ? R.drawable.ic_radio_on : R.drawable.ic_radio_off);
        }
        String template = TEMPLATES[idx];
        boxPhases.removeAllViews();
        for (String phase : Templates.phases(template)) boxPhases.addView(chip(phase));

        tvSlotInfo.setText(Templates.CUSTOM.equals(template)
                ? getString(R.string.create_slot_info_custom)
                : getString(R.string.create_slot_info_format, Templates.count(template)));
        if (Templates.FINAL.equals(template)) tvDueLabel.setText(R.string.create_due_final);
        else if (Templates.CUSTOM.equals(template)) tvDueLabel.setText(R.string.create_due_custom);
        else tvDueLabel.setText(R.string.create_tv_due_label);
    }

    private void pickDate() {
        Calendar c = Calendar.getInstance();
        if (due == null) c.add(Calendar.DAY_OF_MONTH, 14);
        else c.setTime(due.toDate());
        new DatePickerDialog(this, (view, y, m, d) -> {
            Calendar picked = Calendar.getInstance();
            picked.set(y, m, d, 23, 59, 0);
            due = new Timestamp(picked.getTime());
            renderDue();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private TextView chip(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_caption));
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(ContextCompat.getColor(this, R.color.sub));
        t.setGravity(Gravity.CENTER);
        t.setBackgroundResource(R.drawable.bg_phase_chip);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 6);
        t.setLayoutParams(lp);
        return t;
    }

    private void make() {
        String name = ((EditText) findViewById(R.id.etTeamName)).getText().toString().trim();
        if (name.isEmpty()) { Toast.makeText(this, R.string.create_need_name, Toast.LENGTH_SHORT).show(); return; }

        View btn = findViewById(R.id.btnMake);
        btn.setEnabled(false);
        FirestoreRepo.get().createTeam(name, TEMPLATES[picked], due, new RepoCallback<Team>() {
            @Override public void onResult(Team team) {
                if (isFinishing() || isDestroyed()) return;
                CurrentProject.set(TeamCreateActivity.this, team.teamId);
                Intent i = new Intent(TeamCreateActivity.this, TeamInviteActivity.class);
                i.putExtra(TeamInviteActivity.EXTRA_JUST_CREATED, true);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
            }
            @Override public void onError(Exception e) {
                if (isFinishing() || isDestroyed()) return;
                btn.setEnabled(true);
                Toast.makeText(TeamCreateActivity.this, Ui.errorText(TeamCreateActivity.this, e), Toast.LENGTH_SHORT).show();
            }
        });
    }
}
