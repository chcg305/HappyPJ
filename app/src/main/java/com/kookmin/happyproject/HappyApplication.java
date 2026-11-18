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
    }
}
