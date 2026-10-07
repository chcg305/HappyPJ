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

    public DelayRequest() {}
}
