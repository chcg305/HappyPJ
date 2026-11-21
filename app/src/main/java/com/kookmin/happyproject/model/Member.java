package com.kookmin.happyproject.model;

public class Member {
    public String uid;
    public String role;      // "팀장" | "팀원"
    public String roleName;  // 내가 적는 한 줄 역할 (예: "발표 자료 · 디자인"). 비면 "" (v1.4, 역할 섹션 v1.5)
    public String roleDetail; // 내가 맡은 일을 자세히 — 할당 탭 역할 섹션의 [자세히]. 비면 "" (v1.5)
    public int weeklyHours;
    public String name;              // 팀에 들어올 때 users에서 복사한다. 홈 카드에서 프로젝트마다 닉네임으로 바꿀 수 있다 (updateMyName)
    public String color;
    public String joinCode;          // 참여할 때 쓴 초대 코드. 보안 규칙이 "이 팀의 코드가 맞는가"를 확인하는 근거다. 팀을 만든 사람은 비어 있다

    public Member() {}
}
