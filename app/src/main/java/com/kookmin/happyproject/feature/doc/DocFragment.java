package com.kookmin.happyproject.feature.doc;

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
import com.kookmin.happyproject.core.data.DocRepository;
import com.kookmin.happyproject.core.data.Repos;
import com.kookmin.happyproject.core.data.Session;
import com.kookmin.happyproject.core.model.DocSlot;

import java.util.List;

/**
 * 문서 — 제출 칸 채우기.   담당 : (이름을 적으세요)
 *
 * 지금은 뼈대다. 단계별로 칸을 늘어놓는 것까지만 되어 있다.
 *
 * 해야 할 일
 *   1. DocLocalRepository 를 만들어 DocRepository 를 구현한다
 *   2. Repos 의 doc() 한 줄을 그 구현으로 바꾼다
 *   3. 아래 TODO 를 채운다
 *
 * 화면 계약은 docs/모듈_계약/문서.md 를 본다.
 */
public class DocFragment extends Fragment {

    private View root;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle saved) {
        root = inflater.inflate(R.layout.fragment_doc, parent, false);
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        DocRepository repo = Repos.doc(requireContext());
        List<DocSlot> slots = repo.slots(Session.teamId(requireContext()));

        int filled = 0;
        for (DocSlot s : slots) if (s.isFilled()) filled++;
        ((TextView) root.findViewById(R.id.tvCount))
                .setText(slots.size() + "칸 중 " + filled + "칸 채웠어요");

        LinearLayout box = root.findViewById(R.id.boxSlots);
        box.removeAllViews();

        String lastPhase = null;
        for (DocSlot s : slots) {
            if (!s.phase.equals(lastPhase)) {
                box.addView(phaseLabel(s.phase));
                lastPhase = s.phase;
            }

            View row = LayoutInflater.from(getContext()).inflate(R.layout.item_task, box, false);
            ((TextView) row.findViewById(R.id.tvTitle)).setText(s.title);
            ((TextView) row.findViewById(R.id.tvSub)).setText(s.isFilled()
                    ? "올림 · " + (s.filledByName == null ? "" : s.filledByName)
                    : "아직 비어 있어요");

            // TODO(문서 담당) 칸을 누르면 링크를 넣는 창을 띄우고 repo.setLink() 를 부른다
            //   이미 링크가 있으면 열기 · 바꾸기 · 비우기를 고를 수 있게 한다
            row.setOnClickListener(v ->
                    Toast.makeText(getContext(), "링크 넣기는 아직 안 만들었어요", Toast.LENGTH_SHORT).show());

            box.addView(row);
        }

        // TODO(문서 담당) 채운 칸과 빈 칸이 한눈에 구분되게 표시한다 (설문에서 나온 요구)
    }

    private TextView phaseLabel(String phase) {
        TextView tv = new TextView(getContext());
        tv.setText(phase);
        tv.setTextSize(12);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.muted));
        tv.setPadding(0, dp(16), 0, dp(6));
        return tv;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
}
