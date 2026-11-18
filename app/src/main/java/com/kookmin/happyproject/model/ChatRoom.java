package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.List;

/**
 * 대화 탭의 방 하나 (11/16). "전체" 방은 여기에 없다 — 예전부터 쓰던 teams/{teamId}/messages 를 그대로 쓰는 고정 방이라
 * 문서를 따로 만들지 않는다. 화면은 "전체"를 빈 방 ID("")로 다룬다.
 */
public class ChatRoom {
    public String roomId;
    public String name;
    /** 만든 사람. 이 사람만 방을 지울 수 있다 */
    public String creatorUid;
    /** 들어온 사람. 여기 있는 사람만 글을 쓸 수 있다. 나가기가 없어 늘기만 한다 */
    public List<String> participantUids = new ArrayList<>();
    public Timestamp createdAt;
    /** 지우는 중이면 시각이 들어 있다. 글을 다 지우면 문서도 사라진다. 화면에는 null 인 방만 온다 */
    public Timestamp deletedAt;

    public ChatRoom() {}     // Firestore 자동 변환에 반드시 필요 — 지우지 마세요
}
