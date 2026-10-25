package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.List;

public class Task {
    public String taskId, title, phase, assigneeUid, status;   // status: 대기 | 진행 | 완료
    public String priority;          // "높음" | "보통" | "낮음" (v1.3)
    public int estHours;
    public Timestamp dueDate;
    public List<String> dependsOn;

    public Task() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요
}
