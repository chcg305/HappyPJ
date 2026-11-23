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

    // 서버 쿼리가 비공개 본문을 내려받기 전에 거르기 위한 범위다. 옛 문서는 README의 이행으로 채운다.
    public String audience;
    public String noticeId;      // 확인 때 소식 목록을 다시 읽지 않고 연결 문서 하나를 갱신한다

    public DelayRequest() {}
}
