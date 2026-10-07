package com.kookmin.happyproject.feature.home;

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
import com.kookmin.happyproject.core.data.HomeRepository;
import com.kookmin.happyproject.core.data.Repos;
import com.kookmin.happyproject.core.data.Session;
import com.kookmin.happyproject.core.model.Task;
import com.kookmin.happyproject.core.model.Team;

import java.util.List;

/**
 * 홈 — 팀 상태를 한눈에.   담당 : (이름을 적으세요)
 *
 * 지금은 뼈대다. Repos.home() 이 아직 가짜를 내주므로 화면 모양만 맞다.
 *
 * 해야 할 일
 *   1. HomeLocalRepository 를 만들어 HomeRepository 를 구현한다 (SQL 은 여기에)
 *   2. Repos 의 home() 한 줄을 그 구현으로 바꾼다
 *   3. 아래 TODO 를 채운다
 *
 * 화면 계약은 docs/모듈_계약/홈.md 를 본다.
 */
public class HomeFragment extends Fragment {

    private View root;
    private TaskAdapter adapter;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle saved) {
        root = inflater.inflate(R.layout.fragment_home, parent, false);

        RecyclerView rv = root.findViewById(R.id.rvTasks);
        rv.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new TaskAdapter();
        rv.setAdapter(adapter);

        // TODO(홈 담당) 할 일을 누르면 기한 조정 화면으로 보낸다
        //   소식 담당자가 만든 DelayRequestActivity 를 Intent 로 연다
        adapter.setOnTaskClick(task ->
                Toast.makeText(getContext(), "기한 조정 화면은 아직 안 만들었어요", Toast.LENGTH_SHORT).show());

        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        long teamId = Session.teamId(requireContext());
        long uid = Session.uid(requireContext());

        Team team = Repos.team(requireContext()).team(teamId);
        HomeRepository repo = Repos.home(requireContext());
        if (team == null) return;

        ((TextView) root.findViewById(R.id.tvTeamName)).setText(team.name);
        ((TextView) root.findViewById(R.id.tvDueDate)).setText(
                team.dueDate == null || team.dueDate.isEmpty() ? "마감일 미정" : team.dueDate);

        int filled = repo.filledSlotCount(teamId);
        int total = repo.totalSlotCount(teamId);
        ((TextView) root.findViewById(R.id.tvFilled)).setText(filled + " / " + total + "칸");

        int assigned = repo.assignedTaskCount(teamId);
        int tasks = repo.totalTaskCount(teamId);
        int pct = tasks == 0 ? 0 : assigned * 100 / tasks;
        ((ProgressBar) root.findViewById(R.id.progress)).setProgress(pct);
        ((TextView) root.findViewById(R.id.tvProgress))
                .setText(pct + "% 진행 · " + tasks + "개 중 " + assigned + "개 맡음");

        // TODO(홈 담당) 업무가 몰린 사람을 띄운다. 설문에서 1순위로 나온 문제다
        //   누구에게 얼마나 몰렸는지, 어떻게 말을 걸지까지 보여 줘야 한다
        String over = repo.overloadedMemberName(teamId);
        TextView alert = root.findViewById(R.id.tvAlert);
        alert.setVisibility(over == null ? View.GONE : View.VISIBLE);
        if (over != null) alert.setText(over + "님에게 업무가 몰려 있어요");

        // TODO(홈 담당) 팀원 얼굴과 초대 버튼을 넣는다 (TeamInviteActivity 로 간다)

        List<Task> mine = repo.myTasks(teamId, uid);
        adapter.setItems(mine);
        root.findViewById(R.id.tvNoTask).setVisibility(mine.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
