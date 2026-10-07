package com.kookmin.happyproject.core.model;

/** 소식 피드 한 줄 */
public class NewsItem {
    public long newsId;
    public String type;      // 문서등록 | 회의확정 | 기한조정
    public String title;
    public String body;
    public String createdAt;

    public NewsItem() {}
}
