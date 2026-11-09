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
import java.util.List;
import java.util.Map;

/** S-16 알림함 (F-30 ~ F-41). 모든 프로젝트의 소식을 모아 보여 준다. */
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
        uid = FirestoreRepo.get().currentUid();
        show(true, false, false);
        FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
            @Override public void onResult(List<Team> teams) {
                if (!alive(gen)) return;
                Map<String, Team> byId = new HashMap<>();
                for (Team t : teams) byId.put(t.teamId, t);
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
        if (ids.isEmpty()) { bind(teams, members, notices); return; }
        int[] remaining = {ids.size()};
        for (String id : ids) {
            FirestoreRepo.get().loadMembers(id, new RepoCallback<List<Member>>() {
                @Override public void onResult(List<Member> list) {
                    if (!alive(gen)) return;
                    Map<String, Member> byUid = new HashMap<>();
                    for (Member m : list) byUid.put(m.uid, m);
                    members.put(id, byUid);
                    if (--remaining[0] == 0) bind(teams, members, notices);
                }
                @Override public void onError(Exception e) { fail(gen, e); }
            });
        }
    }

    /** F-32: 오늘 / 이전으로 나누고 섹션 안에서는 새것부터. 비는 섹션은 제목도 숨긴다 */
    private void bind(Map<String, Team> teams, Map<String, Map<String, Member>> members, List<Notice> notices) {
        List<NoticeAdapter.Row> today = new ArrayList<>(), before = new ArrayList<>();
        for (Notice n : notices) {
            NoticeAdapter.Row row = new NoticeAdapter.Row(null, n);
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
        show(false, false, notices.isEmpty());
    }

    private void toast(Exception e) {
        Toast.makeText(this, Ui.errorText(this, e), Toast.LENGTH_SHORT).show();
    }

    private void markRead(NoticeAdapter.Row row, Runnable then) {
        if (row.notice.readBy.contains(uid)) { if (then != null) then.run(); return; }
        FirestoreRepo.get().markNoticeRead(row.notice.teamId, row.notice.noticeId, new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                if (isFinishing() || isDestroyed()) return;
                if (!row.notice.readBy.contains(uid)) row.notice.readBy.add(uid);
                if (adapter != null) adapter.notifyItemChanged(rows.indexOf(row));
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
                row.acked = true;
                markRead(row, () -> { if (adapter != null) adapter.notifyItemChanged(rows.indexOf(row)); });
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

    /** F-40: 안 읽은 것을 모두 읽음으로. 하나라도 실패하면 토스트 */
    private void readAll() {
        List<NoticeAdapter.Row> unread = new ArrayList<>();
        for (NoticeAdapter.Row r : rows) if (r.notice != null && !r.notice.readBy.contains(uid)) unread.add(r);
        if (unread.isEmpty()) return;
        int[] remaining = {unread.size()};
        boolean[] failed = {false};
        for (NoticeAdapter.Row r : unread) {
            FirestoreRepo.get().markNoticeRead(r.notice.teamId, r.notice.noticeId, new RepoCallback<Void>() {
                @Override public void onResult(Void v) {
                    if (isFinishing() || isDestroyed()) return;
                    if (!r.notice.readBy.contains(uid)) r.notice.readBy.add(uid);
                    if (--remaining[0] == 0 && adapter != null) adapter.notifyDataSetChanged();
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
