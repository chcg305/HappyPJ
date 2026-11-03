package com.kookmin.happyproject.data;

/**
 * 저장소를 가짜(앱 메모리)로 쓸지 진짜 Firebase로 쓸지 고르는 스위치.
 *
 * 저장소를 한 번에 못 바꾸고 섹션별로 바꾸는 동안 팀원의 앱이 깨지지 않게 하려고 둔다.
 * 커밋하는 값은 항상 false 로 둔다. true 로 바꾸면 google-services.json 이 있어야 하고,
 * 이미 옮긴 메서드(로그인 · 팀)만 진짜 Firestore를 쓰고 나머지는 아직 앱 메모리를 쓴다.
 * ①~⑥을 모두 옮기면 이 스위치와 가짜 쪽 코드를 함께 지운다.
 */
final class Backend {

    static final boolean REAL = false;

    private Backend() {}
}
