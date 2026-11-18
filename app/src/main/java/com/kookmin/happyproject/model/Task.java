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
    // 난이도 1(하) · 2(중) · 3(상). null 이면 빈 값 — 기여도 점수는 "중"으로 센다 (v1.8, 11/16)
    public Integer difficulty;
    // 팀장이 난이도를 승인했나. false 인 동안은 적힌 난이도 대신 "중"으로 센다. 업무 확정(confirmed)과는 다른 것이다 (v1.8)
    public boolean difficultyApproved;
    public String createdByUid;      // 업무를 만든 사람. 옛 업무는 null (v1.8)
    public String difficultyByUid;   // 지금 난이도를 적은 사람. 팀장이 승인 · 거절하면 이 사람에게 소식이 간다 (v1.8)

    public static final int DIFFICULTY_LOW = 1, DIFFICULTY_MID = 2, DIFFICULTY_HIGH = 3;

    public Task() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요
}
