package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

/**
 * 가져간 업무를 고쳐 달라는 요청. 팀장이 승인해야 업무에 반영된다 (v1.6).
 * 문서 ID 가 taskId 라서 업무 하나에 기다리는 요청은 하나뿐이다. 다시 보내면 앞의 요청을 덮어쓴다.
 */
public class TaskEdit {
    public String taskId;
    public String requesterUid;
    public String title, phase, priority;   // 바꾸고 싶은 값. 안 바꾼 칸에는 지금 값이 그대로 들어 있다
    public int estHours;
    public String detail;                   // 바꾸고 싶은 업무 내용 (v1.7)
    public Integer difficulty;              // 바꾸고 싶은 난이도 1 · 2 · 3. null 이면 난이도는 건드리지 않는다 (v1.8)
    public String kind;                     // "정보수정" | "되돌리기". 비어 있으면 정보수정 (v1.7)
    public Timestamp dueDate;               // null = 마감 없음
    public Timestamp createdAt;

    public static final String KIND_EDIT = "정보수정";
    public static final String KIND_RELEASE = "되돌리기";

    public boolean isRelease() { return KIND_RELEASE.equals(kind); }

    public TaskEdit() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요
}
