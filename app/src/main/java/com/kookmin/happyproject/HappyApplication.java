package com.kookmin.happyproject;

import android.app.Application;

import com.kookmin.happyproject.settings.AppSettings;

/**
 * 앱이 켜질 때 한 번, 어떤 화면보다 먼저 도는 자리.
 * 화면 모드를 여기서 걸어야 MainActivity 뿐 아니라 공유로 바로 들어오는 ShareReceiveActivity 나
 * 시스템이 프로세스를 되살린 화면도 처음부터 고른 모드로 그려진다 (11/16 다크 모드).
 */
public class HappyApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        AppSettings.applyScreenMode(this);
        // 가입 중 앱이 종료되어도 동의 기록 없는 세션으로 자동 로그인하지 않게 복구한다.
        com.kookmin.happyproject.data.FirestoreRepo.get().prepareAccountStartup();
        // 앱 안 언어 고르기를 없앴다(11/19). 예전에 다른 언어를 골라 둔 기기도 다시 휴대폰 언어로 돌린다.
        // 안드로이드 13 이상은 시스템이 앱 언어를 기억하므로 LocaleManager 에서 직접 지운다
        // (Application 단계에서는 AppCompat 이 저장된 값을 아직 읽지 못해 빈 값으로 보인다)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            android.app.LocaleManager lm = getSystemService(android.app.LocaleManager.class);
            if (lm != null && !lm.getApplicationLocales().isEmpty()) {
                lm.setApplicationLocales(android.os.LocaleList.getEmptyLocaleList());
            }
        }
    }
}
