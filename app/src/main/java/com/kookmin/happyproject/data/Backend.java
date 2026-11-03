package com.kookmin.happyproject.data;

/**
 * 저장소를 가짜(앱 메모리)로 쓸지 진짜 Firebase로 쓸지 고르는 스위치.
 *
 * true 면 모든 저장소 메서드가 Firebase(Authentication · Firestore)를 쓴다. google-services.json 이 있어야 하고,
 * 없으면 앱이 시작할 때 막힌다. false 로 바꾸면 예전처럼 앱 메모리 가짜 저장소(데모 계정 포함)로 동작한다.
 * 가짜 쪽 코드는 지우지 않고 남겨 두었다. 발표까지 안정되면 이 스위치와 가짜 쪽 코드를 함께 지운다.
 */
final class Backend {

    static final boolean REAL = true;

    private Backend() {}
}
