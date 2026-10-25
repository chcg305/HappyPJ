package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.List;

public class DelayRequest {
    public String reqId;
    public String taskId;
    public String requesterUid;
    public Timestamp oldDue;
    public Timestamp newDue;
    public String reason;        // 선택 입력
    public List<String> acks;
    public String scope;             // "팀 전체" | "팀장에게만" (v1.4)
    public Timestamp createdAt;      // 대화 흐름 안에서 순서를 정한다 (v1.4)

    public DelayRequest() {}
}
