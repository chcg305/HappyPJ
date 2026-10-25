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
    public List<String> phases;      // 단계 목록의 정본. 팀이 새 단계를 더할 수 있다 (v1.3)

    public Team() {}
}
