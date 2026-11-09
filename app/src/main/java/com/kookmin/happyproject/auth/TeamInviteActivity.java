package com.kookmin.happyproject.auth;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.kookmin.happyproject.MainActivity;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.Templates;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.List;

/** 팀 만들기 2단계 — 초대 코드를 보여 주고 팀원이 들어오는 것을 확인한다.  담당 : 몸통(박재현) */
public class TeamInviteActivity extends AppCompatActivity {

    public static final String EXTRA_JUST_CREATED = "justCreated";

    private Team team;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_team_invite);
        findViewById(R.id.btnBack).setOnClickListener(v -> goMain());
        findViewById(R.id.btnStart).setOnClickListener(v -> goMain());

        FirestoreRepo.get().loadTeam(CurrentProject.get(this), new RepoCallback<Team>() {
            @Override public void onResult(Team t) {
                // 종료된 화면의 늦은 응답은 버린다 (홈 F-53, S-03).
                if (isFinishing() || isDestroyed()) return;
                team = t;
                bind();
                loadMembers();
            }
            @Override public void onError(Exception e) { if (!isFinishing() && !isDestroyed()) goMain(); }
        });
    }

    private void bind() {
        // 팀을 막 만든 길과 설정에서 다시 들어온 길은 할 말이 다르다
        boolean justCreated = getIntent().getBooleanExtra(EXTRA_JUST_CREATED, false);
        int slots = Templates.count(team.template);
        ((TextView) findViewById(R.id.tvTeamName)).setText(justCreated
                ? getString(R.string.invite_made_title, team.name) : getString(R.string.invite_again_title));
        ((TextView) findViewById(R.id.tvMade)).setText(justCreated
                ? getString(R.string.invite_made_sub, slots) : getString(R.string.invite_again_sub, team.name, slots));
        findViewById(R.id.tvStep).setVisibility(justCreated ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.btnStart)).setText(justCreated ? R.string.invite_btn_start : R.string.invite_back);

        LinearLayout boxCode = findViewById(R.id.boxCode);
        boxCode.removeAllViews();
        for (char ch : team.inviteCode.toCharArray()) boxCode.addView(codeBox(ch));

        findViewById(R.id.btnCopy).setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.invite_clip_label), team.inviteCode));
            Toast.makeText(this, R.string.invite_copied, Toast.LENGTH_SHORT).show();
        });

        // 카톡을 고정하지 않고 공유 창을 띄운다. 설치된 메신저가 무엇이든 보낼 수 있다
        findViewById(R.id.btnShare).setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, getString(R.string.invite_share_text, team.name, team.inviteCode));
            startActivity(Intent.createChooser(send, getString(R.string.invite_share_title)));
        });
    }

    /** 다른 기기에서 참여한 사람이 돌아왔을 때 바로 보이게 한다 */
    @Override
    protected void onResume() {
        super.onResume();
        if (team != null) loadMembers();
    }

    private void loadMembers() {
        FirestoreRepo.get().loadMembers(team.teamId, new RepoCallback<List<Member>>() {
            @Override public void onResult(List<Member> ms) {
                // 종료된 화면의 늦은 응답은 버린다 (홈 F-53, S-03).
                if (isFinishing() || isDestroyed()) return;
                LinearLayout box = findViewById(R.id.boxMembers);
                box.removeAllViews();
                for (Member m : ms) {
                    TextView a = Ui.avatar(TeamInviteActivity.this, m, 40);   // 팀장이면 👑 (v1.5)
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            Ui.dp(TeamInviteActivity.this, 40), Ui.dp(TeamInviteActivity.this, 40));
                    lp.rightMargin = Ui.dp(TeamInviteActivity.this, 8);
                    a.setLayoutParams(lp);
                    box.addView(a);
                }
                ((TextView) findViewById(R.id.tvMemberHint)).setText(ms.size() <= 1
                        ? getString(R.string.invite_alone) : getString(R.string.invite_count, ms.size()));
            }
            @Override public void onError(Exception e) {}
        });
    }

    private TextView codeBox(char ch) {
        TextView t = new TextView(this);
        t.setText(String.valueOf(ch));
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_screen_title));
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(ContextCompat.getColor(this, R.color.ink));
        t.setBackgroundResource(R.drawable.bg_code_box);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 62), 1f);
        lp.rightMargin = Ui.dp(this, 8);
        t.setLayoutParams(lp);
        return t;
    }

    private void goMain() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
    }
}
