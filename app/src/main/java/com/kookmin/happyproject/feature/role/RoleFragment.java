package com.kookmin.happyproject.feature.role;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.core.data.Repos;
import com.kookmin.happyproject.core.data.RoleRepository;
import com.kookmin.happyproject.core.data.Session;
import com.kookmin.happyproject.core.model.Member;
import com.kookmin.happyproject.core.model.Task;

import java.util.List;

/**
 * 역할 — 업무 나누기 · 업무량 · 팀장 뽑기.   담당 : (이름을 적으세요)
 *
 * 지금은 뼈대다. 탭 세 개의 틀과 목록 그리기만 되어 있다.
 *
 * 해야 할 일
 *   1. RoleLocalRepository 를 만들어 RoleRepository 를 구현한다
 *   2. Repos 의 role() 한 줄을 그 구현으로 바꾼다
 *   3. 아래 TODO 를 채운다. 업무를 직접 만드는 기능이 특히 중요하다
 *
 * 화면 계약은 docs/모듈_계약/역할.md 를 본다.
 */
public class RoleFragment extends Fragment {

    private View root;
    private int tab = 0;      // 0 나누기 · 1 업무량 · 2 팀장

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle saved) {
        root = inflater.inflate(R.layout.fragment_role, parent, false);

        root.findViewById(R.id.tab0).setOnClickListener(v -> { tab = 0; load(); });
        root.findViewById(R.id.tab1).setOnClickListener(v -> { tab = 1; load(); });
        root.findViewById(R.id.tab2).setOnClickListener(v -> { tab = 2; load(); });

        // TODO(역할 담당) 업무를 직접 만드는 버튼을 넣는다
        //   제목 · 단계 · 예상 시간을 받아 repo.addTask() 를 부른다
        //   팀마다 할 일이 다르므로 템플릿이 준 업무만으로는 모자란다
        root.findViewById(R.id.btnAddTask).setOnClickListener(v ->
                Toast.makeText(getContext(), "업무 직접 추가는 아직 안 만들었어요", Toast.LENGTH_SHORT).show());

        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        paintTabs();
        LinearLayout box = root.findViewById(R.id.boxContent);
        box.removeAllViews();

        if (tab == 0) divide(box);
        else if (tab == 1) workload(box);
        else leader(box);
    }

    /** 탭 세 개 중 고른 것만 진하게 */
    private void paintTabs() {
        int[] ids = {R.id.tab0, R.id.tab1, R.id.tab2};
        for (int i = 0; i < ids.length; i++) {
            TextView tv = root.findViewById(ids[i]);
            tv.setTextColor(ContextCompat.getColor(requireContext(),
                    i == tab ? R.color.primary : R.color.muted));
        }
    }

    private void divide(LinearLayout box) {
        RoleRepository repo = Repos.role(requireContext());
        long teamId = Session.teamId(requireContext());

        List<Task> free = repo.unassignedTasks(teamId);
        box.addView(heading(free.isEmpty() ? "모든 업무에 담당자가 있어요" : "주인 없는 업무"));

        for (Task t : free) {
            box.addView(row(t.title, t.phase + " · 약 " + t.estHours + "시간"));
            // TODO(역할 담당) 줄마다 가져가기 버튼을 붙이고 repo.take() 를 부른다
            //   가져가서 내 시간이 넘치면 그 자리에서 알려 준다
        }

        box.addView(heading("내가 맡은 업무"));
        for (Task t : repo.myTasks(teamId, Session.uid(requireContext()))) {
            box.addView(row(t.title, t.phase + " · 약 " + t.estHours + "시간"));
            // TODO(역할 담당) 놓기 버튼을 붙이고 repo.drop() 을 부른다
        }
    }

    private void workload(LinearLayout box) {
        box.addView(heading("사람별 맡은 시간"));
        for (Member m : Repos.role(requireContext()).workloads(Session.teamId(requireContext()))) {
            String role = m.roleName == null || m.roleName.isEmpty() ? "역할 미정" : m.roleName;
            box.addView(row(m.name + "  ·  " + role,
                    m.assignedHours + " / " + m.weeklyHours + "시간"));
            // TODO(역할 담당) 시간 막대를 그린다. 넘치면 빨강으로
            // TODO(역할 담당) 역할 이름을 눌러 고칠 수 있게 한다 (repo.setRoleName)
        }
    }

    private void leader(LinearLayout box) {
        RoleRepository repo = Repos.role(requireContext());
        long teamId = Session.teamId(requireContext());

        box.addView(heading("팀장 뽑기"));
        for (Member m : repo.workloads(teamId)) {
            box.addView(row(m.name, repo.voteCount(teamId, m.uid) + "표"));
            // TODO(역할 담당) 투표 버튼을 붙이고 repo.vote() 를 부른다
            //   한 사람이 한 표만 넣게 하고, 바꿔 찍을 수 있게 한다
        }
        // TODO(역할 담당) 확정 버튼을 넣는다. repo.confirmLeader() 를 부르고 소식에 남긴다
    }

    // ───────── 그리기 도우미 ─────────

    private TextView heading(String text) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextSize(16);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.ink));
        tv.setPadding(0, dp(18), 0, dp(8));
        return tv;
    }

    private View row(String title, String sub) {
        View v = LayoutInflater.from(getContext()).inflate(R.layout.item_task, null);
        ((TextView) v.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) v.findViewById(R.id.tvSub)).setText(sub);
        return v;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
}
