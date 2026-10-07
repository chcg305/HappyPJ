package com.kookmin.happyproject.core.model;

/** 팀 하나. template 에 따라 단계와 제출 칸이 자동으로 만들어진다 */
public class Team {
    public long teamId;
    public long leaderUid;    // 0 이면 아직 팀장을 안 뽑은 상태
    public String name;
    public String inviteCode; // 여섯 자리
    public String dueDate;
    public String template;   // 중간발표 | 최종발표 | 직접 만들기

    public Team() {}
}
