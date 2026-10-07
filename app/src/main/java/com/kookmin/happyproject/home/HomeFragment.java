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
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 다른 탭 담당자가 참고할 본보기 화면이다.
 * 패턴: FirestoreRepo에 요청 → 콜백 onResult에서 화면 갱신, onError에서 오류 상태 표시.
 * 지금은 FirestoreRepo가 더미 데이터를 돌려주지만, 호출하는 이 코드는 실제 연동 후에도 그대로다.
 */
public class HomeFragment extends Fragment {

    private static final String DEMO_TEAM_ID = "demo-team";
    private static final String DEMO_UID = "demo-uid";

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

        btnRetryHome.setOnClickListener(v -> loadAll());

        loadAll();
    }

    private void loadAll() {
        showLoading();

        FirestoreRepo.get().loadTeam(DEMO_TEAM_ID, new RepoCallback<Team>() {
            @Override
            public void onResult(Team team) {
                bindTeam(team);
                loadTasksAndDelays();
            }

            @Override
            public void onError(Exception e) {
                showError();
            }
        });
    }

    private void loadTasksAndDelays() {
        FirestoreRepo.get().loadMyTasks(DEMO_TEAM_ID, DEMO_UID, new RepoCallback<List<Task>>() {
            @Override
            public void onResult(List<Task> tasks) {
                bindTasks(tasks);

                FirestoreRepo.get().loadDelayRequests(DEMO_TEAM_ID, new RepoCallback<List<DelayRequest>>() {
                    @Override
                    public void onResult(List<DelayRequest> requests) {
                        bindDelayRequests(requests);
                        showContent();
                    }

                    @Override
                    public void onError(Exception e) {
                        showError();
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                showError();
            }
        });
    }

    private void bindTeam(Team team) {
        long daysLeft = TimeUnit.MILLISECONDS.toDays(
                team.dueDate.toDate().getTime() - System.currentTimeMillis());
        tvDday.setText(getString(R.string.home_dday_format, daysLeft));
        tvProgress.setText(team.name + " · " + DateFormat.format("M월 d일", team.dueDate.toDate()));
    }

    private void bindTasks(List<Task> tasks) {
        if (tasks.isEmpty()) {
            tvEmptyTasks.setVisibility(View.VISIBLE);
            rvTasks.setVisibility(View.GONE);
        } else {
            tvEmptyTasks.setVisibility(View.GONE);
            rvTasks.setVisibility(View.VISIBLE);
            rvTasks.setAdapter(new TaskRowAdapter(tasks));
        }
    }

    private void bindDelayRequests(List<DelayRequest> requests) {
        if (requests.isEmpty()) {
            tvEmptyDelay.setVisibility(View.VISIBLE);
            rvDelayRequests.setVisibility(View.GONE);
        } else {
            tvEmptyDelay.setVisibility(View.GONE);
            rvDelayRequests.setVisibility(View.VISIBLE);
            rvDelayRequests.setAdapter(new DelayRequestRowAdapter(requests));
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
