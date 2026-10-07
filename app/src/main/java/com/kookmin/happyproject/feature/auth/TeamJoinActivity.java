package com.kookmin.happyproject.feature.auth;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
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
import com.kookmin.happyproject.core.data.Repos;
import com.kookmin.happyproject.core.data.Templates;
import com.kookmin.happyproject.core.data.Session;
import com.kookmin.happyproject.core.model.Member;
import com.kookmin.happyproject.core.model.Team;

import java.util.List;

/** G03 초대 코드로 참여 — 여섯 칸을 채우면 어떤 팀인지 바로 보여 준다 */
public class TeamJoinActivity extends AppCompatActivity {

    private static final int LEN = 6;

    private Team found;
    private EditText etCode;
    private TextView[] boxes = new TextView[LEN];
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
        if (code.length() < LEN) {
            found = null;
            cardTeam.setVisibility(View.GONE);
            tvError.setVisibility(View.GONE);
            return;
        }

        found = Repos.team(this).byCode(code);
        if (found == null) {
            cardTeam.setVisibility(View.GONE);
            tvError.setVisibility(View.VISIBLE);
            return;
        }

        tvError.setVisibility(View.GONE);
        cardTeam.setVisibility(View.VISIBLE);
        ((TextView) findViewById(R.id.tvTeamName)).setText(found.name);
        ((TextView) findViewById(R.id.tvTeamMeta)).setText(
                found.template + " " + (found.dueDate == null || found.dueDate.isEmpty() ? "마감 미정" : found.dueDate)
                        + "  ·  단계 " + Templates.phases(found.template).length + "개"
                        + "  ·  제출 칸 " + Templates.slotCount(found.template) + "개");

        List<Member> ms = Repos.team(this).members(found.teamId);
        LinearLayout mb = findViewById(R.id.boxMembers);
        mb.removeAllViews();
        for (Member m : ms) mb.addView(avatar(m));
        ((TextView) findViewById(R.id.tvMemberCount))
                .setText("이미 " + ms.size() + "명이 참여했어요");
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
        if (found == null) { Toast.makeText(this, "코드를 확인해 주세요", Toast.LENGTH_SHORT).show(); return; }
        
        long uid = Session.uid(this);
        Repos.team(this).join(found.teamId, uid, "팀원");
        Session.setTeamId(this, found.teamId);

        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
    }

    private TextView codeBox() {
        TextView t = new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(ContextCompat.getColor(this, R.color.ink));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(62), 1f);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView avatar(Member m) {
        TextView t = new TextView(this);
        t.setText(m.name == null || m.name.isEmpty() ? "?" : m.name.substring(0, 1));
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(Color.WHITE);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        int color;
        try { color = Color.parseColor(m.color); }
        catch (Exception e) { color = ContextCompat.getColor(this, R.color.primary); }
        bg.setColor(color);
        t.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lp.rightMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
}
