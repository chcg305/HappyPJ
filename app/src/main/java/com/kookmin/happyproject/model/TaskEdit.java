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
    public Timestamp dueDate;               // null = 마감 없음
    public Timestamp createdAt;

    public TaskEdit() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요
}
