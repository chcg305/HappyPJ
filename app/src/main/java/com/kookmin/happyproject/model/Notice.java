package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.List;

public class Notice {
    public String noticeId;
    public String teamId;    // 알림함은 여러 팀의 소식을 섞어 보여 주므로 필요하다 (v1.4)
    public String type;      // "지연요청" | "회의확정" | "문서등록" | "팀장확정" | "수정요청" | "수정승인" | "수정거절" | "담당해제" (v1.6)
    public String targetUid;
    public String senderUid; // 소식을 일으킨 사람. 알림함 아바타에 쓴다 (v1.4)
    public String refId;     // 관련 문서 ID. 지연요청이면 reqId — 알림함에서 그 자리 [괜찮아요]에 필요하다 (v1.4)
    public String body;
    public List<String> readBy; // 읽은 사람 uid. 팀 전체 소식은 모두가 한 문서를 보므로 읽음을 사람별로 둔다 (v1.4)
    public Timestamp createdAt;

    // 서버 쿼리가 비공개 본문을 내려받기 전에 거르기 위한 범위다. 옛 문서는 README의 이행으로 채운다.
    public String audience;
    public Timestamp updatedAt;

    public Notice() {}
}
