package com.kookmin.happyproject.home;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.text.InputFilter;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Menu;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.auth.TeamCreateActivity;
import com.kookmin.happyproject.auth.TeamJoinActivity;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.delay.DelayRequestActivity;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * S-04 내 프로젝트 목록. 화면을 떠난 뒤 오는 응답은 세대 번호로 버린다 (F-01, F-02).
 * 오른쪽 위 종(F-23, F-38)은 다섯 탭이 함께 쓰게 되어 몸통의 TopActions 가 맡는다 (11/16).
 */
public class HomeFragment extends Fragment {
    private static final int MENU_SETTINGS = 1, MENU_DELETE = 2, MENU_LEAVE = 3;
    private int generation;
    private View progress, empty, error, content, guide;
    private TextView errorText, count;
    private RecyclerView projects;
    private ProjectCardAdapter adapter, doneAdapter;
    private RecyclerView doneList;
    private TextView doneToggle;
    private boolean doneExpanded;
    private AlertDialog tasksDialog;
    // 카드 ⋮ 메뉴와 삭제 확인 창. 화면이 멈추면 닫는다 (창이 화면보다 오래 남으면 새는 창이 된다)
    private PopupMenu cardMenu;
    private AlertDialog deleteDialog;
    // 저장소가 준 순서 그대로의 내 팀. 지운 프로젝트가 보는 중이었을 때 넘어갈 팀을 고르는 데 쓴다
    private List<Team> myTeams = new ArrayList<>();
    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        progress = view.findViewById(R.id.progressHome);
        empty = view.findViewById(R.id.llHomeEmpty);
        error = view.findViewById(R.id.llHomeError);
        content = view.findViewById(R.id.llHomeContent);
        errorText = view.findViewById(R.id.tvErrorHome);
        count = view.findViewById(R.id.tvProjectCount);
        guide = view.findViewById(R.id.tvHomeGuide);
        projects = view.findViewById(R.id.rvProjects);
        projects.setLayoutManager(new LinearLayoutManager(requireContext()));
        doneList = view.findViewById(R.id.rvDone);
        doneList.setLayoutManager(new LinearLayoutManager(requireContext()));
        doneToggle = view.findViewById(R.id.tvDoneToggle);
        doneToggle.setOnClickListener(v -> { doneExpanded = !doneExpanded; refreshDoneVisibility(); });
        view.findViewById(R.id.btnRetryHome).setOnClickListener(v -> loadAll());
        view.findViewById(R.id.btnCreateProject).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), TeamCreateActivity.class)));
        view.findViewById(R.id.btnJoinProject).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), TeamJoinActivity.class)));
    }

    // 다른 홈(다시 만들어지기 전의 나)이 시작한 삭제가 끝났을 때 목록을 다시 읽는다
    private final Runnable deleteWatcher = () -> { if (isResumed() && getView() != null) loadAll(); };

    @Override public void onResume() {
        super.onResume();
        ProjectDelete.watch(deleteWatcher);
        loadAll();
    }

    @Override public void onStop() {
        ProjectDelete.unwatch(deleteWatcher);
        generation++;
        if (tasksDialog != null) { tasksDialog.dismiss(); tasksDialog = null; }
        if (cardMenu != null) { cardMenu.dismiss(); cardMenu = null; }
        // 지우는 중이어도 창만 닫는다. 삭제는 저장소에서 계속 돌고, 끝나면 기기 값만 치운 뒤 돌아올 때 onResume 이 목록을 다시 읽는다
        if (deleteDialog != null) { deleteDialog.dismiss(); deleteDialog = null; }
        super.onStop();
    }

    @Override public void onDestroyView() {
        generation++;
        projects.setAdapter(null);
        doneList.setAdapter(null);
        adapter = doneAdapter = null;
        doneList = null;
        doneToggle = null;
        progress = empty = error = content = guide = null;
        errorText = count = null;
        projects = null;
        super.onDestroyView();
    }

    private boolean alive(int gen) {
        return isAdded() && getView() != null && gen == generation;
    }

    private void loadAll() {
        int gen = ++generation;
        showState(true, false, false);
        FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
            @Override public void onResult(List<Team> teams) {
                if (!alive(gen)) return;
                // 이 목록이 서버에서 확인된 것인지는 지금(목록을 받은 자리) 적어 둔다. 카드 숫자를 읽는 사이
                // 다른 화면의 목록 조회가 저장소의 값을 바꿀 수 있어서, bind 에서 다시 읽으면 남의 결과와 섞인다.
                boolean confirmed = FirestoreRepo.get().myTeamsConfirmed();
                List<ProjectCardAdapter.Card> cards = new ArrayList<>();
                for (Team team : teams) cards.add(new ProjectCardAdapter.Card(team));
                if (cards.isEmpty()) { bind(cards, teams, confirmed); return; }
                // 모든 팀의 세 콜백이 끝나야 부분 숫자를 완성값처럼 보여 주지 않는다 (F-02).
                int[] remaining = {cards.size() * 3};
                Runnable finished = () -> {
                    if (--remaining[0] == 0) bind(cards, teams, confirmed);
                };
                for (ProjectCardAdapter.Card card : cards) {
                    FirestoreRepo.get().loadMembers(card.team.teamId,
                            callback(gen, members -> card.members = members, finished));
                    FirestoreRepo.get().loadTasks(card.team.teamId,
                            callback(gen, tasks -> card.tasks = tasks, finished));
                    FirestoreRepo.get().loadSlots(card.team.teamId,
                            callback(gen, slots -> card.slots = slots, finished));
                }
            }
            @Override public void onError(Exception e) { fail(gen, e); }
        });
    }

    private <T> RepoCallback<T> callback(int gen, Consumer<T> receive, Runnable finished) {
        return new RepoCallback<T>() {
            @Override public void onResult(T value) {
                if (!alive(gen)) return;
                receive.accept(value);
                finished.run();
            }
            @Override public void onError(Exception e) { fail(gen, e); }
        };
    }

    private void fail(int gen, Exception e) {
        if (!alive(gen)) return;
        // 한 요청이 실패하면 나머지 성공 응답이 오류를 덮지 못하게 한다 (F-19).
        generation++;
        errorText.setText(Ui.errorText(requireContext(), e));
        showState(false, true, false);
    }

    private void bind(List<ProjectCardAdapter.Card> cards, List<Team> teams, boolean teamsConfirmed) {
        myTeams = new ArrayList<>(teams);
        String current = CurrentProject.get(requireContext());
        boolean found = false;
        for (Team team : teams) if (team.teamId.equals(current)) found = true;
        // 기본 선택은 정렬 전 저장소의 첫 팀으로 몸통과 맞춘다 (E-7).
        // 연결 없이 기기 사본으로 만든 목록은 빠진 프로젝트가 있을 수 있어, 서버에서 확인된 목록일 때만 선택을 바꾼다.
        if (!found && teamsConfirmed) {
            current = teams.isEmpty() ? "" : teams.get(0).teamId;
            CurrentProject.set(requireContext(), current);
        }
        String uid = FirestoreRepo.get().currentUid();
        for (ProjectCardAdapter.Card card : cards) card.summarize(uid);
        java.util.Comparator<Team> order = ProjectDisplay.teamOrder();
        cards.sort((a, b) -> order.compare(a.team, b.team));
        // F-18: 이 기기에서 완료로 표시한 프로젝트는 "끝난 프로젝트"로 접는다 (팀원의 홈은 그대로다)
        List<ProjectCardAdapter.Card> active = new ArrayList<>(), finished = new ArrayList<>();
        for (ProjectCardAdapter.Card card : cards) {
            (HomePrefs.isDone(requireContext(), card.team.teamId) ? finished : active).add(card);
        }
        ProjectCardAdapter.Actions actions = new ProjectCardAdapter.Actions() {
            @Override public void select(ProjectCardAdapter.Card card) {
                CurrentProject.set(requireContext(), card.team.teamId);
                if (adapter != null) adapter.select(card.team.teamId);
                if (doneAdapter != null) doneAdapter.select(card.team.teamId);
            }
            @Override public void openTasks(ProjectCardAdapter.Card card) { showTasks(card); }
            @Override public void invite(ProjectCardAdapter.Card card) { shareInvite(card.team); }
            @Override public void nickname(ProjectCardAdapter.Card card) { editNickname(card); }
            @Override public void more(ProjectCardAdapter.Card card, View anchor) { showCardMenu(card, anchor); }
        };
        adapter = new ProjectCardAdapter(active, current, actions);
        doneAdapter = new ProjectCardAdapter(finished, current, actions);
        projects.setAdapter(adapter);
        doneList.setAdapter(doneAdapter);
        doneToggle.setText(getString(R.string.home_done_toggle, finished.size()));
        doneToggle.setVisibility(finished.isEmpty() ? View.GONE : View.VISIBLE);
        if (finished.isEmpty()) doneExpanded = false;
        refreshDoneVisibility();
        count.setText(getString(R.string.home_project_count, active.size()));
        showState(false, false, cards.isEmpty());
    }

    private void refreshDoneVisibility() {
        if (doneList == null || doneToggle == null) return;
        boolean any = doneToggle.getVisibility() == View.VISIBLE;
        doneList.setVisibility(any && doneExpanded ? View.VISIBLE : View.GONE);
        doneToggle.setText(getString(R.string.home_done_toggle, doneAdapter == null ? 0 : doneAdapter.getItemCount())
                + (doneExpanded ? " ▴" : " ▾"));
    }

    /** 카드 ⋮ — [프로젝트 설정], 팀장에게만 [프로젝트 삭제]. 팀장인지는 저장소가 한 번 더 확인한다 */
    private void showCardMenu(ProjectCardAdapter.Card card, View anchor) {
        if (cardMenu != null) cardMenu.dismiss();
        Context context = requireContext();
        PopupMenu menu = new PopupMenu(context, anchor);
        menu.getMenu().add(Menu.NONE, MENU_SETTINGS, Menu.NONE, R.string.home_card_menu_settings);
        if (FirestoreRepo.get().currentUid().equals(card.team.leaderUid)) {
            // 되돌릴 수 없는 동작이라 다른 줄과 색으로 구별한다 (late 는 경고 글자에 쓰는 상태색)
            SpannableString delete = new SpannableString(getString(R.string.home_card_menu_delete));
            delete.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.late)),
                    0, delete.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            menu.getMenu().add(Menu.NONE, MENU_DELETE, Menu.NONE, delete);
        } else {
            menu.getMenu().add(Menu.NONE, MENU_LEAVE, Menu.NONE, R.string.home_card_menu_leave);
        }
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == MENU_SETTINGS) {
                startActivity(ProjectSettingsActivity.intent(requireContext(), card.team.teamId));
            } else if (item.getItemId() == MENU_DELETE) {
                confirmDelete(card.team);
            } else if (item.getItemId() == MENU_LEAVE) {
                confirmLeave(card.team);
            }
            return true;
        });
        menu.setOnDismissListener(m -> { if (cardMenu == m) cardMenu = null; });
        cardMenu = menu;
        menu.show();
    }

    private void confirmLeave(Team team) { confirmLeave(team, team.memberCount == 1); }

    /**
     * last: 혼자 남은 프로젝트에서 나가는 경우. 나가는 순간 프로젝트가 지워지므로 그 사실을 알리는 글과 버튼으로 묻는다 (11/24).
     * 카드의 인원이 낡았을 수 있어, 저장소가 "혼자 남았다"고 돌려보내면 이 창으로 다시 묻는다
     */
    private void confirmLeave(Team team, boolean last) {
        if (deleteDialog != null && deleteDialog.isShowing()) return;
        Context app = requireContext().getApplicationContext();
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setMessage(last ? ProjectDelete.leaveLastMessage(requireContext(), team.name)
                        : getString(R.string.home_leave_confirm, team.name))
                .setNegativeButton(R.string.settings_leave_cancel, null)
                .setPositiveButton(last ? R.string.settings_leave_last_confirm : R.string.settings_leave_confirm, null).create();
        deleteDialog = dialog;
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            RepoCallback<Void> done = new RepoCallback<Void>() {
                @Override public void onResult(Void value) {
                    String next = "";
                    for (Team t : myTeams) if (!team.teamId.equals(t.teamId)) { next = t.teamId; break; }
                    ProjectDelete.forget(app, team.teamId, next);
                    dialog.dismiss();
                    if (deleteDialog == dialog) deleteDialog = null;
                    if (isAdded() && getView() != null && isResumed()) loadAll();
                }
                @Override public void onError(Exception e) {
                    if (!dialog.isShowing()) return;
                    if (!last && ProjectDelete.isLastMember(e)) {
                        dialog.dismiss();
                        if (deleteDialog == dialog) deleteDialog = null;
                        if (isAdded() && getView() != null) confirmLeave(team, true);
                        return;
                    }
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    Toast.makeText(app, Ui.errorText(app, e), Toast.LENGTH_SHORT).show();
                }
            };
            if (last) FirestoreRepo.get().leaveOrDeleteLast(team.teamId, done);
            else FirestoreRepo.get().leaveTeam(team.teamId, done);
        });
    }

    private void confirmDelete(Team team) {
        if (deleteDialog != null && deleteDialog.isShowing()) return;
        // 지운 것이 보는 중이던 프로젝트면 넘어갈 팀 — 홈이 기본으로 고르는 것과 같게 저장소 순서의 첫 팀 (E-7)
        String next = "";
        for (Team t : myTeams) if (!t.teamId.equals(team.teamId)) { next = t.teamId; break; }
        deleteDialog = ProjectDelete.confirm(requireContext(), team, next, new ProjectDelete.Host() {
            // 다른 화면에 가려진 홈은 isAdded() 여도 다시 읽지 않는다. 돌아오면 onResume 이 읽는다
            @Override public boolean alive() {
                return isAdded() && getView() != null
                        && getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED);
            }
            @Override public void onDeleted() {
                deleteDialog = null;
                loadAll();
            }
        });
    }

    /** 이 프로젝트에서만 쓸 내 닉네임을 고친다. 저장하면 대화 · 할당 · 문서 · 일정에 이 이름으로 보인다 */
    private void editNickname(ProjectCardAdapter.Card card) {
        if (card.me == null) return;
        Context context = requireContext();
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setHint(R.string.home_nickname_hint);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(FirestoreRepo.NICKNAME_MAX)});
        input.setText(card.me.name);
        input.setSelectAllOnFocus(true);   // 열자마자 전체가 골라져 있어, 바로 치면 새 이름으로 바뀐다
        int pad = getResources().getDimensionPixelSize(R.dimen.screen_margin);
        FrameLayout box = new FrameLayout(context);
        box.setPadding(pad, 0, pad, 0);
        box.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(getString(R.string.home_nickname_title, card.team.name))
                .setView(box)
                .setNegativeButton(R.string.settings_leave_cancel, null)
                .setPositiveButton(R.string.role_btn_save, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) { input.setError(getString(R.string.err_nickname)); return; }
            int gen = generation;
            FirestoreRepo.get().updateMyName(card.team.teamId, name, new RepoCallback<Void>() {
                @Override public void onResult(Void r) {
                    dialog.dismiss();
                    if (!alive(gen)) return;
                    Toast.makeText(requireContext(), R.string.home_nickname_saved, Toast.LENGTH_SHORT).show();
                    loadAll();   // 카드의 아바타 글자와 닉네임 칸을 새 이름으로 다시 그린다
                }
                @Override public void onError(Exception e) {
                    if (!alive(gen)) return;
                    Toast.makeText(requireContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_SHORT).show();
                }
            });
        }));
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
        input.requestFocus();
    }

    /** 코드를 복사하고 공유창을 연다. 프로젝트 ▾ 메뉴의 [팀원 초대] (F-47) 와 같은 글을 쓴다 */
    private void shareInvite(Team team) {
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.invite_clip_label), team.inviteCode));
        Toast.makeText(requireContext(), R.string.home_invite_copied, Toast.LENGTH_SHORT).show();
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, getString(R.string.invite_share_text, team.name, team.inviteCode));
        startActivity(Intent.createChooser(send, getString(R.string.invite_share_title)));
    }

    private void showTasks(ProjectCardAdapter.Card card) {
        if (card.myTasks.isEmpty() || (tasksDialog != null && tasksDialog.isShowing())) return;
        String[] labels = new String[card.myTasks.size()];
        for (int i = 0; i < labels.length; i++) {
            Task task = card.myTasks.get(i);
            labels[i] = getString(R.string.home_task_choice, task.title,
                    ProjectDisplay.date(requireContext(), task.dueDate, R.string.home_task_due_unset));
        }
        // 카드 선택과 분리해 다른 팀의 업무를 열어도 현재 프로젝트는 유지한다 (F-14).
        tasksDialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.home_my_tasks_title)
                .setItems(labels, (dialog, which) -> startActivity(DelayRequestActivity.intent(
                        requireContext(), card.team.teamId, card.myTasks.get(which).taskId)))
                .create();
        tasksDialog.show();
    }

    private void showState(boolean loading, boolean failed, boolean isEmpty) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        error.setVisibility(failed ? View.VISIBLE : View.GONE);
        content.setVisibility(!loading && !failed ? View.VISIBLE : View.GONE);
        empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        projects.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        // 빈 상태에는 카드가 없으니 "참여 중 0" 과 카드 안내를 숨긴다 (3.2)
        count.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        guide.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }
}
