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
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

// 담당: 아이게림 — 세그 4개: 나누기(S-08) · 업무량(S-09) · 진행(S-09b) · 팀장(S-05). 연결(H04)은 안 만든다 (v1.3)
public class RoleFragment extends Fragment {

    private static final int SEG_SPLIT = 0;
    private static final int SEG_WORKLOAD = 1;
    private static final int SEG_PROGRESS = 2;
    private static final int SEG_LEADER = 3;

    private TextView tvProjectName;
    private TextView[] segs;
    private FrameLayout flRoleContent;

    private int current = SEG_SPLIT;
    private SplitTabView split;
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
                view.findViewById(R.id.tvSegWorkload),
                view.findViewById(R.id.tvSegProgress),
                view.findViewById(R.id.tvSegLeader)
        };
        for (int i = 0; i < segs.length; i++) {
            final int seg = i;
            segs[i].setOnClickListener(v -> selectSegment(seg));
        }

        loadProjectName();
        selectSegment(SEG_SPLIT);   // 처음 열면 나누기
    }

    @Override
    public void onResume() {
        super.onResume();
        if (firstResume) { firstResume = false; return; }
        // 다른 화면에서 바뀐 것이 보이도록 다시 읽는다 (E-8)
        if (current == SEG_SPLIT && split != null) split.load();
    }

    private void loadProjectName() {
        String teamId = CurrentProject.get(requireContext());
        if (teamId.isEmpty()) { tvProjectName.setText(""); return; }
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override
            public void onResult(Team team) {
                if (isAdded()) tvProjectName.setText(team.name);
            }

            @Override
            public void onError(Exception e) {
                if (isAdded()) tvProjectName.setText("");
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
        flRoleContent.removeAllViews();
        split = null;
        if (seg == SEG_SPLIT) {
            split = new SplitTabView(this, flRoleContent);
            split.load();
        } else {
            // TODO(아이게림) S3 — 업무량(S-09) · 진행(S-09b) · 팀장(S-05)
            TextView wip = new TextView(requireContext(), null, 0, R.style.Text_Body);
            wip.setText(R.string.placeholder_wip);
            wip.setTextColor(ContextCompat.getColor(requireContext(), R.color.sub));
            int pad = Ui.dp(requireContext(), 16);
            wip.setPadding(pad, pad, pad, pad);
            flRoleContent.addView(wip);
        }
    }
}
