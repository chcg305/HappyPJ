package com.kookmin.happyproject.core.model;

/** 업무 하나 */
public class Task {
    public long taskId;
    public String title;
    public String phase;        // 기획 | 조사 | 설계 | 구현 | 발표
    public int estHours;        // 예상 시간
    public long assigneeUid;    // 0 이면 아직 주인 없음
    public String assigneeName;
    public String assigneeColor;
    public String dueDate;
    public String status;       // 대기 | 진행 | 완료

    public Task() {}
}
