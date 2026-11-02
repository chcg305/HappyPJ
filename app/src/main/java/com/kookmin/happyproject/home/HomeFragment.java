package com.kookmin.happyproject.home;

import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.delay.DelayRequestActivity;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 다른 탭 담당자가 참고할 본보기 화면이다.
 * 패턴: FirestoreRepo에 요청 → 콜백 onResult에서 화면 갱신, onError에서 오류 상태 표시.
 * 지금은 FirestoreRepo가 더미 데이터를 돌려주지만, 호출하는 이 코드는 실제 연동 후에도 그대로다.
 *
 * TODO(홈 담당) v1.1·v1.3 — 이 화면은 아직 예전 H01(팀 하나의 D-day)이다. 홈 스펙 v1.1대로
 * "내 프로젝트 목록"(loadMyTeams)으로 다시 만들고, 카드를 누르면 CurrentProject.set() 한다.
 */
public class HomeFragment extends Fragment {

    private String teamId;
    private String leaderUid = "";
    private final Map<String, String> names = new HashMap<>();

    private ProgressBar progressHome;
    private TextView tvErrorHome;
    private Button btnRetryHome;

    private TextView tvDday;
    private TextView tvProgress;

    private TextView tvEmptyDelay;
    private RecyclerView rvDelayRequests;

    private TextView tvEmptyTasks;
    private RecyclerView rvTasks;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        progressHome = view.findViewById(R.id.progressHome);
        tvErrorHome = view.findViewById(R.id.tvErrorHome);
        btnRetryHome = view.findViewById(R.id.btnRetryHome);

        tvDday = view.findViewById(R.id.tvDday);
        tvProgress = view.findViewById(R.id.tvProgress);

        tvEmptyDelay = view.findViewById(R.id.tvEmptyDelay);
        rvDelayRequests = view.findViewById(R.id.rvDelayRequests);
        rvDelayRequests.setLayoutManager(new LinearLayoutManager(getContext()));

        tvEmptyTasks = view.findViewById(R.id.tvEmptyTasks);
        rvTasks = view.findViewById(R.id.rvTasks);
        rvTasks.setLayoutManager(new LinearLayoutManager(getContext()));

        teamId = CurrentProject.get(requireContext());
        btnRetryHome.setOnClickListener(v -> loadAll());

        loadAll();
    }

    private void loadAll() {
        showLoading();

        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override
            public void onResult(Team team) {
                if (!isAdded()) return;
                bindTeam(team);
                loadNamesThenRest();
            }

            @Override
            public void onError(Exception e) {
                if (isAdded()) showError();
            }
        });
    }

    // 기한 조정 요청에 요청한 사람 이름을 보여 주려면 uid → 이름이 필요하다 (Member.name, v1.4)
    private void loadNamesThenRest() {
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override
            public void onResult(List<Member> members) {
                if (!isAdded()) return;
                names.clear();
                for (Member m : members) names.put(m.uid, m.name);
                loadTasksAndDelays();
            }

            @Override
            public void onError(Exception e) {
                if (isAdded()) showError();
            }
        });
    }

    private void loadTasksAndDelays() {
        String uid = FirestoreRepo.get().currentUid();
        FirestoreRepo.get().loadMyTasks(teamId, uid, new RepoCallback<List<Task>>() {
            @Override
            public void onResult(List<Task> tasks) {
                if (!isAdded()) return;
                bindTasks(tasks);

                FirestoreRepo.get().loadDelayRequests(teamId, new RepoCallback<List<DelayRequest>>() {
                    @Override
                    public void onResult(List<DelayRequest> requests) {
                        if (!isAdded()) return;
                        bindDelayRequests(visibleTo(requests, uid));
                        showContent();
                    }

                    @Override
                    public void onError(Exception e) {
                        if (isAdded()) showError();
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                if (isAdded()) showError();
            }
        });
    }

    private void bindTeam(Team team) {
        leaderUid = team.leaderUid;
        // 마감일 없이 만든 팀도 있다 (계약: dueDate 는 null 이면 마감일 미정)
        if (team.dueDate == null) {
            tvDday.setText(R.string.home_dday_unset);
            tvProgress.setText(getString(R.string.home_team_due_format, team.name, getString(R.string.join_due_unset)));
            return;
        }
        // 남은 날을 내림하면 오늘 밤 마감이 "D-0" 이 아니라 하루 적게 나온다. 날짜 차이로 센다
        java.util.Calendar today = java.util.Calendar.getInstance();
        java.util.Calendar due = java.util.Calendar.getInstance();
        due.setTime(team.dueDate.toDate());
        for (java.util.Calendar c : new java.util.Calendar[]{today, due}) {
            c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0);
            c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0);
        }
        long daysLeft = TimeUnit.MILLISECONDS.toDays(due.getTimeInMillis() - today.getTimeInMillis());
        // 마감이 지나면 "D-−3" 이 아니라 "D+3", 당일은 "D-day" (홈 스펙 F-05)
        if (daysLeft > 0) tvDday.setText(getString(R.string.home_dday_format, daysLeft));
        else if (daysLeft == 0) tvDday.setText(R.string.home_dday_today);
        else tvDday.setText(getString(R.string.home_dday_over, -daysLeft));
        tvProgress.setText(getString(R.string.home_team_due_format, team.name,
                DateFormat.format(getString(R.string.date_format_md), team.dueDate.toDate())));
    }

    /** "팀장에게만" 요청은 팀장과 보낸 사람만 본다 (계약 5절, 대화 탭과 같은 규칙) */
    private List<DelayRequest> visibleTo(List<DelayRequest> all, String uid) {
        List<DelayRequest> out = new java.util.ArrayList<>();
        for (DelayRequest d : all) {
            if (!"팀장에게만".equals(d.scope) || uid.equals(d.requesterUid) || uid.equals(leaderUid)) out.add(d);
        }
        return out;
    }

    private void bindTasks(List<Task> tasks) {
        if (tasks.isEmpty()) {
            tvEmptyTasks.setVisibility(View.VISIBLE);
            rvTasks.setVisibility(View.GONE);
        } else {
            tvEmptyTasks.setVisibility(View.GONE);
            rvTasks.setVisibility(View.VISIBLE);
            rvTasks.setAdapter(new TaskRowAdapter(tasks).setOnTaskClick(t ->
                    startActivity(DelayRequestActivity.intent(requireContext(), teamId, t.taskId))));
        }
    }

    private void bindDelayRequests(List<DelayRequest> requests) {
        if (requests.isEmpty()) {
            tvEmptyDelay.setVisibility(View.VISIBLE);
            rvDelayRequests.setVisibility(View.GONE);
        } else {
            tvEmptyDelay.setVisibility(View.GONE);
            rvDelayRequests.setVisibility(View.VISIBLE);
            rvDelayRequests.setAdapter(new DelayRequestRowAdapter(requests, names));
        }
    }

    private void showLoading() {
        progressHome.setVisibility(View.VISIBLE);
        tvErrorHome.setVisibility(View.GONE);
        btnRetryHome.setVisibility(View.GONE);
    }

    private void showContent() {
        progressHome.setVisibility(View.GONE);
        tvErrorHome.setVisibility(View.GONE);
        btnRetryHome.setVisibility(View.GONE);
    }

    private void showError() {
        progressHome.setVisibility(View.GONE);
        tvErrorHome.setVisibility(View.VISIBLE);
        btnRetryHome.setVisibility(View.VISIBLE);
    }
}
