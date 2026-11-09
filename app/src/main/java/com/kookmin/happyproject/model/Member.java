package com.kookmin.happyproject.model;

public class Member {
    public String uid;
    public String role;      // "팀장" | "팀원"
    public String roleName;  // 내가 적는 한 줄 역할 (예: "발표 자료 · 디자인"). 비면 "" (v1.4, 역할 섹션 v1.5)
    public String roleDetail; // 내가 맡은 일을 자세히 — 할당 탭 역할 섹션의 [자세히]. 비면 "" (v1.5)
    public int weeklyHours;
    public String name;              // 팀에 들어올 때 users에서 복사한다. 이름 바꾸기 기능이 없어 따로 맞출 일이 없다 (v1.4)
    public String color;

    public Member() {}
}
