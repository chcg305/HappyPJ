package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.List;

public class Task {
    public String taskId, title, phase, assigneeUid, status;   // status: 대기 | 진행 | 완료
    public String priority;          // "높음" | "보통" | "낮음" (v1.3)
    public int estHours;
    public String detail;            // 해야 할 일을 글로 적어 둔 것 (v1.7). 없으면 null
    public boolean confirmed;        // 팀장이 확정하면 true — 확정된 업무는 되돌릴 수 없고 수정 요청으로만 바꾼다 (v1.7)
    public Timestamp dueDate;
    public List<String> dependsOn;

    public Task() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요
}
