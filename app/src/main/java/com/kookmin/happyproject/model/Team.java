package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.List;

public class Team {
    public String teamId;
    public String name;
    public String leaderUid;
    public String inviteCode;
    public Timestamp dueDate;
    public String template;
    public String plan;              // 한도 표를 고르는 값. 없으면 free (data/Limits)
    public int memberCount;          // 인원 한도 확인용. 없는 옛 팀은 0 이라 members 를 직접 센다
    public List<String> phases;      // 단계 목록의 정본. 팀이 새 단계를 더할 수 있다 (v1.3)

    public Team() {}
}
