package com.kookmin.happyproject.home;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Slot;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** S-17 프로젝트 설정 (F-50 ~ F-57). Intent 에는 teamId 만 넘긴다. */
public class ProjectSettingsActivity extends AppCompatActivity {

    private static final String EXTRA_TEAM_ID = "teamId";

    public static Intent intent(Context c, String teamId) {
        return new Intent(c, ProjectSettingsActivity.class).putExtra(EXTRA_TEAM_ID, teamId);
    }

    private int generation;
    private String teamId = "";
    private Team team;
    private List<Member> members = new ArrayList<>();
    private int slotCount;
    // 나가기(혼자면 프로젝트 삭제)가 도는 동안 다시 누르지 못하게 한다
    private boolean leaving;
    // 화면이 보이는 동안에만 확인 창 · 안내를 띄운다. 멈춘 뒤 늦게 온 응답이 창을 띄우면 돌아왔을 때 뜬금없는 창이 남는다
    private boolean visible;
    private AlertDialog leaveDialog;
    private View progress, error, content;
    private TextView errorText;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_project_settings);
        teamId = getIntent().getStringExtra(EXTRA_TEAM_ID);
        if (teamId == null) teamId = "";
        progress = findViewById(R.id.progressSettings);
        error = findViewById(R.id.llSettingsError);
        content = findViewById(R.id.svSettings);
        errorText = findViewById(R.id.tvSettingsError);
        findViewById(R.id.btnSettingsBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRetrySettings).setOnClickListener(v -> load());
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        load();
    }

    @Override protected void onStop() {
        visible = false;
        if (leaveDialog != null && leaveDialog.isShowing()) leaveDialog.dismiss();
        leaveDialog = null;
        generation++;
        super.onStop();
    }

    private boolean alive(int gen) {
        return !isFinishing() && !isDestroyed() && gen == generation;
    }

    private void show(boolean loading, boolean failed) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        error.setVisibility(failed ? View.VISIBLE : View.GONE);
        content.setVisibility(!loading && !failed ? View.VISIBLE : View.GONE);
    }

    private void fail(int gen, Exception e) {
        if (!alive(gen)) return;
        generation++;     // 나머지 응답이 오류 화면을 덮지 못하게 한다 (F-57)
        errorText.setText(Ui.errorText(this, e));
        show(false, true);
    }

    /** F-50: 팀 · 팀원 · 제출 칸을 모두 읽은 뒤에 화면을 채운다 */
    private void load() {
        final int gen = ++generation;
        show(true, false);
        int[] remaining = {3};
        Runnable done = () -> { if (--remaining[0] == 0) bind(); };
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override public void onResult(Team t) { if (!alive(gen)) return; team = t; done.run(); }
            @Override public void onError(Exception e) { fail(gen, e); }
        });
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override public void onResult(List<Member> list) { if (!alive(gen)) return; members = list; done.run(); }
            @Override public void onError(Exception e) { fail(gen, e); }
        });
        FirestoreRepo.get().loadSlots(teamId, new RepoCallback<List<Slot>>() {
            @Override public void onResult(List<Slot> list) { if (!alive(gen)) return; slotCount = list.size(); done.run(); }
            @Override public void onError(Exception e) { fail(gen, e); }
        });
    }

    private void bind() {
        ((TextView) findViewById(R.id.tvSettingsName)).setText(team.name);

        // F-51: 고치는 메서드가 계약에 없어 1차에서는 보기만 한다
        ((TextView) findViewById(R.id.tvInfoName)).setText(team.name);
        TextView due = findViewById(R.id.tvInfoDue);
        due.setText(team.dueDate == null ? getString(R.string.settings_info_due_unset)
                : getString(R.string.settings_info_due,
                        Ui.formatKo(this, getString(R.string.date_format_md_e), team.dueDate.toDate()),
                        ProjectDisplay.dday(this, team.dueDate)));
        ((TextView) findViewById(R.id.tvInfoTemplate)).setText(
                getString(R.string.settings_info_template, DisplayText.template(this, team.template), slotCount));

        bindMembers();

        TextView invite = findViewById(R.id.btnSettingsInvite);
        invite.setText(getString(R.string.settings_invite, team.inviteCode));
        invite.setOnClickListener(v -> share());       // F-53

        SwitchCompat notice = findViewById(R.id.swNotice);
        notice.setOnCheckedChangeListener(null);
        notice.setChecked(HomePrefs.noticeOn(this, teamId));
        notice.setOnCheckedChangeListener((b, on) -> HomePrefs.setNoticeOn(this, teamId, on));   // F-54

        bindDone();
        findViewById(R.id.llSettingsLeave).setOnClickListener(v -> confirmLeave());
        show(false, false);
    }

    /** F-52: 팀장 → 나 → 나머지(이름 가나다순) */
    private void bindMembers() {
        String me = FirestoreRepo.get().currentUid();
        List<Member> sorted = new ArrayList<>(members);
        Collator names = Collator.getInstance(Locale.KOREAN);
        sorted.sort((a, b) -> {
            int ra = a.uid.equals(team.leaderUid) ? 0 : a.uid.equals(me) ? 1 : 2;
            int rb = b.uid.equals(team.leaderUid) ? 0 : b.uid.equals(me) ? 1 : 2;
            return ra != rb ? Integer.compare(ra, rb) : names.compare(a.name, b.name);
        });
        ((TextView) findViewById(R.id.tvMembersTitle)).setText(getString(R.string.settings_members, sorted.size()));
        LinearLayout list = findViewById(R.id.llSettingsMembers);
        list.removeAllViews();
        for (Member m : sorted) {
            View row = LayoutInflater.from(this).inflate(R.layout.item_settings_member, list, false);
            Ui.bindAvatar(row.findViewById(R.id.tvAvatar), m);   // 팀장이면 👑 (v1.5)
            String name = m.uid.equals(me) ? m.name + " " + getString(R.string.settings_me) : m.name;
            ((TextView) row.findViewById(R.id.tvName)).setText(name);
            row.findViewById(R.id.tvLeaderTag).setVisibility(m.uid.equals(team.leaderUid) ? View.VISIBLE : View.GONE);
            ((TextView) row.findViewById(R.id.tvRoleName)).setText(m.roleName == null ? "" : m.roleName);
            list.addView(row);
        }
    }

    /** F-55: 완료 표시는 내 기기에만 저장되어 팀원의 홈은 바뀌지 않는다 */
    private void bindDone() {
        TextView title = findViewById(R.id.tvDoneTitle);
        title.setText(HomePrefs.isDone(this, teamId) ? R.string.settings_done_undo : R.string.settings_done_mark);
        findViewById(R.id.llSettingsDone).setOnClickListener(v -> {
            HomePrefs.setDone(this, teamId, !HomePrefs.isDone(this, teamId));
            bindDone();
        });
    }

    private void share() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.invite_clip_label), team.inviteCode));
        Toast.makeText(this, R.string.home_invite_copied, Toast.LENGTH_SHORT).show();
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, getString(R.string.invite_share_text, team.name, team.inviteCode));
        startActivity(Intent.createChooser(send, getString(R.string.invite_share_title)));
    }

    /** F-56: 확인 뒤 leaveTeam. 성공하면 이 팀의 홈 설정을 지우고, 보던 프로젝트였으면 비운 뒤 홈으로 돌아간다 */
    private void confirmLeave() {
        if (leaving) return;
        // 혼자 남은 프로젝트면 나가는 순간 프로젝트가 지워지므로 그 사실을 먼저 알린다 (11/24). 목록이 낡았으면 저장소가 다시 가려 준다
        if (members != null && members.size() == 1) { confirmLeaveLast(); return; }
        leaveDialog = new AlertDialog.Builder(this)
                .setMessage(R.string.settings_leave_dialog)
                .setPositiveButton(R.string.settings_leave_confirm, (d, w) -> leave(false))
                .setNegativeButton(R.string.settings_leave_cancel, null)
                .show();
    }

    private void confirmLeaveLast() {
        if (leaveDialog != null && leaveDialog.isShowing()) leaveDialog.dismiss();
        leaveDialog = new AlertDialog.Builder(this)
                .setMessage(ProjectDelete.leaveLastMessage(this, team.name))
                .setPositiveButton(R.string.settings_leave_last_confirm, (d, w) -> leave(true))
                .setNegativeButton(R.string.settings_leave_cancel, null)
                .show();
    }

    private void leave(boolean deleteIfLast) {
        if (leaving) return;
        leaving = true;
        RepoCallback<Void> cb = new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                leaving = false;
                // 화면이 이미 닫혔어도 이 기기에 남은 값(홈 설정 · 대화 방 기억 · 보는 중)은 치운다
                ProjectDelete.forget(getApplicationContext(), teamId, "");
                if (isFinishing() || isDestroyed()) return;
                finish();
            }
            @Override public void onError(Exception e) {
                leaving = false;
                if (isFinishing() || isDestroyed() || !visible) return;
                // 그사이 혼자 남았으면 지워진다는 것을 알리는 창으로 다시 묻는다
                if (!deleteIfLast && ProjectDelete.isLastMember(e)) { confirmLeaveLast(); return; }
                Toast.makeText(ProjectSettingsActivity.this, Ui.errorText(ProjectSettingsActivity.this, e),
                        Toast.LENGTH_SHORT).show();
            }
        };
        if (deleteIfLast) FirestoreRepo.get().leaveOrDeleteLast(teamId, cb);
        else FirestoreRepo.get().leaveTeam(teamId, cb);
    }
}
