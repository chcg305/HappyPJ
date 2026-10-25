package com.kookmin.happyproject.model;

public class Member {
    public String uid;
    public String role;      // "팀장" | "팀원"
    public String roleName;  // 팀이 직접 적는 역할 이름 (예: "조사"). 비면 "" (v1.4)
    public int weeklyHours;
    public String name;              // 팀에 들어올 때 users에서 복사한다. 이름 바꾸기 기능이 없어 따로 맞출 일이 없다 (v1.4)
    public String color;

    public Member() {}
}
