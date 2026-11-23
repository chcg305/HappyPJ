package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.List;

// users 문서에는 팀장이 프로젝트를 지울 때 서버 규칙 확인용으로 남기는 removedFrom 처럼 화면이 쓰지 않는 값도 있다.
// 읽을 때마다 경고가 남지 않게 모델에 없는 값은 조용히 넘긴다.
@com.google.firebase.firestore.IgnoreExtraProperties
public class User {
    public String uid;
    public String name;
    public String email;
    public String color;
    public Timestamp createdAt;
    public int createdCount;         // 이전 버전 호환 필드. 생성 횟수 한도에는 쓰지 않고 갱신하지 않는다
    public List<String> teamIds;     // 내가 속한 팀. members와 함께 고친다 (마스터 8.4)

    public Timestamp agreedAt;       // 가입할 때 필수 동의를 받은 시각
    public String termsVersion;
    public boolean over14;

    public User() {}
}
