package com.kookmin.happyproject.home;

import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.FragmentManager;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Notice;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.settings.SettingsSheet;

import java.util.List;

/**
 * 다섯 탭 오른쪽 위의 설정 · 알림 (view_top_actions) 에 동작을 붙인다 (11/16 스프린트 리뷰).
 * 예전에는 홈만 종을 갖고 HomeFragment 가 누름 · 배지 · 알림함 결과를 맡았다. 종이 다섯 탭으로 늘면서
 * 탭마다 같은 코드를 두지 않으려고 몸통(MainActivity)이 쓰는 이 한곳으로 옮겼다.
 * 알림을 끈 팀(HomePrefs)을 세지 않는 규칙이 홈 것이라 home 패키지에 둔다.
 */
public final class TopActions {

    private final AppCompatActivity activity;
    private final ActivityResultLauncher<Intent> noticeLauncher;
    // 지금 화면에 붙어 있는 종의 배지. 탭이 바뀌면 새 탭의 것으로 바뀐다
    private TextView badge;
    private int generation;
    // 탭을 바꿀 때 새 응답이 오기 전까지 배지가 사라졌다 나타나지 않도록 마지막으로 센 값을 들고 있는다. 아직 모르면 -1
    private int lastUnread = -1;

    /** 화면이 시작되기 전에(필드 초기화나 onCreate) 만들어야 한다 — 알림함 결과를 받을 자리를 그때만 등록할 수 있다 */
    public TopActions(AppCompatActivity activity, Runnable openChat) {
        this.activity = activity;
        // [대화로] 로 돌아오면 알림함이 그 팀을 이미 "보는 중"으로 바꿔 두었으므로 대화 탭만 열면 된다 (홈 F-38)
        noticeLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    Intent data = result.getData();
                    if (data == null || !data.getBooleanExtra(NoticeActivity.RESULT_OPEN_CHAT, false)) return;
                    openChat.run();
                });
    }

    /** 탭 화면이 만들어질 때마다 부른다. 묶음이 없는 화면(하위 화면 · 다이얼로그)은 그냥 지나간다 */
    public void bind(View fragmentView) {
        View bell = fragmentView.findViewById(R.id.flBell);
        View settings = fragmentView.findViewById(R.id.flSettings);
        if (bell == null || settings == null) return;
        badge = fragmentView.findViewById(R.id.tvBellBadge);
        bell.setOnClickListener(v -> noticeLauncher.launch(new Intent(activity, NoticeActivity.class)));
        settings.setOnClickListener(v -> {
            FragmentManager fm = activity.getSupportFragmentManager();
            // 빠르게 두 번 눌러도 시트가 겹치지 않게 한다 (프로젝트 ▾ 메뉴와 같은 방식)
            if (fm.isStateSaved() || fm.findFragmentByTag(SettingsSheet.TAG) != null) return;
            new SettingsSheet().showNow(fm, SettingsSheet.TAG);
        });
        if (lastUnread >= 0) paint(lastUnread);
        refreshBadge();
    }

    /** 탭 화면이 사라질 때 부른다. 이미 새 탭의 배지로 바뀌었으면 건드리지 않는다 */
    public void unbind(View fragmentView) {
        if (fragmentView != null && badge != null && fragmentView.findViewById(R.id.tvBellBadge) == badge) badge = null;
    }

    /**
     * 홈 F-23: 안 읽은 소식 수를 종 배지에 보여 준다. 탭을 열 때와 다른 화면(알림함 등)에서 돌아올 때 다시 센다.
     * 실패해도 탭 화면을 막지 않으려고 조용히 둔다.
     */
    public void refreshBadge() {
        final int gen = ++generation;
        final String uid = FirestoreRepo.get().currentUid();
        if (uid.isEmpty()) return;
        // 내 팀 목록을 읽은 뒤에야 저장소가 내 teamIds 를 알아 소식을 모을 수 있다
        FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
            @Override public void onResult(List<Team> teams) {
                if (stale(gen, uid)) return;
                FirestoreRepo.get().loadMyNotices(new RepoCallback<List<Notice>>() {
                    @Override public void onResult(List<Notice> notices) {
                        if (stale(gen, uid)) return;
                        int unread = 0;
                        for (Notice n : notices) {
                            if (!n.readBy.contains(uid) && HomePrefs.noticeOn(activity, n.teamId)) unread++;
                        }
                        lastUnread = unread;
                        paint(unread);
                    }
                    @Override public void onError(Exception e) { }
                });
            }
            @Override public void onError(Exception e) { }
        });
    }

    // 더 새로운 요청이 나갔거나, 화면이 닫혔거나, 그사이 계정이 바뀌었으면 늦게 온 응답을 버린다
    private boolean stale(int gen, String uid) {
        return gen != generation || activity.isFinishing() || activity.isDestroyed()
                || !uid.equals(FirestoreRepo.get().currentUid());
    }

    private void paint(int unread) {
        if (badge == null) return;
        badge.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
        badge.setText(unread > 9 ? activity.getString(R.string.notice_badge_many) : String.valueOf(unread));
        // 숫자 배지는 화면 낭독기가 따로 읽지 않는다. 대신 종을 읽을 때 안 읽은 수를 함께 알려 준다
        ((View) badge.getParent()).setContentDescription(unread > 0
                ? activity.getString(R.string.notice_bell_desc_unread, unread)
                : activity.getString(R.string.notice_bell_desc));
    }
}
