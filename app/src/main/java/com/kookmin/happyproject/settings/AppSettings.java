package com.kookmin.happyproject.settings;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * 앱 설정 가운데 이 기기에만 두는 값 (11/16 스프린트 리뷰 — 설정 시트).  담당 : UI(강상준)
 * 화면 모드는 계정이 아니라 기기에 딸린 취향이라 서버에 올리지 않고, 로그아웃해도 지우지 않는다.
 * 다음에 언어를 더할 때도 값은 여기 한곳에서 읽고 쓴다.
 */
public final class AppSettings {

    public static final String MODE_LIGHT = "light";
    public static final String MODE_DARK = "dark";
    public static final String MODE_SYSTEM = "system";

    private static final String PREFS = "app_settings";
    private static final String KEY_SCREEN_MODE = "screenMode";

    private AppSettings() {}

    /** 고른 화면 모드. 고른 적이 없으면 시스템 따름이다 (11/16 확정) */
    public static String screenMode(Context c) {
        String mode = prefs(c).getString(KEY_SCREEN_MODE, MODE_SYSTEM);
        return MODE_LIGHT.equals(mode) || MODE_DARK.equals(mode) ? mode : MODE_SYSTEM;
    }

    /** 저장하고 바로 적용한다. 밝기가 실제로 바뀌면 떠 있는 화면은 AppCompat 이 알아서 다시 만든다 */
    public static void setScreenMode(Context c, String mode) {
        prefs(c).edit().putString(KEY_SCREEN_MODE, mode).apply();
        applyScreenMode(c);
    }

    /**
     * 저장된 화면 모드를 앱 전체에 건다. 첫 화면이 만들어지기 전에(HappyApplication.onCreate) 불러야
     * 밝은 화면이 잠깐 보였다가 어두워지는 깜빡임이 없다.
     */
    public static void applyScreenMode(Context c) {
        String mode = screenMode(c);
        AppCompatDelegate.setDefaultNightMode(
                MODE_LIGHT.equals(mode) ? AppCompatDelegate.MODE_NIGHT_NO
                        : MODE_DARK.equals(mode) ? AppCompatDelegate.MODE_NIGHT_YES
                        : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
