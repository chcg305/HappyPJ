package com.kookmin.happyproject.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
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

/** S-04 내 프로젝트 목록. 화면을 떠난 뒤 오는 응답은 세대 번호로 버린다 (F-01, F-02). */
public class HomeFragment extends Fragment {
    private int generation;
    private View progress, empty, error, content, guide;
    private TextView errorText, count;
    private RecyclerView projects;
    private ProjectCardAdapter adapter;
    private AlertDialog tasksDialog;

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
        view.findViewById(R.id.btnRetryHome).setOnClickListener(v -> loadAll());
        view.findViewById(R.id.btnCreateProject).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), TeamCreateActivity.class)));
        view.findViewById(R.id.btnJoinProject).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), TeamJoinActivity.class)));
    }

    @Override public void onResume() {
        super.onResume();
        loadAll();
    }

    @Override public void onStop() {
        generation++;
        if (tasksDialog != null) { tasksDialog.dismiss(); tasksDialog = null; }
        super.onStop();
    }

    @Override public void onDestroyView() {
        generation++;
        projects.setAdapter(null);
        adapter = null;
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
                List<ProjectCardAdapter.Card> cards = new ArrayList<>();
                for (Team team : teams) cards.add(new ProjectCardAdapter.Card(team));
                if (cards.isEmpty()) { bind(cards, teams); return; }
                // 모든 팀의 세 콜백이 끝나야 부분 숫자를 완성값처럼 보여 주지 않는다 (F-02).
                int[] remaining = {cards.size() * 3};
                Runnable finished = () -> {
                    if (--remaining[0] == 0) bind(cards, teams);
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

    private void bind(List<ProjectCardAdapter.Card> cards, List<Team> teams) {
        String current = CurrentProject.get(requireContext());
        boolean found = false;
        for (Team team : teams) if (team.teamId.equals(current)) found = true;
        // 기본 선택은 정렬 전 저장소의 첫 팀으로 몸통과 맞춘다 (E-7).
        if (!found) {
            current = teams.isEmpty() ? "" : teams.get(0).teamId;
            CurrentProject.set(requireContext(), current);
        }
        String uid = FirestoreRepo.get().currentUid();
        for (ProjectCardAdapter.Card card : cards) card.summarize(uid);
        java.util.Comparator<Team> order = ProjectDisplay.teamOrder();
        cards.sort((a, b) -> order.compare(a.team, b.team));
        adapter = new ProjectCardAdapter(cards, current, new ProjectCardAdapter.Actions() {
            @Override public void select(ProjectCardAdapter.Card card) {
                CurrentProject.set(requireContext(), card.team.teamId);
                adapter.select(card.team.teamId);
            }
            @Override public void openTasks(ProjectCardAdapter.Card card) { showTasks(card); }
        });
        projects.setAdapter(adapter);
        count.setText(getString(R.string.home_project_count, cards.size()));
        showState(false, false, cards.isEmpty());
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
