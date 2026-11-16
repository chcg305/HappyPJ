package com.kookmin.happyproject.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Notice;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * S-16 알림함 (F-30 ~ F-41). 내 모든 프로젝트의 소식을 읽어 두고, 위쪽 세그로 [이 프로젝트 | 전체] 를 골라 본다 (11/16).
 * 기본은 지금 보는 프로젝트. 종의 숫자는 전체 기준이라, 다른 프로젝트에만 안 읽은 것이 있을 때 놓치지 않게 칸마다 안 읽은 수를 붙인다.
 */
public class NoticeActivity extends AppCompatActivity {

    /** 홈이 이 결과를 받으면 대화 탭을 연다 (F-38) */
    public static final String RESULT_OPEN_CHAT = "openChat";

    private int generation;
    private View progress, error, rv;
    private TextView errorText, empty;
    private RecyclerView list;
    private NoticeAdapter adapter;
    private List<NoticeAdapter.Row> rows = new ArrayList<>();
    private String uid = "";

    private static final String STATE_SCOPE_ALL = "scopeAll";
    private View seg;
    private TextView segProject, segAll, subtitle;
    // 마지막으로 읽은 것 — 범위를 바꿀 때 다시 읽지 않고 이것으로 목록만 새로 짠다
    private List<Notice> notices = new ArrayList<>();
    private Map<String, Team> teams = new HashMap<>();
    private Map<String, Map<String, Member>> members = new HashMap<>();
    // "이 프로젝트"가 가리키는 팀. 화면을 연 때의 보는 중 프로젝트로 고정한다(내 팀이 아니면 "" — 세그를 숨기고 전체만)
    private String scopeTeamId = "";
    private boolean scopeAll;
    // [괜찮아요] 를 누른 요청(teamId/refId). 줄을 새로 만들어도 "확인했어요"가 되돌아가지 않게 줄 밖에 둔다
    private final Set<String> acked = new HashSet<>();
    // 이 화면에서 읽음 처리가 끝난 소식(teamId/noticeId). 다시 읽는 중에 끝난 읽음은 그 전에 받아 둔 목록에 없어서, 목록을 바꿔 끼울 때 덧입힌다
    private final Set<String> readHere = new HashSet<>();

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notice);
        progress = findViewById(R.id.progressNotice);
        error = findViewById(R.id.llNoticeError);
        errorText = findViewById(R.id.tvNoticeError);
        empty = findViewById(R.id.tvNoticeEmpty);
        list = findViewById(R.id.rvNotices);
        rv = list;
        list.setLayoutManager(new LinearLayoutManager(this));
        findViewById(R.id.btnNoticeBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnReadAll).setOnClickListener(v -> readAll());
        findViewById(R.id.btnRetryNotice).setOnClickListener(v -> load());
        seg = findViewById(R.id.llNoticeSeg);
        segProject = findViewById(R.id.tvSegProject);
        segAll = findViewById(R.id.tvSegAll);
        subtitle = findViewById(R.id.tvNoticeSubtitle);
        segProject.setOnClickListener(v -> pickScope(false));
        segAll.setOnClickListener(v -> pickScope(true));
        // 화면이 다시 만들어져도(회전 · 화면 모드 바꾸기) 고른 범위를 지킨다
        scopeAll = savedInstanceState != null && savedInstanceState.getBoolean(STATE_SCOPE_ALL, false);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_SCOPE_ALL, scopeAll);
    }

    @Override protected void onResume() {
        super.onResume();
        load();
    }

    @Override protected void onStop() {
        generation++;
        super.onStop();
    }

    private boolean alive(int gen) {
        return !isFinishing() && !isDestroyed() && gen == generation;
    }

    private void show(boolean loading, boolean failed, boolean isEmpty) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        error.setVisibility(failed ? View.VISIBLE : View.GONE);
        empty.setVisibility(!loading && !failed && isEmpty ? View.VISIBLE : View.GONE);
        rv.setVisibility(!loading && !failed && !isEmpty ? View.VISIBLE : View.GONE);
    }

    private void fail(int gen, Exception e) {
        if (!alive(gen)) return;
        generation++;     // 나머지 응답이 오류 화면을 덮지 못하게 한다
        errorText.setText(Ui.errorText(this, e));
        show(false, true, false);
    }

    /** F-30: 내 팀 이름과 소식을 읽고, 소식이 나온 팀마다 팀원을 한 번만 읽는다 (F-33a) */
    private void load() {
        final int gen = ++generation;
        String currentUid = FirestoreRepo.get().currentUid();
        if (!uid.equals(currentUid)) { readHere.clear(); acked.clear(); }
        uid = currentUid;
        show(true, false, false);
        FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
            @Override public void onResult(List<Team> teams) {
                if (!alive(gen)) return;
                Map<String, Team> byId = new HashMap<>();
                for (Team t : teams) byId.put(t.teamId, t);
                // 나갔거나 지워진 프로젝트가 "보는 중"으로 남아 있으면 이 프로젝트 칸을 만들지 않는다
                String current = CurrentProject.get(NoticeActivity.this);
                scopeTeamId = byId.containsKey(current) ? current : "";
                FirestoreRepo.get().loadMyNotices(new RepoCallback<List<Notice>>() {
                    @Override public void onResult(List<Notice> all) {
                        if (!alive(gen)) return;
                        // F-31: 알림을 끈 팀의 소식은 목록에서 뺀다
                        List<Notice> notices = new ArrayList<>();
                        for (Notice n : all) if (HomePrefs.noticeOn(NoticeActivity.this, n.teamId)) notices.add(n);
                        loadMembers(gen, byId, notices);
                    }
                    @Override public void onError(Exception e) { fail(gen, e); }
                });
            }
            @Override public void onError(Exception e) { fail(gen, e); }
        });
    }

    private void loadMembers(int gen, Map<String, Team> teams, List<Notice> notices) {
        Map<String, Map<String, Member>> members = new HashMap<>();
        List<String> ids = new ArrayList<>();
        for (Notice n : notices) if (!ids.contains(n.teamId)) ids.add(n.teamId);
        if (ids.isEmpty()) { loaded(teams, members, notices); return; }
        int[] remaining = {ids.size()};
        for (String id : ids) {
            FirestoreRepo.get().loadMembers(id, new RepoCallback<List<Member>>() {
                @Override public void onResult(List<Member> list) {
                    if (!alive(gen)) return;
                    Map<String, Member> byUid = new HashMap<>();
                    for (Member m : list) byUid.put(m.uid, m);
                    members.put(id, byUid);
                    if (--remaining[0] == 0) loaded(teams, members, notices);
                }
                @Override public void onError(Exception e) { fail(gen, e); }
            });
        }
    }

    private void loaded(Map<String, Team> teams, Map<String, Map<String, Member>> members, List<Notice> notices) {
        this.teams = teams;
        this.members = members;
        this.notices = notices;
        for (Notice n : notices) {
            if (readHere.contains(n.teamId + "/" + n.noticeId) && !n.readBy.contains(uid)) n.readBy.add(uid);
        }
        bind();
    }

    private void pickScope(boolean all) {
        if (scopeAll == all) return;
        scopeAll = all;
        // 읽는 중이거나 오류 화면이면 고른 것만 적어 둔다. 읽기가 끝나면 그 범위로 그린다
        if (progress.getVisibility() == View.VISIBLE || error.getVisibility() == View.VISIBLE) { paintScope(); return; }
        bind();
    }

    private boolean showsAll() {
        return scopeAll || scopeTeamId.isEmpty();
    }

    /** 세그의 고른 칸 · 칸마다 안 읽은 수 · 부제. 읽음 처리가 끝날 때마다 다시 부른다 */
    private void paintScope() {
        seg.setVisibility(scopeTeamId.isEmpty() ? View.GONE : View.VISIBLE);
        boolean all = showsAll();
        segProject.setSelected(!all);
        segAll.setSelected(all);
        int unreadAll = 0, unreadProject = 0;
        for (Notice n : notices) {
            if (n.readBy.contains(uid)) continue;
            unreadAll++;
            if (n.teamId.equals(scopeTeamId)) unreadProject++;
        }
        segProject.setText(segLabel(R.string.notice_seg_project, unreadProject));
        segAll.setText(segLabel(R.string.notice_seg_all, unreadAll));
        Team team = teams.get(scopeTeamId);
        subtitle.setText(all || team == null ? getString(R.string.notice_subtitle)
                : getString(R.string.notice_subtitle_project, team.name));
        empty.setText(all ? R.string.notice_empty : R.string.notice_empty_project);
    }

    private String segLabel(int labelRes, int unread) {
        String label = getString(labelRes);
        return unread == 0 ? label : getString(R.string.notice_seg_unread, label, unread);
    }

    /** F-32: 오늘 / 이전으로 나누고 섹션 안에서는 새것부터. 비는 섹션은 제목도 숨긴다. 고른 범위의 소식만 줄로 만든다 */
    private void bind() {
        boolean all = showsAll();
        List<NoticeAdapter.Row> today = new ArrayList<>(), before = new ArrayList<>();
        for (Notice n : notices) {
            if (!all && !n.teamId.equals(scopeTeamId)) continue;
            NoticeAdapter.Row row = new NoticeAdapter.Row(null, n);
            row.acked = acked.contains(ackKey(n));
            Team t = teams.get(n.teamId);
            row.teamName = t == null ? "" : t.name;
            Map<String, Member> m = members.get(n.teamId);
            row.sender = m == null || n.senderUid.isEmpty() ? null : m.get(n.senderUid);
            boolean isToday = n.createdAt != null && Ui.daysUntil(n.createdAt.toDate()) == 0;
            (isToday ? today : before).add(row);
        }
        rows = new ArrayList<>();
        if (!today.isEmpty()) {
            rows.add(new NoticeAdapter.Row(getString(R.string.notice_section_today), null));
            rows.addAll(today);
        }
        if (!before.isEmpty()) {
            rows.add(new NoticeAdapter.Row(getString(R.string.notice_section_before), null));
            rows.addAll(before);
        }
        adapter = new NoticeAdapter(rows, uid, new NoticeAdapter.Actions() {
            @Override public void open(NoticeAdapter.Row row) { markRead(row, null); }
            @Override public void ack(NoticeAdapter.Row row) { acknowledge(row); }
            @Override public void toChat(NoticeAdapter.Row row) { goToChat(row); }
        });
        list.setAdapter(adapter);
        paintScope();
        show(false, false, today.isEmpty() && before.isEmpty());
    }

    private static String ackKey(Notice n) {
        return n.teamId + "/" + n.refId;
    }

    /**
     * 읽음 응답이 왔을 때 지금 들고 있는 소식과 지금 보이는 줄에 반영한다.
     * 응답을 기다리는 사이 범위를 바꾸면 줄이 새로 만들어지고, 다시 읽었으면 소식 객체도 새것이다 — 그래서 teamId + noticeId 로 찾는다.
     */
    private void applyRead(String teamId, String noticeId) {
        readHere.add(teamId + "/" + noticeId);
        for (Notice n : notices) {
            if (n.teamId.equals(teamId) && n.noticeId.equals(noticeId) && !n.readBy.contains(uid)) n.readBy.add(uid);
        }
        repaintRow(teamId, noticeId);
        paintScope();
    }

    private void repaintRow(String teamId, String noticeId) {
        if (adapter == null) return;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).is(teamId, noticeId)) adapter.notifyItemChanged(i);
        }
    }

    private void toast(Exception e) {
        Toast.makeText(this, Ui.errorText(this, e), Toast.LENGTH_SHORT).show();
    }

    private void markRead(NoticeAdapter.Row row, Runnable then) {
        if (row.notice.readBy.contains(uid)) { if (then != null) then.run(); return; }
        final String teamId = row.notice.teamId, noticeId = row.notice.noticeId;
        FirestoreRepo.get().markNoticeRead(teamId, noticeId, new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                if (isFinishing() || isDestroyed()) return;
                if (!row.notice.readBy.contains(uid)) row.notice.readBy.add(uid);
                applyRead(teamId, noticeId);
                if (then != null) then.run();
            }
            @Override public void onError(Exception e) { if (!isFinishing()) toast(e); }
        });
    }

    /** F-37: 확인을 서버에 남기고, 성공하면 읽음 처리와 버튼 문구를 바꾼다. 실패하면 버튼은 그대로 */
    private void acknowledge(NoticeAdapter.Row row) {
        FirestoreRepo.get().ackDelayRequest(row.notice.teamId, row.notice.refId, new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                if (isFinishing() || isDestroyed()) return;
                acked.add(ackKey(row.notice));
                // 누른 줄이 아니라 지금 보이는 줄을 고친다 (그사이 범위를 바꿨을 수 있다)
                for (NoticeAdapter.Row r : rows) {
                    if (r.is(row.notice.teamId, row.notice.noticeId)) r.acked = true;
                }
                markRead(row, () -> repaintRow(row.notice.teamId, row.notice.noticeId));
            }
            @Override public void onError(Exception e) { if (!isFinishing()) toast(e); }
        });
    }

    /** F-38: 읽음 처리하고 그 팀을 "보는 중"으로 바꾼 뒤 홈에 대화 탭을 열라고 알린다 */
    private void goToChat(NoticeAdapter.Row row) {
        markRead(row, () -> {
            CurrentProject.set(this, row.notice.teamId);
            setResult(RESULT_OK, new Intent().putExtra(RESULT_OPEN_CHAT, true));
            finish();
        });
    }

    /** F-40: 지금 보이는 범위의 안 읽은 것을 모두 읽음으로. 하나라도 실패하면 토스트 (성공한 것은 그대로 반영한다) */
    private void readAll() {
        List<NoticeAdapter.Row> unread = new ArrayList<>();
        for (NoticeAdapter.Row r : rows) if (r.notice != null && !r.notice.readBy.contains(uid)) unread.add(r);
        if (unread.isEmpty()) return;
        boolean[] failed = {false};
        for (NoticeAdapter.Row r : unread) {
            final String teamId = r.notice.teamId, noticeId = r.notice.noticeId;
            FirestoreRepo.get().markNoticeRead(teamId, noticeId, new RepoCallback<Void>() {
                @Override public void onResult(Void v) {
                    if (isFinishing() || isDestroyed()) return;
                    if (!r.notice.readBy.contains(uid)) r.notice.readBy.add(uid);
                    // 예전에는 전부 끝나야 한 번에 그렸다 — 한 건이 실패하면 성공한 것도 화면에 안 보였다
                    applyRead(teamId, noticeId);
                }
                @Override public void onError(Exception e) {
                    if (isFinishing() || failed[0]) return;
                    failed[0] = true;
                    toast(e);
                }
            });
        }
    }
}
