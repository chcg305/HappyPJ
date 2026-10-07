package com.kookmin.happyproject.feature.auth;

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

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.core.data.Repos;
import com.kookmin.happyproject.core.data.Templates;
import com.kookmin.happyproject.core.data.Session;
import com.kookmin.happyproject.core.model.Team;

/** G02 팀 만들기 — 로그인 직후 가장 먼저 뜨는 화면. 템플릿을 고르면 업무와 제출 칸이 자동 생성된다 */
public class TeamCreateActivity extends AppCompatActivity {

    private static final String[] TEMPLATES = {"중간발표", "최종발표", "직접 만들기"};

    private View[] cards;
    private ImageView[] radios;
    private LinearLayout boxPhases;
    private TextView tvSlotInfo, tvDueLabel;
    private int picked = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_team_create);

        cards = new View[]{findViewById(R.id.cardMid), findViewById(R.id.cardFinal),
                findViewById(R.id.cardCustom)};
        radios = new ImageView[]{findViewById(R.id.radioMid), findViewById(R.id.radioFinal),
                findViewById(R.id.radioCustom)};
        boxPhases = findViewById(R.id.boxPhases);
        tvSlotInfo = findViewById(R.id.tvSlotInfo);
        tvDueLabel = findViewById(R.id.tvDueLabel);

        for (int i = 0; i < cards.length; i++) {
            final int idx = i;
            cards[i].setOnClickListener(v -> pick(idx));
        }
        pick(0);

        findViewById(R.id.btnMake).setOnClickListener(v -> make());

        // 이 화면이 로그인 바로 다음이므로 뒤로 가기는 로그인으로 돌린다
        findViewById(R.id.btnBack).setOnClickListener(v -> {
            Session.logout(this);
            Intent i = new Intent(this, LoginActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
        });

        findViewById(R.id.btnGoJoin).setOnClickListener(v ->
                startActivity(new Intent(this, TeamJoinActivity.class)));
    }

    /** 고른 템플릿에 따라 라디오와 '이렇게 만들어져요' 미리보기를 함께 바꾼다 */
    private void pick(int idx) {
        picked = idx;
        for (int i = 0; i < cards.length; i++) {
            cards[i].setSelected(i == idx);
            radios[i].setImageResource(i == idx ? R.drawable.ic_radio_on : R.drawable.ic_radio_off);
        }

        String template = TEMPLATES[idx];
        boxPhases.removeAllViews();
        for (String phase : Templates.phases(template)) boxPhases.addView(chip(phase));

        int slots = Templates.slotCount(template);
        tvSlotInfo.setText("직접 만들기".equals(template)
                ? "칸 1개로 시작하고 필요한 만큼 늘려요"
                : "제출 칸 " + slots + "개가 자동으로 만들어져요");
        if ("최종발표".equals(template)) tvDueLabel.setText("최종발표 마감");
        else if ("직접 만들기".equals(template)) tvDueLabel.setText("마감");
        else tvDueLabel.setText("중간발표 마감");
    }

    private TextView chip(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(ContextCompat.getColor(this, R.color.sub));
        t.setGravity(Gravity.CENTER);
        t.setBackgroundResource(R.drawable.bg_phase_chip);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void make() {
        String name = ((EditText) findViewById(R.id.etTeamName)).getText().toString().trim();
        String due = ((EditText) findViewById(R.id.etDue)).getText().toString().trim();
        if (name.isEmpty()) { Toast.makeText(this, "팀 이름을 입력해 주세요", Toast.LENGTH_SHORT).show(); return; }

        String template = TEMPLATES[picked];
        
        long teamId = Repos.team(this).create(name, Session.uid(this), due, template);
        Session.setTeamId(this, teamId);

        Intent i = new Intent(this, TeamInviteActivity.class);
        i.putExtra("justCreated", true);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
    }
}
