package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

/**
 * 팀장이 수정 요청을 승인 · 거절한 기록. 팀장 메뉴의 "처리 기록"에 보인다 (v1.6).
 * 요청(TaskEdit)은 처리하면 지워지므로, 무엇을 바꾸려 했는지는 처리할 때 글(changes)로 남긴다.
 */
public class TaskEditLog {
    public String logId;
    public String taskId, taskTitle;     // taskTitle 은 처리하던 때의 이름
    public String requesterUid, deciderUid;
    public String result;                // "승인" | "거절"
    public String changes;               // 예: "예상 시간: 2시간 → 3시간" (여러 줄일 수 있다)
    public Timestamp requestedAt, decidedAt;

    public TaskEditLog() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요
}
