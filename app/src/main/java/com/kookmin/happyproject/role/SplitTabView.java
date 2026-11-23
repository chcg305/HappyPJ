package com.kookmin.happyproject.role;

import android.content.Context;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.StringRes;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.TaskEdit;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * S-08 나누기 세그.  담당 : 아이게림
 * 주인 없는 업무 [가져가기] · 내 업무 [되돌리기] · 완료 체크 · [업무 생성하기] (S-08b 시트).
 * v1.6 (11/09 회의) — 업무 [수정]. 주인 없는 업무는 바로, 가져간 업무는 팀장이 승인해야 바뀐다. 팀장은 맨 위에서 [승인] · [거절].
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

    // 수정 요청 (v1.6)
    private final TextView tvEditsHeader;
    private final LinearLayout llEdits;
    private boolean iAmLeader;
    private boolean busy;

    private final String teamId;
    private final String ownerUid;
    private boolean disposed;
    private int generation;
    // 이 화면에서 방금 만든 주인 없는 업무. 세그나 탭을 떠나면 이 객체가 새로 만들어져 저절로 지워진다 (F-05, Q-11)
    private String newTaskId = "";
    // 처음 한 번만 ProgressBar 를 보인다. 다시 읽을 때마다 목록이 깜빡이지 않게
    private boolean loadedOnce;

    SplitTabView(Fragment fragment, ViewGroup parent) {
        this.fragment = fragment;
        Context c = parent.getContext();
        teamId = CurrentProject.get(c);
        ownerUid = FirestoreRepo.get().currentUid();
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
        tvEditsHeader = root.findViewById(R.id.tvEditsHeader);
        llEdits = root.findViewById(R.id.llEdits);

        unassignedAdapter = new UnassignedTaskAdapter(new UnassignedTaskAdapter.Listener() {
            @Override public void onTake(Task task) { take(task); }
            @Override public void onEdit(Task task) { edit(task, false); }
        });
        mineAdapter = new MyTaskAdapter(new MyTaskAdapter.Listener() {
            @Override public void onToggleDone(Task task) { toggleDone(task); }
            @Override public void onRelease(Task task)    { release(task); }
            @Override public void onEdit(Task task)       { edit(task, true); }
            @Override public void onRequestChange(Task task) { requestChange(task); }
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
        // 나의 업무노트 — 새 화면에서 체크리스트와 메모를 적는다 (v1.7)
        root.findViewById(R.id.llWorkNote).setOnClickListener(v ->
                fragment.startActivity(new android.content.Intent(fragment.requireContext(), WorkNoteActivity.class)));
    }

    private boolean alive() {
        return !disposed && fragment.isAdded() && root.getParent() != null
                && teamId.equals(CurrentProject.get(fragment.requireContext()))
                && ownerUid.equals(FirestoreRepo.get().currentUid());
    }

    private boolean alive(int gen) { return gen == generation && alive(); }

    @Override public void dispose() {
        disposed = true;
        generation++;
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
        if (!alive()) return;
        int gen = ++generation;
        if (teamId.isEmpty()) {          // E-19 — 저장소를 부르지 않는다
            showError(R.string.role_no_project, false);
            return;
        }
        if (!loadedOnce) showLoading();

        FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<Task>>() {
            @Override
            public void onResult(List<Task> tasks) {
                if (!alive(gen)) return;
                loadExtras(gen, tasks);
            }

            @Override
            public void onError(Exception e) {
                if (alive(gen)) showError(R.string.role_err_load_tasks, true);
            }
        });
    }

    // 팀원(이름 · 팀장 여부)과 수정 요청을 이어서 읽는다. 둘은 못 읽어도 업무 목록은 보여 준다 —
    // 그때는 팀장 여부를 몰라 [수정]이 요청으로 가고, 저장소가 한 번 더 확인한다 (v1.6)
    private void loadExtras(int gen, List<Task> tasks) {
        if (!alive(gen)) return;
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override public void onResult(List<Member> members) { loadEdits(gen, tasks, members); }
            @Override public void onError(Exception e)           { loadEdits(gen, tasks, new ArrayList<>()); }
        });
    }

    private void loadEdits(int gen, List<Task> tasks, List<Member> members) {
        if (!alive(gen)) return;
        FirestoreRepo.get().loadTaskEdits(teamId, new RepoCallback<List<TaskEdit>>() {
            @Override public void onResult(List<TaskEdit> edits) { loadForm(gen, tasks, members, edits); }
            @Override public void onError(Exception e)           { loadForm(gen, tasks, members, new ArrayList<>()); }
        });
    }

    // 기여도 양식(팀 문서). 못 읽으면 null 로 두어 네 항목이 모두 켜진 것으로 본다 — 업무 목록은 그래도 보여 준다 (v1.8)
    private void loadForm(int gen, List<Task> tasks, List<Member> members, List<TaskEdit> edits) {
        if (!alive(gen)) return;
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override public void onResult(Team team) { show(gen, tasks, members, edits, team); }
            @Override public void onError(Exception e) { show(gen, tasks, members, edits, null); }
        });
    }

    private void show(int gen, List<Task> tasks, List<Member> members, List<TaskEdit> edits, Team form) {
        if (!alive(gen)) return;
        unassignedAdapter.setForm(form);
        mineAdapter.setForm(form);
        loadedOnce = true;
        String uid = FirestoreRepo.get().currentUid();
        iAmLeader = false;
        Map<String, String> names = new HashMap<>();
        for (Member m : members) {
            names.put(m.uid, m.name);
            if (Ui.isLeader(m) && m.uid.equals(uid)) iAmLeader = true;
        }
        Set<String> pending = new HashSet<>();
        for (TaskEdit e : edits) pending.add(e.taskId);
        bind(tasks, pending);
        bindEdits(tasks, edits, names);
        bindDifficulties(tasks, names, form);
        showContent();
    }

    // 팀장에게만 보인다. 요청마다 지금 값과 달라지는 칸만 적는다
    private void bindEdits(List<Task> tasks, List<TaskEdit> edits, Map<String, String> names) {
        llEdits.removeAllViews();
        Context c = fragment.requireContext();
        Map<String, Task> byId = new HashMap<>();
        for (Task t : tasks) byId.put(t.taskId, t);
        int shown = 0;
        if (iAmLeader) {
            LayoutInflater inf = LayoutInflater.from(c);
            for (TaskEdit e : edits) {
                Task t = byId.get(e.taskId);
                if (t == null) continue;     // 업무가 없어진 요청은 보이지 않는다
                View row = inf.inflate(R.layout.item_task_edit, llEdits, false);
                String name = names.get(e.requesterUid);
                ((TextView) row.findViewById(R.id.tvEditTitle)).setText(
                        c.getString(e.isRelease() ? R.string.role_release_card_title : R.string.role_edit_card_title,
                                name == null ? "" : name, t.title));
                ((TextView) row.findViewById(R.id.tvEditChanges)).setText(changes(c, t, e));
                Button btnApprove = row.findViewById(R.id.btnApprove);
                Button btnReject = row.findViewById(R.id.btnReject);
                btnApprove.setEnabled(!busy);
                btnReject.setEnabled(!busy);
                btnApprove.setOnClickListener(v -> {
                    setBusy(true);
                    FirestoreRepo.get().approveTaskEdit(teamId, e.taskId, afterChange());
                });
                btnReject.setOnClickListener(v -> {
                    setBusy(true);
                    FirestoreRepo.get().rejectTaskEdit(teamId, e.taskId, afterChange());
                });
                llEdits.addView(row);
                shown++;
            }
        }
        editCards = shown;
    }

    private int editCards;

    // 팀장에게만 보인다. 팀원이 적은 난이도를 승인하거나 거절한다 — 수정 요청 카드와 같은 자리, 같은 모양 (v1.8)
    private void bindDifficulties(List<Task> tasks, Map<String, String> names, Team form) {
        Context c = fragment.requireContext();
        int shown = editCards;
        if (iAmLeader) {
            LayoutInflater inf = LayoutInflater.from(c);
            for (Task t : CreditScore.waitingDifficulty(tasks, form)) {
                int seen = CreditScore.written(t);   // 팀장이 이 카드에서 본 값. 그 사이 바뀌었으면 저장소가 거절한다
                View row = inf.inflate(R.layout.item_task_edit, llEdits, false);
                String name = names.get(t.difficultyByUid);
                ((TextView) row.findViewById(R.id.tvEditTitle)).setText(
                        c.getString(R.string.role_edit_card_title, name == null ? "" : name, t.title));
                ((TextView) row.findViewById(R.id.tvEditChanges)).setText(c.getString(
                        R.string.role_difficulty_card_change, CreateTaskSheet.difficultyLabel(c, t.difficulty)));
                Button btnApprove = row.findViewById(R.id.btnApprove);
                Button btnReject = row.findViewById(R.id.btnReject);
                btnApprove.setEnabled(!busy);
                btnReject.setEnabled(!busy);
                btnApprove.setOnClickListener(v -> {
                    setBusy(true);
                    FirestoreRepo.get().approveDifficulty(teamId, t.taskId, seen, afterChange());
                });
                btnReject.setOnClickListener(v -> {
                    setBusy(true);
                    FirestoreRepo.get().rejectDifficulty(teamId, t.taskId, seen, afterChange());
                });
                llEdits.addView(row);
                shown++;
            }
        }
        if (fragment instanceof RoleFragment) ((RoleFragment) fragment).setLeaderState(iAmLeader, shown);
        tvEditsHeader.setText(c.getString(R.string.role_edits_header, shown));
        tvEditsHeader.setVisibility(shown > 0 ? View.VISIBLE : View.GONE);
        llEdits.setVisibility(shown > 0 ? View.VISIBLE : View.GONE);
    }

    private static String changes(Context c, Task t, TaskEdit e) {
        if (e.isRelease()) return c.getString(R.string.role_edit_change_release);
        List<String> lines = new ArrayList<>();
        if (!same(t.title, e.title)) lines.add(c.getString(R.string.role_edit_change_title, nz(t.title), nz(e.title)));
        if (!same(t.phase, e.phase)) lines.add(c.getString(R.string.role_edit_change_phase, nz(t.phase), nz(e.phase)));
        if (t.estHours != e.estHours) lines.add(c.getString(R.string.role_edit_change_hours, t.estHours, e.estHours));
        // 요청에 난이도가 없으면(null) 난이도는 건드리지 않는 요청이다 (v1.8)
        if (e.difficulty != null && !e.difficulty.equals(CreditScore.written(t))) {
            lines.add(c.getString(R.string.role_edit_change_difficulty,
                    CreateTaskSheet.difficultyLabel(c, CreditScore.written(t)), CreateTaskSheet.difficultyLabel(c, e.difficulty)));
        }
        if (!same(t.priority, e.priority)) lines.add(c.getString(R.string.role_edit_change_priority, DisplayText.priority(c, t.priority), DisplayText.priority(c, e.priority)));
        String oldDue = due(c, t.dueDate), newDue = due(c, e.dueDate);
        if (!oldDue.equals(newDue)) lines.add(c.getString(R.string.role_edit_change_due, oldDue, newDue));
        if (!same(t.detail, e.detail)) {
            lines.add(c.getString(R.string.role_edit_change_detail,
                    nz(t.detail).isEmpty() ? c.getString(R.string.role_due_none) : t.detail,
                    nz(e.detail).isEmpty() ? c.getString(R.string.role_due_none) : e.detail));
        }
        if (lines.isEmpty()) return c.getString(R.string.role_edit_no_change);
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(l);
        }
        return sb.toString();
    }

    private static String due(Context c, com.google.firebase.Timestamp ts) {
        if (ts == null) return c.getString(R.string.role_due_none);
        return DateFormat.format(c.getString(R.string.date_format_md), ts.toDate()).toString();
    }

    private static boolean same(String a, String b) {
        return nz(a).equals(nz(b));
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    // loadMyTasks 는 완료한 업무를 빼고 준다. 완료한 내 업무도 체크된 채로 보여야 해서 loadTasks 한 번으로 읽고 여기서 거른다 (스펙 7.1)
    private void bind(List<Task> tasks, Set<String> pending) {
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
        mineAdapter.setItems(mine, pending, iAmLeader);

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

    // 주인 없는 업무는 누구나 바로 고친다. 내가 가져간 업무는 팀장이면 바로, 아니면 팀장에게 수정 요청 (v1.6)
    private void edit(Task task, boolean mine) {
        if (teamId.isEmpty()) return;
        boolean needsApproval = mine && !iAmLeader;
        int help = !mine ? R.string.role_edit_help_direct
                : iAmLeader ? R.string.role_edit_help_leader : R.string.role_edit_help_request;
        new CreateTaskSheet(fragment.requireContext(), teamId, task, needsApproval, help, () -> {
            if (alive()) load();
        }).show();
    }

    // 확정된 내 업무 — 정보 수정 · 되돌리기 중 하나를 골라 팀장에게 요청한다 (v1.7)
    private void requestChange(Task task) {
        if (teamId.isEmpty()) return;
        Context c = fragment.requireContext();
        new androidx.appcompat.app.AlertDialog.Builder(c)
                .setTitle(c.getString(R.string.role_change_choose_title, task.title))
                .setMessage(R.string.role_change_choose_message)
                .setPositiveButton(R.string.role_change_edit, (d, w) -> edit(task, true))   // 정보를 다시 적어 팀장 승인을 받는다
                .setNegativeButton(R.string.role_change_release, (d, w) -> askReleaseRequest(task))
                .setNeutralButton(R.string.role_btn_cancel, null)
                .show();
    }

    private void askReleaseRequest(Task task) {
        Context c = fragment.requireContext();
        new androidx.appcompat.app.AlertDialog.Builder(c)
                .setTitle(R.string.role_release_confirm_title)
                .setMessage(c.getString(R.string.role_release_confirm_message, task.title))
                .setPositiveButton(R.string.role_btn_edit_request, (d, w) -> {
                    TaskEdit e = new TaskEdit();
                    e.taskId = task.taskId;
                    // 승인되기 전에는 업무가 그대로라서, 지금 값을 그대로 담아 둔다
                    e.title = task.title;
                    e.phase = task.phase;
                    e.estHours = task.estHours;
                    e.priority = task.priority;
                    e.dueDate = task.dueDate;
                    e.detail = task.detail;
                    e.kind = TaskEdit.KIND_RELEASE;   // 난이도(e.difficulty)는 비워 둔다 — 되돌리기는 난이도를 건드리지 않는다
                    setBusy(true);
                    FirestoreRepo.get().requestTaskEdit(teamId, e, new RepoCallback<Void>() {
                        @Override public void onResult(Void data) {
                            if (!alive()) return;
                            Toast.makeText(fragment.requireContext(), R.string.role_release_requested, Toast.LENGTH_SHORT).show();
                            setBusy(false);
                            load();
                        }
                        @Override public void onError(Exception ex) {
                            if (!alive()) return;
                            setBusy(false);
                            Toast.makeText(fragment.requireContext(), Ui.errorText(fragment.requireContext(), ex), Toast.LENGTH_SHORT).show();
                            load();
                        }
                    });
                })
                .setNegativeButton(R.string.role_btn_cancel, null)
                .show();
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
                if (!alive()) return;
                setBusy(false);
                load();
            }

            @Override
            public void onError(Exception e) {
                if (!alive()) return;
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
            if (!alive()) return;
            // 담당을 골라 만든 업무는 주인 없는 목록에 안 뜨므로 NEW 를 붙이지 않는다 (F-30, A-17)
            String assignee = created.assigneeUid == null ? "" : created.assigneeUid;
            newTaskId = assignee.isEmpty() ? created.taskId : "";
            load();
            if (!newTaskId.isEmpty()) svSplit.post(() -> { if (alive()) svSplit.smoothScrollTo(0, 0); });
        }, () -> { if (alive()) load(); }).show();
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        unassignedAdapter.setBusy(busy);
        mineAdapter.setBusy(busy);
        // 승인 · 거절도 응답이 오기 전에 또 누르지 못하게
        for (int i = 0; i < llEdits.getChildCount(); i++) {
            View row = llEdits.getChildAt(i);
            row.findViewById(R.id.btnApprove).setEnabled(!busy);
            row.findViewById(R.id.btnReject).setEnabled(!busy);
        }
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
