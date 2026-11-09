package com.kookmin.happyproject.role;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.StringRes;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * S-08 나누기 세그.  담당 : 아이게림
 * 주인 없는 업무 [가져가기] · 내 업무 [놓기] · 완료 체크 · [업무 생성하기] (S-08b 시트).
 * 끌기(F-07, F-08)는 2차라 만들지 않는다.
 */
class SplitTabView implements RoleFragment.Tab {

    private final Fragment fragment;
    private final View root;

    private final NestedScrollView svSplit;
    private final ProgressBar progress;
    private final View llError;
    private final TextView tvError;
    private final Button btnRetry;

    private final TextView tvUnassignedHeader, tvUnassignedEmpty, tvMineHeader, tvMineEmpty;
    private final RecyclerView rvUnassigned, rvMine;
    private final UnassignedTaskAdapter unassignedAdapter;
    private final MyTaskAdapter mineAdapter;

    private String teamId = "";
    // 이 화면에서 방금 만든 주인 없는 업무. 세그나 탭을 떠나면 이 객체가 새로 만들어져 저절로 지워진다 (F-05, Q-11)
    private String newTaskId = "";
    // 처음 한 번만 ProgressBar 를 보인다. 다시 읽을 때마다 목록이 깜빡이지 않게
    private boolean loadedOnce;

    SplitTabView(Fragment fragment, ViewGroup parent) {
        this.fragment = fragment;
        Context c = parent.getContext();
        root = LayoutInflater.from(c).inflate(R.layout.view_role_split, parent, false);
        parent.addView(root);

        svSplit = root.findViewById(R.id.svSplit);
        progress = root.findViewById(R.id.progressSplit);
        llError = root.findViewById(R.id.llErrorSplit);
        tvError = root.findViewById(R.id.tvErrorSplit);
        btnRetry = root.findViewById(R.id.btnRetrySplit);

        tvUnassignedHeader = root.findViewById(R.id.tvUnassignedHeader);
        tvUnassignedEmpty = root.findViewById(R.id.tvUnassignedEmpty);
        tvMineHeader = root.findViewById(R.id.tvMineHeader);
        tvMineEmpty = root.findViewById(R.id.tvMineEmpty);
        rvUnassigned = root.findViewById(R.id.rvUnassigned);
        rvMine = root.findViewById(R.id.rvMine);

        unassignedAdapter = new UnassignedTaskAdapter(this::take);
        mineAdapter = new MyTaskAdapter(new MyTaskAdapter.Listener() {
            @Override public void onToggleDone(Task task) { toggleDone(task); }
            @Override public void onRelease(Task task)    { release(task); }
        });
        // 두 목록은 바깥 NestedScrollView 하나가 스크롤한다. 목록이 세로 끌기를 먼저 가져가면 화면이 안 움직여서 막는다
        rvUnassigned.setLayoutManager(noScrollLayout(c));
        rvUnassigned.setNestedScrollingEnabled(false);
        rvUnassigned.setAdapter(unassignedAdapter);
        rvMine.setLayoutManager(noScrollLayout(c));
        rvMine.setNestedScrollingEnabled(false);
        rvMine.setAdapter(mineAdapter);

        btnRetry.setOnClickListener(v -> load());
        root.findViewById(R.id.btnCreateTask).setOnClickListener(v -> openCreateSheet());   // F-12
    }

    private static LinearLayoutManager noScrollLayout(Context c) {
        return new LinearLayoutManager(c) {
            @Override
            public boolean canScrollVertically() {
                return false;
            }
        };
    }

    /** 세그를 열 때 · 탭으로 돌아올 때 · 바꾼 뒤 다시 읽는다 (E-8) */
    @Override
    public void load() {
        if (!fragment.isAdded()) return;
        teamId = CurrentProject.get(fragment.requireContext());
        if (teamId.isEmpty()) {          // E-19 — 저장소를 부르지 않는다
            showError(R.string.role_no_project, false);
            return;
        }
        if (!loadedOnce) showLoading();

        FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<Task>>() {
            @Override
            public void onResult(List<Task> tasks) {
                if (!fragment.isAdded()) return;
                loadedOnce = true;
                bind(tasks);
                showContent();
            }

            @Override
            public void onError(Exception e) {
                if (fragment.isAdded()) showError(R.string.role_err_load_tasks, true);
            }
        });
    }

    // loadMyTasks 는 완료한 업무를 빼고 준다. 완료한 내 업무도 체크된 채로 보여야 해서 loadTasks 한 번으로 읽고 여기서 거른다 (스펙 7.1)
    private void bind(List<Task> tasks) {
        String uid = FirestoreRepo.get().currentUid();
        List<Task> unassigned = new ArrayList<>();
        List<Task> mine = new ArrayList<>();
        Task fresh = null;
        for (Task t : tasks) {
            String assignee = t.assigneeUid == null ? "" : t.assigneeUid;   // 빈 값은 "" 이지만 null 도 견딘다 (마스터 8.4)
            if (assignee.isEmpty()) {
                if (t.taskId != null && t.taskId.equals(newTaskId)) fresh = t;
                else unassigned.add(t);
            } else if (assignee.equals(uid)) {
                mine.add(t);       // F-02 — 완료한 업무도 보여 준다
            }
        }
        // 방금 만든 카드만 맨 위로. 나머지는 loadTasks 순서 그대로 (F-05)
        if (fresh != null) unassigned.add(0, fresh);
        else newTaskId = "";     // 그 사이 누가 가져갔으면 NEW 가 필요 없다

        Context c = fragment.requireContext();
        tvUnassignedHeader.setText(c.getString(R.string.role_unassigned_header, unassigned.size()));
        tvMineHeader.setText(c.getString(R.string.role_mine_header, mine.size()));

        unassignedAdapter.setItems(unassigned, newTaskId);
        mineAdapter.setItems(mine);

        // F-04 빈 상태
        tvUnassignedEmpty.setVisibility(unassigned.isEmpty() ? View.VISIBLE : View.GONE);
        rvUnassigned.setVisibility(unassigned.isEmpty() ? View.GONE : View.VISIBLE);
        tvMineEmpty.setVisibility(mine.isEmpty() ? View.VISIBLE : View.GONE);
        rvMine.setVisibility(mine.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // F-06 · F-09 · F-10 — 상태("대기"→"진행")는 assignTask 가 함께 바꾼다. updateTaskStatus 를 따로 부르지 않는다 (E-10)
    private void take(Task task) {
        setBusy(true);
        String uid = FirestoreRepo.get().currentUid();
        FirestoreRepo.get().assignTask(teamId, task.taskId, uid, afterChange());
    }

    // F-11 — 상태("대기")는 releaseTask 가 함께 바꾼다. 완료한 업무여도 "대기"로 돌아간다
    private void release(Task task) {
        setBusy(true);
        String uid = FirestoreRepo.get().currentUid();
        FirestoreRepo.get().releaseTask(teamId, task.taskId, uid, afterChange());
    }

    // F-13 — 이 모듈에서 updateTaskStatus 를 부르는 유일한 곳. 체크를 풀면 "진행" 으로 (Q-8 ①)
    private void toggleDone(Task task) {
        setBusy(true);
        String next = "완료".equals(task.status) ? "진행" : "완료";
        FirestoreRepo.get().updateTaskStatus(teamId, task.taskId, next, afterChange());
    }

    /** 성공이든 실패든 다시 읽는다. 실패면 저장소가 알려 준 이유를 띄운다 (F-10, E-9, E-11) */
    private RepoCallback<Void> afterChange() {
        return new RepoCallback<Void>() {
            @Override
            public void onResult(Void data) {
                if (!fragment.isAdded()) return;
                setBusy(false);
                load();
            }

            @Override
            public void onError(Exception e) {
                if (!fragment.isAdded()) return;
                setBusy(false);
                Toast.makeText(fragment.requireContext(),
                        Ui.errorText(fragment.requireContext(), e), Toast.LENGTH_SHORT).show();
                load();
            }
        };
    }

    private void openCreateSheet() {
        if (teamId.isEmpty()) return;
        new CreateTaskSheet(fragment.requireContext(), teamId, created -> {
            if (!fragment.isAdded()) return;
            // 담당을 골라 만든 업무는 주인 없는 목록에 안 뜨므로 NEW 를 붙이지 않는다 (F-30, A-17)
            String assignee = created.assigneeUid == null ? "" : created.assigneeUid;
            newTaskId = assignee.isEmpty() ? created.taskId : "";
            load();
            if (!newTaskId.isEmpty()) svSplit.post(() -> svSplit.smoothScrollTo(0, 0));
        }).show();
    }

    private void setBusy(boolean busy) {
        unassignedAdapter.setBusy(busy);
        mineAdapter.setBusy(busy);
    }

    private void showLoading() {
        progress.setVisibility(View.VISIBLE);
        svSplit.setVisibility(View.GONE);
        llError.setVisibility(View.GONE);
    }

    private void showContent() {
        progress.setVisibility(View.GONE);
        svSplit.setVisibility(View.VISIBLE);
        llError.setVisibility(View.GONE);
    }

    private void showError(@StringRes int message, boolean canRetry) {
        progress.setVisibility(View.GONE);
        svSplit.setVisibility(View.GONE);
        llError.setVisibility(View.VISIBLE);
        tvError.setText(message);
        btnRetry.setVisibility(canRetry ? View.VISIBLE : View.GONE);
    }
}
