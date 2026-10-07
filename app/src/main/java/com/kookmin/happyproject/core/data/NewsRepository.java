package com.kookmin.happyproject.core.data;

import com.kookmin.happyproject.core.model.NewsItem;

import java.util.List;

/**
 * 소식 피드.  담당 : 소식 담당자
 *
 * 화면 : NewsFragment, DelayRequestActivity
 * 돌려주는 순서 : 최신이 위
 * 비어 있을 때 : "아직 소식이 없어요"
 * 이번 단계에서 하지 않는 것 : 푸시 알림, 읽음 표시
 */
public interface NewsRepository {

    /** 팀의 소식. 최신 순 */
    List<NewsItem> feed(long teamId);

    /** 소식을 남긴다 */
    void post(long teamId, String type, String title, String body);

    /** 기한 조정을 요청한다. 사유는 비어 있을 수 있다 */
    void requestDelay(long teamId, long taskId, long uid, String newDate, String reason);
}
