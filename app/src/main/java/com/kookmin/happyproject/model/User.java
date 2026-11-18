package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.List;

public class User {
    public String uid;
    public String name;
    public String email;
    public String color;
    public Timestamp createdAt;
    public int createdCount;         // 내가 만든 프로젝트 수. 나가도 줄지 않는다 (만들기 한도용)
    public List<String> teamIds;     // 내가 속한 팀. members와 함께 고친다 (마스터 8.4)

    public User() {}
}
