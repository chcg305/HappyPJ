package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

public class Notice {
    public String noticeId;
    public String type;      // "지연요청" | "회의확정" | "문서등록"
    public String targetUid;
    public String body;
    public Timestamp readAt; // null이면 안 읽음

    public Notice() {}
}
