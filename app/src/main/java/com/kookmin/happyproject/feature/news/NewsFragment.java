package com.kookmin.happyproject.feature.news;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.core.data.NewsRepository;
import com.kookmin.happyproject.core.data.Repos;
import com.kookmin.happyproject.core.data.Session;
import com.kookmin.happyproject.core.model.NewsItem;

import java.util.List;

/**
 * 소식 — 일정과 자료에 관한 일만 모인다.   담당 : (이름을 적으세요)
 *
 * 지금은 뼈대다. 피드를 늘어놓는 것까지만 되어 있다.
 *
 * 해야 할 일
 *   1. NewsLocalRepository 를 만들어 NewsRepository 를 구현한다
 *   2. Repos 의 news() 한 줄을 그 구현으로 바꾼다
 *   3. DelayRequestActivity 를 만든다. 기한 조정은 설문에서 나온 핵심 기능이다
 *      사유는 고르지 않아도 보낼 수 있어야 한다 (말하기 어려웠다는 응답이 많았다)
 *
 * 화면 계약은 docs/모듈_계약/소식.md 를 본다.
 */
public class NewsFragment extends Fragment {

    private View root;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle saved) {
        root = inflater.inflate(R.layout.fragment_news, parent, false);
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        NewsRepository repo = Repos.news(requireContext());
        List<NewsItem> feed = repo.feed(Session.teamId(requireContext()));

        LinearLayout box = root.findViewById(R.id.boxFeed);
        box.removeAllViews();

        root.findViewById(R.id.tvEmpty).setVisibility(feed.isEmpty() ? View.VISIBLE : View.GONE);

        for (NewsItem n : feed) {
            View row = LayoutInflater.from(getContext()).inflate(R.layout.item_task, box, false);
            ((TextView) row.findViewById(R.id.tvTitle)).setText(n.title);
            ((TextView) row.findViewById(R.id.tvSub)).setText(
                    n.body == null || n.body.isEmpty() ? n.createdAt : n.body + "  ·  " + n.createdAt);
            box.addView(row);

            // TODO(소식 담당) 종류(문서등록 · 회의확정 · 기한조정)마다 색이나 아이콘을 다르게 한다
            // TODO(소식 담당) 기한조정 소식은 눌러서 수락 · 거절할 수 있게 한다
        }
    }
}
