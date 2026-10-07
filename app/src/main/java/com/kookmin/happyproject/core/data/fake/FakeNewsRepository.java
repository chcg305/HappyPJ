package com.kookmin.happyproject.core.data.fake;

import com.kookmin.happyproject.core.data.NewsRepository;
import com.kookmin.happyproject.core.model.NewsItem;

import java.util.List;

/** 소식 담당자가 실제 구현을 만들 때까지 화면을 띄워 주는 가짜 */
public class FakeNewsRepository implements NewsRepository {

    @Override public List<NewsItem> feed(long teamId) { return SampleData.news(); }
    @Override public void post(long teamId, String type, String title, String body) { }
    @Override
    public void requestDelay(long teamId, long taskId, long uid, String newDate, String reason) { }
}
