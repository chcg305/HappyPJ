package com.kookmin.happyproject.role;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * 역할 탭 — 세그 4개: 나누기(S-08) · 업무량(S-09) · 진행(S-09b) · 팀장(S-05). 연결(H04)은 안 만든다 (v1.3)
 * 담당 : 아이게림
 *
 * 뼈대(11/2): 나누기만 동작한다 — 주인 없는 업무 [가져가기], 내 업무 [놓기] · 완료 체크, [＋ 업무 생성하기] 시트.
 * TODO(역할 담당) 업무량 · 진행 · 팀장 세그 화면, 끌기(2차), 스펙 3.2 의 빈 · 오류 상태 문구 다듬기
 */
public class RoleFragment extends Fragment {

    private String teamId;
    private Team team;
    private String newTaskId = "";   // 이 화면에서 방금 만든 업무 (F-05)

    private TextView tvProjectName, tvUnassignedTitle, tvUnassignedEmpty, tvMineTitle, tvMineEmpty, tvSegWip;
    private TextView[] segs;
    private View scrollSplit, llError;
    private ProgressBar progress;
    private RoleTaskAdapter unassignedAdapter, mineAdapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_role, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);
        teamId = CurrentProject.get(requireContext());

        tvProjectName = v.findViewById(R.id.tvProjectName);
        tvUnassignedTitle = v.findViewById(R.id.tvUnassignedTitle);
        tvUnassignedEmpty = v.findViewById(R.id.tvUnassignedEmpty);
        tvMineTitle = v.findViewById(R.id.tvMineTitle);
        tvMineEmpty = v.findViewById(R.id.tvMineEmpty);
        tvSegWip = v.findViewById(R.id.tvSegWip);
        scrollSplit = v.findViewById(R.id.scrollSplit);
        llError = v.findViewById(R.id.llErrorRole);
        progress = v.findViewById(R.id.progressRole);

        unassignedAdapter = new RoleTaskAdapter(false, new RoleTaskAdapter.Listener() {
            @Override public void onAction(Task t) { take(t); }
            @Override public void onCheck(Task t) { }
        });
        mineAdapter = new RoleTaskAdapter(true, new RoleTaskAdapter.Listener() {
            @Override public void onAction(Task t) { release(t); }
            @Override public void onCheck(Task t) { toggleDone(t); }
        });
        setupList(v.findViewById(R.id.rvUnassigned), unassignedAdapter);
        setupList(v.findViewById(R.id.rvMine), mineAdapter);

        segs = new TextView[]{v.findViewById(R.id.segSplit), v.findViewById(R.id.segWorkload),
                v.findViewById(R.id.segProgress), v.findViewById(R.id.segLeader)};
        for (int i = 0; i < segs.length; i++) {
            final int k = i;
            segs[i].setOnClickListener(x -> selectSeg(k));
        }
        selectSeg(0);

        v.findViewById(R.id.btnCreateTask).setOnClickListener(x -> openCreateSheet());
        v.findViewById(R.id.btnRetryRole).setOnClickListener(x -> loadAll());
        loadAll();
    }

    private void setupList(RecyclerView rv, RoleTaskAdapter adapter) {
        rv.setLayoutManager(new LinearLayoutManager(getContext()));
        rv.setAdapter(adapter);
    }

    /** 처음 열면 나누기. 나머지 세그는 아직 자리만 있다 */
    private void selectSeg(int k) {
        for (int i = 0; i < segs.length; i++) segs[i].setSelected(i == k);
        boolean split = k == 0;
        scrollSplit.setVisibility(split && team != null ? View.VISIBLE : View.GONE);
        tvSegWip.setVisibility(split ? View.GONE : View.VISIBLE);
    }

    private void loadAll() {
        showLoading();
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override public void onResult(Team t) {
                if (!isAdded()) return;
                team = t;
                tvProjectName.setText(t.name);
                loadTasks();
            }
            @Override public void onError(Exception e) { if (isAdded()) showError(); }
        });
    }

    private void loadTasks() {
        FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<Task>>() {
            @Override public void onResult(List<Task> tasks) {
                if (!isAdded()) return;
                bind(tasks);
                showContent();
            }
            @Override public void onError(Exception e) { if (isAdded()) showError(); }
        });
    }

    /** F-01 · F-02 · F-05: 주인 없는 업무(방금 만든 것은 맨 위) / 내 업무(완료 포함) */
    private void bind(List<Task> tasks) {
        String me = FirestoreRepo.get().currentUid();
        List<Task> unassigned = new ArrayList<>();
        List<Task> mine = new ArrayList<>();
        for (Task t : tasks) {
            String owner = t.assigneeUid == null ? "" : t.assigneeUid;
            if (owner.isEmpty()) {
                if (t.taskId.equals(newTaskId)) unassigned.add(0, t); else unassigned.add(t);
            } else if (owner.equals(me)) {
                mine.add(t);
            }
        }
        tvUnassignedTitle.setText(getString(R.string.role_unassigned_format, unassigned.size()));
        tvMineTitle.setText(getString(R.string.role_mine_format, mine.size()));
        tvUnassignedEmpty.setVisibility(unassigned.isEmpty() ? View.VISIBLE : View.GONE);
        tvMineEmpty.setVisibility(mine.isEmpty() ? View.VISIBLE : View.GONE);
        unassignedAdapter.setItems(unassigned, newTaskId);
        mineAdapter.setItems(mine, "");
    }

    /** F-06 · F-10: 이미 누가 가져갔으면 저장소 오류 글을 띄우고 다시 읽는다 */
    private void take(Task t) {
        FirestoreRepo.get().assignTask(teamId, t.taskId, FirestoreRepo.get().currentUid(), reloadAfter());
    }

    /** F-11 */
    private void release(Task t) {
        FirestoreRepo.get().releaseTask(teamId, t.taskId, FirestoreRepo.get().currentUid(), reloadAfter());
    }

    /** F-13: 완료가 아니면 완료로, 완료면 진행으로 */
    private void toggleDone(Task t) {
        String next = "완료".equals(t.status) ? "진행" : "완료";
        FirestoreRepo.get().updateTaskStatus(teamId, t.taskId, next, reloadAfter());
    }

    private RepoCallback<Void> reloadAfter() {
        return new RepoCallback<Void>() {
            @Override public void onResult(Void unused) { if (isAdded()) loadTasks(); }
            @Override public void onError(Exception e) {
                if (!isAdded()) return;
                Toast.makeText(getContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_SHORT).show();
                loadTasks();
            }
        };
    }

    private void openCreateSheet() {
        if (team == null) return;
        new CreateTaskSheet(requireContext(), teamId, team.phases, made -> {
            if (!isAdded()) return;
            newTaskId = made.taskId;
            loadTasks();
        }).show();
    }

    private void showLoading() {
        progress.setVisibility(View.VISIBLE);
        llError.setVisibility(View.GONE);
        scrollSplit.setVisibility(View.GONE);
    }

    private void showContent() {
        progress.setVisibility(View.GONE);
        llError.setVisibility(View.GONE);
        scrollSplit.setVisibility(segs[0].isSelected() ? View.VISIBLE : View.GONE);
    }

    private void showError() {
        progress.setVisibility(View.GONE);
        scrollSplit.setVisibility(View.GONE);
        llError.setVisibility(View.VISIBLE);
    }
}
