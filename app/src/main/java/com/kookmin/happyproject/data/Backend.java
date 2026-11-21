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

    /**
     * true 면 진짜 서버 대신 이 맥에서 도는 Firebase Emulator(firebase/ 폴더)에 연결한다. 보안 규칙을 앱 화면으로 시험할 때만 쓴다.
     * 출시 직전에는 반드시 false 여야 한다. 에뮬레이터 안의 앱이 맥에 닿는 주소는 10.0.2.2 이다.
     * 평문 통신이 필요해서 app/src/debug 의 매니페스트가 디버그 빌드에만 허용한다.
     */
    static final boolean EMULATOR = false;
    static final String EMULATOR_HOST = "10.0.2.2";

    private Backend() {}
}
