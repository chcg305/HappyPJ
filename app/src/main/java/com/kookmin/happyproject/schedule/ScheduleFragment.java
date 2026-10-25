package com.kookmin.happyproject.schedule;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;

// 담당: 망다흐바야르 — 일정(S-06), 회의 시간 맞추기(S-07). 스펙: docs/PRD/03_모듈_스펙/망다흐바야르/일정.md
public class ScheduleFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_schedule, container, false);
    }
}
