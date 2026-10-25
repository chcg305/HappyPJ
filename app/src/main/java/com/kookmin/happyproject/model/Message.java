package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

// 대화 탭 메시지. 글만 흐른다 — 파일은 문서 탭, 일정은 일정 탭이 맡는다 (마스터 v1.2)
public class Message {
    public String msgId;
    public String senderUid;
    public String body;
    public Timestamp createdAt;

    public Message() {}     // Firestore 자동 변환에 반드시 필요 — 지우지 마세요
}
