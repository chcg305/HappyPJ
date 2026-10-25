package com.kookmin.happyproject.doc;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;

// 담당: 이슬롬벡 — 제출판 · 미배치 줄(S-11), 칸 추천(S-12). 스펙: docs/PRD/03_모듈_스펙/이슬롬벡/문서.md
public class DocFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_doc, container, false);
    }
}
