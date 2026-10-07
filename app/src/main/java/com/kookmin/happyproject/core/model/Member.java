package com.kookmin.happyproject.core.model;

/** 팀에 속한 사람. User 에 팀 안에서의 정보가 붙은 것 */
public class Member {
    public long uid;
    public String name;
    public String color;
    public String role;        // 팀장 | 팀원 (담당 역할 이름은 roleName)
    public String roleName;    // 기획 · 개발 처럼 팀이 직접 적는 역할 (비어 있을 수 있다)
    public int weeklyHours;    // 이번 주에 쓸 수 있는 시간
    public int assignedHours;  // 지금 맡은 시간 합
    public long votedFor;      // 팀장 투표에서 내가 찍은 사람 (0 이면 아직)

    public Member() {}
}
