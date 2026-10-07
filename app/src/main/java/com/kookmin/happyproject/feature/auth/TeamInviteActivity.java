package com.kookmin.happyproject.feature.auth;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.util.TypedValue;
import android.view.Gravity;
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

/** 팀 만들기 2단계 — 초대 코드를 보여 주고 팀원이 들어오는 것을 확인한다 */
public class TeamInviteActivity extends AppCompatActivity {

    private Team team;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_team_invite);

        team = Repos.team(this).team(Session.teamId(this));
        if (team == null) { goMain(); return; }

        // 팀을 막 만든 길과 홈에서 다시 들어온 길은 할 말이 다르다
        boolean justCreated = getIntent().getBooleanExtra("justCreated", false);
        ((TextView) findViewById(R.id.tvTeamName)).setText(
                justCreated ? team.name + " 팀이 만들어졌어요" : "함께할 사람을 불러요");
        ((TextView) findViewById(R.id.tvMade)).setText(justCreated
                ? "제출 칸 " + Templates.slotCount(team.template) + "개가 자동으로 생겼어요"
                : team.name + "  ·  제출 칸 " + Templates.slotCount(team.template) + "개");
        findViewById(R.id.tvStep).setVisibility(justCreated ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.btnStart)).setText(justCreated ? "시작하기" : "돌아가기");

        LinearLayout boxCode = findViewById(R.id.boxCode);
        for (char ch : team.inviteCode.toCharArray()) boxCode.addView(codeBox(ch));

        findViewById(R.id.btnCopy).setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("초대 코드", team.inviteCode));
            Toast.makeText(this, "코드를 복사했어요", Toast.LENGTH_SHORT).show();
        });

        // 카톡을 고정하지 않고 공유 창을 띄운다. 설치된 메신저가 무엇이든 보낼 수 있다
        findViewById(R.id.btnShare).setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT,
                    "해피프로젝트 '" + team.name + "' 팀 초대 코드는 " + team.inviteCode + " 예요");
            startActivity(Intent.createChooser(send, "초대 코드 보내기"));
        });

        findViewById(R.id.btnBack).setOnClickListener(v -> goMain());
        findViewById(R.id.btnStart).setOnClickListener(v -> goMain());
    }

    /** 다른 기기에서 참여한 사람이 돌아왔을 때 바로 보이게 한다 */
    @Override
    protected void onResume() {
        super.onResume();
        if (team == null) return;
        List<Member> ms = Repos.team(this).members(team.teamId);
        LinearLayout box = findViewById(R.id.boxMembers);
        box.removeAllViews();
        for (Member m : ms) box.addView(avatar(m));
        TextView hint = findViewById(R.id.tvMemberHint);
        hint.setText(ms.size() <= 1
                ? "아직 나 혼자예요. 코드를 보내면 여기에 바로 나타나요"
                : "모두 " + ms.size() + "명이 참여했어요");
    }

    private TextView codeBox(char ch) {
        TextView t = new TextView(this);
        t.setText(String.valueOf(ch));
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(ContextCompat.getColor(this, R.color.ink));
        t.setBackgroundResource(R.drawable.bg_code_box);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(62), 1f);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    /** 이름 첫 글자를 색 동그라미에 담는다 (목업의 멤버 표시) */
    private TextView avatar(Member m) {
        TextView t = new TextView(this);
        t.setText(m.name == null || m.name.isEmpty() ? "?" : m.name.substring(0, 1));
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(Color.WHITE);

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        int color;
        try { color = Color.parseColor(m.color); }
        catch (Exception e) { color = ContextCompat.getColor(this, R.color.primary); }
        bg.setColor(color);
        t.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void goMain() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
    }
}
