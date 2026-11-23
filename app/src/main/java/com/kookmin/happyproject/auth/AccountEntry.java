package com.kookmin.happyproject.auth;

import android.app.Dialog;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.RepoException;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.settings.AccountDeleteFlow;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * 화면에 들어올 때 계정을 확인한다. 앱을 새로 켰을 때는 서버 확인이 끝난 뒤에 내용을 보여 주고,
 * 이미 화면이 떠 있는 상태로 돌아온 경우에는 가리지 않고 뒤에서(10분에 한 번) 확인한다.
 * 돌아올 때마다 화면을 가리고 서버를 기다리면 느린 연결에서 매번 빈 화면이 보이고, 오프라인에서는 저장된 내용도 볼 수 없다.
 * 다른 기기에서 탈퇴한 계정의 읽기 · 쓰기는 서버 규칙이 막으므로, 여기는 그 사실을 화면에 반영하는 자리다.
 */
public final class AccountEntry {
    // 이번 실행(프로세스)에서 첫 진입 확인을 마친 계정. 시스템이 프로세스를 되살려 탭 · 마이페이지가 복원된 경우에도
    // 첫 화면은 확인 뒤에 보여 주려고, "화면이 떠 있다"만으로는 건너뛰지 않는다.
    private static String enteredUid = "";
    private final AppCompatActivity activity;
    private int generation;
    private ProgressBar progress;
    private AlertDialog error;
    // 확인이 끝날 때까지 가려 둔 창. 다시 확인해도 같은 창을 두 번 담지 않는다.
    private final List<Dialog> hiddenDialogs = new ArrayList<>();

    public AccountEntry(AppCompatActivity activity) { this.activity = activity; }

    /**
     * @param contentShown 이미 내용이 보이는 화면으로 돌아온 경우 true. 가리지 않고 ready(null) 을 바로 부른다.
     * @param ready 내 프로젝트 목록. 확인하지 못하고 넘어간 경우(이미 떠 있던 화면, 연결 없음)는 null 이다.
     */
    public void check(boolean contentShown, java.util.function.Consumer<List<Team>> ready) {
        int attempt = ++generation;
        FirestoreRepo repo = FirestoreRepo.get();
        String uid = repo.currentUid();
        if (uid.isEmpty()) { login(""); return; }
        if (AccountDeleteFlow.awaitingAuthDelete(activity, uid)) { login(uid); return; }
        if (contentShown && uid.equals(enteredUid)) {
            ready.accept(null);
            if (!repo.accountCheckedRecently()) verifyBehind(attempt, uid);
            return;
        }
        FrameLayout host = activity.findViewById(android.R.id.content);
        View screen = host.getChildAt(0);
        if (screen != null) screen.setVisibility(View.INVISIBLE);
        hideDialogs();
        progress = new ProgressBar(activity);
        progress.setContentDescription(activity.getString(R.string.account_processing));
        host.addView(progress, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        repo.loadMyTeams(new RepoCallback<List<Team>>() {
            @Override public void onResult(List<Team> teams) {
                if (!current(attempt)) return;
                removeProgress();
                if (!uid.equals(repo.currentUid())) { login(""); return; }
                if (screen != null) screen.setVisibility(View.VISIBLE);
                showDialogs();
                enteredUid = uid;
                // 연결이 없어 기기에 남은 정보로 받은 목록은 빠진 프로젝트가 있을 수 있다. 그 목록으로 "프로젝트가 없다"고
                // 단정하면 고른 프로젝트가 지워지므로, 서버에서 확인된 목록일 때만 넘긴다.
                ready.accept(repo.myTeamsConfirmed() ? teams : null);
            }

            @Override public void onError(Exception e) {
                if (!current(attempt)) return;
                removeProgress();
                if (!uid.equals(repo.currentUid())) { login(""); return; }
                if (e instanceof RepoException && ((RepoException) e).messageRes == R.string.account_delete_resume) {
                    login(uid); return;
                }
                // 연결이 없을 뿐이면 막지 않는다. 각 화면이 저장된 내용과 연결 안내를 보여 준다.
                if (e instanceof RepoException && ((RepoException) e).messageRes == R.string.account_network_error) {
                    enteredUid = uid;
                    if (screen != null) screen.setVisibility(View.VISIBLE);
                    showDialogs();
                    ready.accept(null);
                    return;
                }
                error = new AlertDialog.Builder(activity).setMessage(Ui.errorText(activity, e))
                        .setPositiveButton(R.string.account_retry, (d, which) -> check(false, ready))
                        .setNegativeButton(R.string.login_btn_login, (d, which) -> {
                            if (uid.equals(repo.currentUid())) repo.signOut();
                            login("");
                        }).setOnCancelListener(d -> activity.finish()).show();
            }
        });
    }

    /** 화면은 그대로 두고 서버에 계정을 다시 묻는다. 탈퇴를 마친 계정으로 확인될 때만 로그인으로 보낸다 */
    private void verifyBehind(int attempt, String uid) {
        FirestoreRepo repo = FirestoreRepo.get();
        repo.refreshAccount(new RepoCallback<com.kookmin.happyproject.model.User>() {
            @Override public void onResult(com.kookmin.happyproject.model.User user) { }

            @Override public void onError(Exception e) {
                if (!current(attempt)) return;
                if (!uid.equals(repo.currentUid())) { login(""); return; }
                if (e instanceof RepoException && ((RepoException) e).messageRes == R.string.account_delete_resume) login(uid);
            }
        });
    }

    public void stop() {
        generation++;
        removeProgress();
        if (error != null) { error.dismiss(); error = null; }
    }

    private boolean current(int attempt) {
        return generation == attempt && !activity.isFinishing() && !activity.isDestroyed();
    }

    // 복원된 마이페이지 같은 DialogFragment는 Activity 본문과 다른 창이라 본문만 숨기면 그대로 보인다.
    // 서버 확인 전에 예전 계정 정보가 보이지 않도록 창도 같이 가렸다가, 확인이 끝나면 다시 보여 준다.
    private void hideDialogs() {
        for (Fragment f : activity.getSupportFragmentManager().getFragments()) {
            if (!(f instanceof DialogFragment)) continue;
            Dialog d = ((DialogFragment) f).getDialog();
            // 확인 중에 앱을 나갔다 오면 DialogFragment.onStart가 창을 다시 띄우므로, 목록에 있어도 매번 가린다.
            if (d != null && d.isShowing()) {
                d.hide();
                if (!hiddenDialogs.contains(d)) hiddenDialogs.add(d);
            }
        }
    }

    private void showDialogs() {
        for (Dialog d : hiddenDialogs) d.show();
        hiddenDialogs.clear();
    }

    private void removeProgress() {
        if (progress != null && progress.getParent() instanceof FrameLayout)
            ((FrameLayout) progress.getParent()).removeView(progress);
        progress = null;
    }

    private void login(String resumeUid) {
        enteredUid = "";
        Intent intent = new Intent(activity, LoginActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        intent.putExtra(LoginActivity.EXTRA_RESUME_UID, resumeUid);
        activity.startActivity(intent);
        activity.finish();
    }
}
