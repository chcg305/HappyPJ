package com.kookmin.happyproject;

import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.kookmin.happyproject.auth.AccountEntry;
import com.kookmin.happyproject.auth.LoginActivity;
import com.kookmin.happyproject.chat.ChatFragment;
import com.kookmin.happyproject.chat.ChatPrefs;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.doc.DocFragment;
import com.kookmin.happyproject.doc.ShareReceiveActivity;
import com.kookmin.happyproject.home.HomeFragment;
import com.kookmin.happyproject.home.ProjectMenuDialog;
import com.kookmin.happyproject.home.TopActions;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.role.RoleFragment;
import com.kookmin.happyproject.schedule.ScheduleFragment;

import java.util.List;

/** 몸통 — 하단 탭 다섯 개.  담당 : 박재현 */
public class MainActivity extends AppCompatActivity {

    private final AccountEntry accountEntry = new AccountEntry(this);
    private BottomNavigationView bottomNav;
    private OnBackPressedCallback backToHome;
    // 상태 저장 뒤에 도착한 화면 전환. 버리면 탭이 빈 채로 남으므로 화면이 다시 보일 때 붙인다
    private Fragment pending;
    private boolean restoringNavigation;
    private boolean pendingOpenDoc;
    private com.kookmin.happyproject.data.Subscription projectWatch, selectionWatch;
    private boolean watching;
    private int watchGeneration;
    private String watchedProject = "", watchedLeader = "";
    private androidx.appcompat.app.AlertDialog deletedDialog;
    private boolean pendingDeletedNotice;

    @Override protected void onStart() {
        super.onStart();
        if (bottomNav == null) return;
        // 탭이 이미 떠 있으면(다른 화면에서 돌아왔거나 앱을 잠깐 나갔다 온 경우) 가리지 않고 뒤에서 확인한다
        boolean contentShown = getSupportFragmentManager().findFragmentById(R.id.fragmentContainer) != null;
        accountEntry.check(contentShown, teams -> {
            watching = true;
            selectionWatch = CurrentProject.watch(this, this::watchCurrentProject);
            watchCurrentProject();
            if (getSupportFragmentManager().findFragmentById(R.id.fragmentContainer) == null)
                pickProjectThenShowHome(teams);
            showPendingNavigation();
            topActions.refreshBadge();
        });
    }

    @Override protected void onStop() {
        accountEntry.stop();
        watching = false;
        watchGeneration++;
        if (projectWatch != null) { projectWatch.remove(); projectWatch = null; }
        if (selectionWatch != null) { selectionWatch.remove(); selectionWatch = null; }
        watchedProject = "";
        if (deletedDialog != null) { deletedDialog.dismiss(); deletedDialog = null; }
        super.onStop();
    }

    private void watchCurrentProject() {
        String id = CurrentProject.get(this);
        if (!watching || id.equals(watchedProject)) return;
        int gen = ++watchGeneration;
        if (projectWatch != null) { projectWatch.remove(); projectWatch = null; }
        watchedProject = id;
        watchedLeader = "";
        if (id.isEmpty()) return;
        projectWatch = FirestoreRepo.get().listenTeam(id, new RepoCallback<Team>() {
            @Override public void onResult(Team team) {
                if (!watching || gen != watchGeneration || !id.equals(CurrentProject.get(MainActivity.this))) return;
                if (team != null) { watchedLeader = team.leaderUid; return; }
                boolean own = FirestoreRepo.get().currentUid().equals(watchedLeader)
                        || com.kookmin.happyproject.home.ProjectDelete.isDeleting(id);
                if (com.kookmin.happyproject.home.ProjectDelete.isDeleting(id)) return;
                // 다른 기기에서 팀장 본인이 지운 경우도 홈으로 옮기되 안내만 생략한다.
                watchGeneration++;
                if (projectWatch != null) { projectWatch.remove(); projectWatch = null; }
                pendingDeletedNotice = !own;
                // 목록 읽기가 실패해도 지워진 프로젝트 화면에 머물지 않는다.
                com.kookmin.happyproject.home.ProjectDelete.forget(MainActivity.this, id, "");
                showDeletedHome();
                FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
                    @Override public void onResult(List<Team> teams) {
                        if (isFinishing() || isDestroyed()) return;
                        if (CurrentProject.get(MainActivity.this).isEmpty() && !teams.isEmpty())
                            CurrentProject.set(MainActivity.this, teams.get(0).teamId);
                        if (watching && bottomNav.getSelectedItemId() == R.id.nav_home) showFragment(new HomeFragment());
                    }
                    @Override public void onError(Exception e) { /* 홈의 다시 시도로 목록을 회복한다. */ }
                });
            }
            @Override public void onError(Exception e) { /* 연결 실패만으로 삭제 안내를 띄우지 않는다. */ }
        });
    }

    private void showDeletedHome() {
        if (!watching || getSupportFragmentManager().isStateSaved()) return;
        if (bottomNav.getSelectedItemId() == R.id.nav_home) showFragment(new HomeFragment());
        else bottomNav.setSelectedItemId(R.id.nav_home);
        if (pendingDeletedNotice && deletedDialog == null) {
            pendingDeletedNotice = false;
            deletedDialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setMessage(R.string.project_deleted_by_leader)
                    .setPositiveButton(android.R.string.ok, null).create();
            deletedDialog.setOnDismissListener(d -> deletedDialog = null);
            deletedDialog.show();
        }
    }
    // 다섯 탭 오른쪽 위의 설정 · 알림. 알림함 결과를 받을 자리를 화면이 시작되기 전에 등록해야 해서 필드에서 만든다
    private final TopActions topActions = new TopActions(this, this::openChatTab);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 앱 실행 → 로그인한 적 있나? (마스터 5.2)
        if (FirestoreRepo.get().currentUid().isEmpty()) {
            go(LoginActivity.class);
            return;
        }

        // 자식 화면이 나중에 등록한 뒤로 가기를 먼저 받도록 몸통을 먼저 등록한다.
        backToHome = new OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() {
                bottomNav.setSelectedItemId(R.id.nav_home);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backToHome);
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
                    @Override public void onFragmentViewCreated(@NonNull FragmentManager fm,
                            @NonNull Fragment fragment, @NonNull View view, @Nullable Bundle state) {
                        bindProjectMenu(view);
                        // 대화 · 할당 · 문서 맨 위 이름 줄에도 오늘 서버 사용량(추정)을 작게 보인다 (data/Usage)
                        if (fragment instanceof ChatFragment || fragment instanceof RoleFragment || fragment instanceof DocFragment)
                            bindUsageBadge(view);
                        topActions.bind(view);
                    }
                    @Override public void onFragmentViewDestroyed(@NonNull FragmentManager fm, @NonNull Fragment fragment) {
                        topActions.unbind(fragment.getView());
                    }
                }, true);

        setContentView(R.layout.activity_main);
        bottomNav = findViewById(R.id.bottomNav);
        pendingOpenDoc = savedInstanceState != null && savedInstanceState.getBoolean("pendingOpenDoc");
        readRequestedTab(getIntent());
        bottomNav.setOnItemSelectedListener(item -> {
            // 선택 복원은 FragmentManager가 복원한 화면을 새 인스턴스로 덮으면 안 된다.
            if (restoringNavigation) return true;
            Fragment fragment = fragmentForTab(item.getItemId());
            if (fragment == null) return false;
            backToHome.setEnabled(item.getItemId() != R.id.nav_home);
            showFragment(fragment);
            return true;
        });
        getSupportFragmentManager().setFragmentResultListener(ProjectMenuDialog.REQUEST_CHANGED,
                this, (key, result) -> showFragment(fragmentForTab(bottomNav.getSelectedItemId())));

        // onStart에서 서버 계정을 확인한 뒤 복원된 탭이나 첫 프로젝트를 표시한다.
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readRequestedTab(intent);
    }

    private void readRequestedTab(Intent intent) {
        if (intent == null) return;
        try {
            if (ShareReceiveActivity.TAB_DOC.equals(intent.getStringExtra(ShareReceiveActivity.EXTRA_OPEN_TAB)))
                pendingOpenDoc = true;
            // 회전하거나 다시 돌아왔을 때 이미 처리한 요청으로 탭을 되돌리지 않는다.
            intent.removeExtra(ShareReceiveActivity.EXTRA_OPEN_TAB);
        } catch (RuntimeException ignored) {
            // 외부에서 넘긴 잘못된 extras는 기존 탭 선택을 유지한다.
        }
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean("pendingOpenDoc", pendingOpenDoc);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull Bundle state) {
        restoringNavigation = true;
        try {
            super.onRestoreInstanceState(state);
        } finally {
            restoringNavigation = false;
        }
    }

    private Fragment fragmentForTab(int id) {
        if (id == R.id.nav_home) return new HomeFragment();
        if (id == R.id.nav_chat) return new ChatFragment();
        if (id == R.id.nav_role) return new RoleFragment();
        if (id == R.id.nav_doc) return new DocFragment();
        if (id == R.id.nav_schedule) return new ScheduleFragment();
        return null;
    }

    private void bindProjectMenu(View view) {
        TextView name = view.findViewById(R.id.tvProjectName);
        if (name == null) return;
        // setText로 팀 이름이 바뀌어도 화살표는 남는다 (F-45).
        name.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_caret_down, 0);
        name.setCompoundDrawablePadding(getResources().getDimensionPixelSize(R.dimen.card_gap));
        View row = (View) name.getParent();
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        row.setFocusable(true);
        row.setContentDescription(getString(R.string.home_switch_project));
        row.setOnClickListener(v -> {
            FragmentManager fm = getSupportFragmentManager();
            if (fm.isStateSaved() || fm.findFragmentByTag(ProjectMenuDialog.TAG) != null) return;
            // 빠르게 두 번 눌러도 메뉴가 겹치지 않도록 즉시 등록한다.
            new ProjectMenuDialog().showNow(fm, ProjectMenuDialog.TAG);
        });
    }

    /**
     * 이름 줄(점 + 프로젝트 이름 ▾) 끝에 작은 원형 배터리와 퍼센트를 붙인다. 홈 카드와 같은 값이다 (home/UsageRingView).
     * 값은 data/Usage 가 몇 분씩 모아 두므로 탭을 바꿀 때마다 서버를 읽지 않는다.
     */
    private void bindUsageBadge(View view) {
        TextView name = view.findViewById(R.id.tvProjectName);
        if (name == null || !(name.getParent() instanceof android.widget.LinearLayout)) return;
        android.widget.LinearLayout row = (android.widget.LinearLayout) name.getParent();
        String teamId = CurrentProject.get(this);
        if (teamId.isEmpty() || row.findViewWithTag("usageRing") != null) return;
        int gap = getResources().getDimensionPixelSize(R.dimen.card_gap);
        com.kookmin.happyproject.home.UsageRingView ring = new com.kookmin.happyproject.home.UsageRingView(this);
        ring.setTag("usageRing");
        ring.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = com.kookmin.happyproject.ui.Ui.dp(this, 16);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(size, size);
        lp.setMarginStart(gap * 2);
        TextView pct = new TextView(this);
        pct.setTextAppearance(R.style.Text_Caption);
        pct.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.sub));
        android.widget.LinearLayout.LayoutParams tp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        tp.setMarginStart(gap / 2);
        ring.setVisibility(View.GONE);
        pct.setVisibility(View.GONE);
        row.addView(ring, lp);
        row.addView(pct, tp);
        FirestoreRepo.get().loadTeamUsage(teamId, new RepoCallback<Integer>() {
            @Override public void onResult(Integer ops) {
                if (isFinishing() || isDestroyed()) return;
                int percent = (int) Math.round(100.0 * (ops == null ? 0 : ops) / com.kookmin.happyproject.data.Limits.of(null).teamDailyOps);
                ring.setPercent(percent);
                pct.setText(percent >= 100 ? getString(R.string.tab_usage_full) : getString(R.string.tab_usage_format, percent));
                row.setContentDescription(getString(R.string.home_switch_project) + ", "
                        + getString(R.string.home_usage_desc, percent, com.kookmin.happyproject.data.QuotaReset.resetAtText(MainActivity.this)));
                ring.setVisibility(View.VISIBLE);
                pct.setVisibility(View.VISIBLE);
            }
            @Override public void onError(Exception e) { }
        });
    }

    /**
     * 알림함의 [대화로] 에서 돌아왔다 (홈 F-38). 알림함이 그 소식의 팀을 이미 "보는 중"으로 바꿔 두었다.
     * 종이 다섯 탭에 있으니 대화 탭에서 다른 프로젝트의 소식을 열 수도 있다. 그때는 탭이 이미 골라져 있어
     * 다시 골라도 아무 일이 없으므로 대화 화면을 새 프로젝트로 갈아 끼운다.
     */
    private void openChatTab() {
        if (bottomNav == null) return;
        // 시스템 소식은 전체 방에만 있다. 마지막에 다른 방을 보고 있었어도 전체 방을 열게 한다 (대화 F-69, 11/16)
        ChatPrefs.openMainRoomNext(this, CurrentProject.get(this));
        if (bottomNav.getSelectedItemId() == R.id.nav_chat) showFragment(new ChatFragment());
        else bottomNav.setSelectedItemId(R.id.nav_chat);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 알림함에서 읽고 돌아오면 종의 숫자가 줄어 있어야 한다. 로그인 화면으로 넘기는 중이면 탭이 없다
        if (watching) topActions.refreshBadge();
    }

    /** 나간 팀이나 다른 계정의 팀이 남아 있으면 내 목록의 첫 팀으로 맞춘다. */
    private void pickProjectThenShowHome(List<Team> teams) {
        // 목록을 확인하지 못했으면(연결 없음) 고른 프로젝트를 건드리지 않는다. 빈 목록으로 오해해 선택을 지우면 안 된다
        if (teams != null) {
            String current = CurrentProject.get(this);
            boolean stillMine = false;
            for (Team team : teams) if (team.teamId.equals(current)) stillMine = true;
            if (!stillMine) CurrentProject.set(this, teams.isEmpty() ? "" : teams.get(0).teamId);
        }
        showFragment(fragmentForTab(bottomNav.getSelectedItemId()));
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        if (watching) showPendingNavigation();
    }

    private void showPendingNavigation() {
        if (getSupportFragmentManager().isStateSaved()) return;
        // 화면 상태 복원이 끝난 뒤 선택해야 첫 실행과 기존 Activity 재사용 모두 같은 탭이 열린다.
        if (bottomNav != null && pendingOpenDoc) {
            pendingOpenDoc = false;
            if (bottomNav.getSelectedItemId() == R.id.nav_doc) showFragment(new DocFragment());
            else bottomNav.setSelectedItemId(R.id.nav_doc);
        }
        if (bottomNav != null) backToHome.setEnabled(bottomNav.getSelectedItemId() != R.id.nav_home);
        if (pending != null) showFragment(pending);
        if (pendingDeletedNotice) showDeletedHome();
    }

    private void go(Class<?> screen) {
        Intent i = new Intent(this, screen);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private void showFragment(Fragment fragment) {
        FragmentManager fm = getSupportFragmentManager();
        if (isFinishing() || isDestroyed() || fragment == null) return;
        // 저장소 콜백은 나중에 오므로 그사이 상태가 저장됐을 수 있다. 그때 commit 하면 예외가 나니 미뤘다가 onPostResume 에서 붙인다
        if (fm.isStateSaved()) { pending = fragment; return; }
        pending = null;
        fm.beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }
}
