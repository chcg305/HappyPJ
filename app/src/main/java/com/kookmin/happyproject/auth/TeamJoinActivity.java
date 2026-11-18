package com.kookmin.happyproject.auth;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.kookmin.happyproject.MainActivity;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.Templates;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.List;

/** S-03 (G03) 초대 코드로 참여 — 여섯 칸을 채우면 어떤 팀인지 먼저 보여 준다.  담당 : 몸통(박재현) */
public class TeamJoinActivity extends AppCompatActivity {

    private static final int LEN = 6;

    private Team found;
    private EditText etCode;
    private final TextView[] boxes = new TextView[LEN];
    private View cardTeam, tvError;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_team_join);

        etCode = findViewById(R.id.etCode);
        cardTeam = findViewById(R.id.cardTeam);
        tvError = findViewById(R.id.tvError);

        LinearLayout box = findViewById(R.id.boxCode);
        for (int i = 0; i < LEN; i++) {
            boxes[i] = codeBox();
            box.addView(boxes[i]);
        }
        draw("");

        // 칸 아무 데나 누르면 숨은 입력칸이 키보드를 띄운다
        box.setOnClickListener(v -> focusInput());
        etCode.setOnClickListener(v -> focusInput());
        etCode.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) { onCode(s.toString().toUpperCase()); }
        });

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnJoinGo).setOnClickListener(v -> join());
        etCode.post(this::focusInput);
    }

    private void focusInput() {
        etCode.requestFocus();
        etCode.setSelection(etCode.getText().length());
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.showSoftInput(etCode, InputMethodManager.SHOW_IMPLICIT);
    }

    private void onCode(String code) {
        draw(code);
        found = null;
        cardTeam.setVisibility(View.GONE);
        tvError.setVisibility(View.GONE);
        if (code.length() < LEN) return;

        FirestoreRepo.get().findTeamByCode(code, new RepoCallback<Team>() {
            @Override public void onResult(Team team) {
                // 종료된 화면의 늦은 응답은 버린다 (홈 F-16, S-03).
                if (isFinishing() || isDestroyed()) return;
                // 기다리는 사이에 글자가 바뀌었으면 늦게 온 답은 버린다
                if (!code.equals(etCode.getText().toString().toUpperCase())) return;
                if (team == null) { tvError.setVisibility(View.VISIBLE); return; }
                found = team;
                showTeam(team);
            }
            @Override public void onError(Exception e) { if (!isFinishing() && !isDestroyed() && code.equals(etCode.getText().toString().toUpperCase())) tvError.setVisibility(View.VISIBLE); }
        });
    }

    private void showTeam(Team team) {
        cardTeam.setVisibility(View.VISIBLE);
        ((TextView) findViewById(R.id.tvTeamName)).setText(team.name);
        String due = team.dueDate == null ? getString(R.string.join_due_unset)
                : DateFormat.format(getString(R.string.date_format_md), team.dueDate.toDate()).toString();
        ((TextView) findViewById(R.id.tvTeamMeta)).setText(getString(R.string.join_meta_format,
                DisplayText.template(this, team.template), due, team.phases.size(), Templates.count(team.template)));

        FirestoreRepo.get().loadMembers(team.teamId, new RepoCallback<List<Member>>() {
            @Override public void onResult(List<Member> ms) {
                // 종료된 화면의 늦은 응답은 버린다 (홈 F-16, S-03).
                if (isFinishing() || isDestroyed()) return;
                if (found != team) return;
                LinearLayout mb = findViewById(R.id.boxMembers);
                mb.removeAllViews();
                for (Member m : ms) mb.addView(avatar(m));
                ((TextView) findViewById(R.id.tvMemberCount)).setText(getString(R.string.join_member_count, ms.size()));
            }
            @Override public void onError(Exception e) {}
        });
    }

    /** 입력한 글자를 칸 여섯 개에 나눠 그린다. 지금 채울 칸은 테두리를 진하게 */
    private void draw(String code) {
        for (int i = 0; i < LEN; i++) {
            boxes[i].setText(i < code.length() ? String.valueOf(code.charAt(i)) : "");
            boolean here = i == Math.min(code.length(), LEN - 1) && code.length() < LEN;
            boxes[i].setBackgroundResource(here ? R.drawable.bg_code_box_on : R.drawable.bg_code_box);
        }
    }

    private void join() {
        if (found == null) { Toast.makeText(this, R.string.join_check_code, Toast.LENGTH_SHORT).show(); return; }
        FirestoreRepo.get().joinTeam(found.inviteCode, new RepoCallback<Team>() {
            @Override public void onResult(Team team) {
                // 종료된 화면의 늦은 응답은 버린다 (홈 F-16, S-03).
                if (isFinishing() || isDestroyed()) return;
                CurrentProject.set(TeamJoinActivity.this, team.teamId);
                Intent i = new Intent(TeamJoinActivity.this, MainActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
            }
            @Override public void onError(Exception e) {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(TeamJoinActivity.this, Ui.errorText(TeamJoinActivity.this, e), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private TextView codeBox() {
        TextView t = new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_screen_title));
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(ContextCompat.getColor(this, R.color.ink));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 62), 1f);
        lp.rightMargin = Ui.dp(this, 8);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView avatar(Member m) {
        TextView t = Ui.avatar(this, m, 34);   // 팀장이면 👑 (v1.5)
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34));
        lp.rightMargin = Ui.dp(this, 6);
        t.setLayoutParams(lp);
        return t;
    }
}
