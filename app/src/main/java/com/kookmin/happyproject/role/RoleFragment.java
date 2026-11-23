package com.kookmin.happyproject.role;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.TaskEdit;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.List;

// 담당: 아이게림 — 할당 탭. 세그 3개: 업무(S-08) · 역할(S-05, v1.5 팀장 투표 대신) · 크레딧(v1.7, 업무량 · 진행을 합쳐 대신)
public class RoleFragment extends Fragment {

    /** 세그 화면 하나. 열 때 · 탭으로 돌아올 때 다시 읽는다 (E-8) */
    interface Tab {
        void load();
        void dispose();
    }

    // 세그: 업무 · 역할 · 크레딧 (v1.7 — 업무량 · 진행은 크레딧 하나로 합쳤다)
    private static final int SEG_SPLIT = 0;
    private static final int SEG_ROLES = 1;
    private static final int SEG_CREDIT = 2;

    private TextView tvProjectName;
    private TextView[] segs;
    private FrameLayout flRoleContent;
    // 팀장에게만 보이는 [♚ 팀장 메뉴] (v1.6)
    private View llLeaderMenu;
    private TextView tvLeaderBadge;

    private int current = SEG_SPLIT;
    private Tab tab;
    private String shownProject = "";
    private com.kookmin.happyproject.data.Subscription selectionWatch;
    private int menuGeneration;
    private int nameGeneration;
    // onViewCreated 바로 뒤의 첫 onResume 에서 또 읽지 않게 한다
    private boolean firstResume = true;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_role, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        tvProjectName = view.findViewById(R.id.tvProjectName);
        flRoleContent = view.findViewById(R.id.flRoleContent);
        segs = new TextView[]{
                view.findViewById(R.id.tvSegSplit),
                view.findViewById(R.id.tvSegLeader),
                view.findViewById(R.id.tvSegCredit)
        };
        for (int i = 0; i < segs.length; i++) {
            final int seg = i;
            segs[i].setOnClickListener(v -> selectSegment(seg));
        }

        llLeaderMenu = view.findViewById(R.id.llLeaderMenu);
        tvLeaderBadge = view.findViewById(R.id.tvLeaderBadge);
        llLeaderMenu.setOnClickListener(v -> openLeaderMenu());

        firstResume = true;
        shownProject = CurrentProject.get(requireContext());
        loadProjectName();
        selectSegment(SEG_SPLIT);   // 처음 열면 나누기
    }

    @Override public void onStart() {
        super.onStart();
        selectionWatch = CurrentProject.watch(requireContext(), this::refreshProject);
        refreshProject();
    }

    @Override public void onStop() {
        if (selectionWatch != null) { selectionWatch.remove(); selectionWatch = null; }
        super.onStop();
    }

    private void refreshProject() {
        if (!isAdded() || flRoleContent == null) return;
        String selected = CurrentProject.get(requireContext());
        if (selected.equals(shownProject)) return;
        shownProject = selected;
        setLeaderState(false, 0);
        loadProjectName();
        selectSegment(current);
    }

    @Override public void onDestroyView() {
        if (tab != null) { tab.dispose(); tab = null; }
        menuGeneration++;
        nameGeneration++;
        tvProjectName = null;
        llLeaderMenu = null;
        tvLeaderBadge = null;
        flRoleContent = null;
        segs = null;
        super.onDestroyView();
    }

    private boolean currentProject(String teamId) {
        return isAdded() && flRoleContent != null && teamId.equals(CurrentProject.get(requireContext()));
    }

    private boolean currentMenu(String teamId, int gen) {
        return gen == menuGeneration && currentProject(teamId);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (firstResume) { firstResume = false; return; }
        // 다른 화면에서 바뀐 것이 보이도록 다시 읽는다 (E-8)
        if (tab != null) tab.load();
        refreshLeaderMenu();
    }

    // ───────────────────────── 팀장 메뉴 (v1.6) ─────────────────────────

    /** 내가 팀장인지와 기다리는 수정 요청 수를 다시 읽어 알약 버튼에 반영한다. 못 읽으면 지금 모습 그대로 둔다 */
    void refreshLeaderMenu() {
        if (!isAdded() || flRoleContent == null) return;
        final int gen = ++menuGeneration;
        String teamId = CurrentProject.get(requireContext());
        if (teamId.isEmpty()) { setLeaderState(false, 0); return; }
        String me = FirestoreRepo.get().currentUid();
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override
            public void onResult(List<Member> members) {
                if (!currentMenu(teamId, gen)) return;
                boolean leader = false;
                for (Member m : members) if (Ui.isLeader(m) && m.uid.equals(me)) leader = true;
                if (!leader) { setLeaderState(false, 0); return; }
                FirestoreRepo.get().loadTaskEdits(teamId, new RepoCallback<List<TaskEdit>>() {
                    @Override public void onResult(List<TaskEdit> edits) { countDifficulties(teamId, edits.size(), gen); }
                    @Override public void onError(Exception e)           { countDifficulties(teamId, 0, gen); }
                });
            }

            @Override
            public void onError(Exception e) { }
        });
    }

    // 알약 숫자에는 승인을 기다리는 난이도도 센다 — 팀장 메뉴의 "기다리는 요청"과 같은 숫자가 되게 (v1.8).
    // 업무나 팀을 못 읽으면 수정 요청 수만 보인다
    private void countDifficulties(String teamId, int edits, int gen) {
        if (!currentMenu(teamId, gen)) return;
        FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<com.kookmin.happyproject.model.Task>>() {
            @Override
            public void onResult(List<com.kookmin.happyproject.model.Task> tasks) {
                if (!currentMenu(teamId, gen)) return;
                FirestoreRepo.get().loadTeam(teamId, new RepoCallback<com.kookmin.happyproject.model.Team>() {
                    @Override public void onResult(com.kookmin.happyproject.model.Team team) {
                        if (!currentMenu(teamId, gen)) return;
                        setLeaderState(true, edits + CreditScore.waitingDifficulty(tasks, team).size());
                    }
                    @Override public void onError(Exception e) { if (currentMenu(teamId, gen)) setLeaderState(true, edits); }
                });
            }

            @Override public void onError(Exception e) { if (currentMenu(teamId, gen)) setLeaderState(true, edits); }
        });
    }

    /** 세그 화면이 이미 읽은 값을 알려 줄 때도 쓴다 — 승인 · 거절 뒤 숫자가 바로 맞게 */
    void setLeaderState(boolean leader, int pending) {
        if (!isAdded() || llLeaderMenu == null) return;
        llLeaderMenu.setVisibility(leader ? View.VISIBLE : View.GONE);
        tvLeaderBadge.setVisibility(leader && pending > 0 ? View.VISIBLE : View.GONE);
        tvLeaderBadge.setText(String.valueOf(pending));
    }

    private void openLeaderMenu() {
        String teamId = CurrentProject.get(requireContext());
        if (teamId.isEmpty()) return;
        // 시트에서 무엇이 바뀌었으면 닫힐 때 아래 화면과 알약을 다시 읽는다
        new LeaderMenuSheet(this, teamId, () -> {
            if (!currentProject(teamId)) return;
            if (tab != null) tab.load();
            refreshLeaderMenu();
        }).show();
    }

    private void loadProjectName() {
        final int gen = ++nameGeneration;
        String teamId = CurrentProject.get(requireContext());
        if (teamId.isEmpty()) { tvProjectName.setText(""); return; }
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override
            public void onResult(Team team) {
                if (gen == nameGeneration && currentProject(teamId)) tvProjectName.setText(team == null ? "" : team.name);
            }

            @Override
            public void onError(Exception e) {
                if (gen == nameGeneration && currentProject(teamId)) tvProjectName.setText("");
            }
        });
    }

    private void selectSegment(int seg) {
        current = seg;
        for (int i = 0; i < segs.length; i++) {
            boolean on = i == seg;
            segs[i].setSelected(on);
            segs[i].setTextColor(ContextCompat.getColor(requireContext(), on ? R.color.ink : R.color.sub));
            segs[i].setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }

        // 세그를 바꾸면 새로 그린다. 나누기의 NEW 표시도 함께 지워진다 (F-05)
        if (tab != null) tab.dispose();
        flRoleContent.removeAllViews();
        if (seg == SEG_CREDIT) tab = new CreditTabView(this, flRoleContent);
        else if (seg == SEG_ROLES) tab = new RolesTabView(this, flRoleContent);
        else tab = new SplitTabView(this, flRoleContent);
        tab.load();
        refreshLeaderMenu();
    }
}
