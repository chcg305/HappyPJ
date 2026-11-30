package com.kookmin.happyproject.data;

/**
 * 사용 한도 한 곳. 무제한을 막으려는 "안전선"이라 일부러 넉넉하게 잡았다 (11/16 결정).
 *
 * 나중에 유료 플랜을 넣으면 아래 표에 줄만 더한다. 프로젝트 문서의 plan 필드(없으면 free)가 어느 줄을 쓸지 정한다.
 * 한도가 프로젝트마다 다른 것(인원 · 업무 · 대화)은 프로젝트의 plan 으로, "내가 참여 · 만들 수 있는 프로젝트 수"는
 * 지금은 free 로 고정이다 (사용자 단위 plan 은 필요해질 때 users 문서에 plan 을 더한다).
 *
 * 주의: strings_limits.xml 의 안내 글에도 같은 숫자가 적혀 있다. 숫자를 바꾸면 거기도 함께 고친다.
 * 보안 규칙(firestore.rules)을 쓸 때도 같은 숫자를 맞춘다. 규칙은 앱 코드를 읽을 수 없다.
 */
public final class Limits {

    public static final String FREE_PLAN = "free";

    public final int maxJoined;      // 내가 참여할 수 있는 프로젝트 수
    public final int maxCreated;     // 이전 버전 호환용. 생성 평생 한도에는 쓰지 않는다
    public final int maxMembers;     // 프로젝트당 인원
    public final int maxTasks;       // 프로젝트당 업무
    public final int chatWindow;     // 대화를 열 때 불러오는 최근 메시지 수 (읽기 횟수를 줄이는 핵심)
    public final int maxNameChars;   // 프로젝트 이름
    public final int maxTitleChars;  // 업무 제목
    public final int maxDetailChars; // 업무 내용
    public final int maxChatChars;   // 대화 한 줄
    // 프로젝트 하루 몫(추정 사용 횟수). 무료 한도 읽기 5만 회를 약 25팀이 나눈 값 — 홈 카드 배터리의 100% (data/Usage)
    public final int teamDailyOps;

    private Limits(int joined, int created, int members, int tasks, int chatWindow,
                   int name, int title, int detail, int chat, int dailyOps) {
        this.maxJoined = joined;
        this.maxCreated = created;
        this.maxMembers = members;
        this.maxTasks = tasks;
        this.chatWindow = chatWindow;
        this.maxNameChars = name;
        this.maxTitleChars = title;
        this.maxDetailChars = detail;
        this.maxChatChars = chat;
        this.teamDailyOps = dailyOps;
    }

    private static final Limits FREE = new Limits(5, 5, 12, 200, 100, 30, 100, 500, 1000, 2000);

    /** plan 이 비었거나 모르는 값이면 free 로 본다 */
    public static Limits of(String plan) {
        // TODO(비즈니스 플랜) "pro" 같은 줄을 여기에 더한다
        return FREE;
    }

}
