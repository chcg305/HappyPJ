package com.kookmin.happyproject.feature.schedule;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.core.data.Repos;
import com.kookmin.happyproject.core.data.ScheduleRepository;
import com.kookmin.happyproject.core.data.Session;
import com.kookmin.happyproject.core.model.TimeSlot;

import java.util.List;

/**
 * 일정 — 회의 시간 맞추기.   담당 : (이름을 적으세요)
 *
 * 지금은 뼈대다. 시간표 칸을 그리는 일부터 담당자가 만든다.
 *
 * 해야 할 일
 *   1. ScheduleLocalRepository 를 만들어 ScheduleRepository 를 구현한다
 *   2. Repos 의 schedule() 한 줄을 그 구현으로 바꾼다
 *   3. 아래 TODO 를 채운다
 *
 * 화면 계약은 docs/모듈_계약/일정.md 를 본다.
 */
public class ScheduleFragment extends Fragment {

    private static final String[] DAYS = {"월", "화", "수", "목", "금"};

    private View root;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle saved) {
        root = inflater.inflate(R.layout.fragment_schedule, parent, false);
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
        ScheduleRepository repo = Repos.schedule(requireContext());

        List<TimeSlot> slots = repo.slots(teamId, uid);

        // TODO(일정 담당) 시간표를 그린다
        //   · 월~금 X 10시~17시, 마흔 칸
        //   · 겹친 사람이 많을수록 진한 색 (count 0 이면 회색)
        //   · 내가 칠한 칸(mine)은 테두리로 표시
        //   · 칸을 누르면 repo.toggleMySlot() 을 부르고 다시 그린다
        //   레이아웃의 boxGrid 안에 넣으면 된다

        TimeSlot best = repo.bestSlot(teamId);
        TextView tvBest = root.findViewById(R.id.tvBest);
        tvBest.setText(best == null
                ? "아직 아무도 시간을 칠하지 않았어요"
                : DAYS[best.day] + "요일 " + best.hour + "시  ·  " + best.count + "명이 돼요");

        TimeSlot fixed = repo.confirmedMeeting(teamId);
        ((TextView) root.findViewById(R.id.tvFixed)).setText(fixed == null
                ? "아직 확정된 회의가 없어요"
                : "회의 " + DAYS[fixed.day] + "요일 " + fixed.hour + "시로 정해졌어요");

        // TODO(일정 담당) 확정 버튼을 살린다. 누르면 repo.confirmMeeting() 을 부르고
        //   소식에도 남긴다 (소식 담당자의 NewsRepository.post 를 쓴다)
        root.findViewById(R.id.btnConfirm).setOnClickListener(v ->
                Toast.makeText(getContext(), "회의 확정은 아직 안 만들었어요", Toast.LENGTH_SHORT).show());

        // TODO(일정 담당) 내 마감 목록을 아래에 붙인다
    }
}
