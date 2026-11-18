package com.kookmin.happyproject.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 지금 보는 프로젝트. 홈에서 카드를 고르면 바뀌고, 대화·역할·문서·일정 탭은 이 값만 읽는다 (마스터 v1.1).
 * 앱을 다시 켜도 마지막에 보던 프로젝트로 돌아오도록 SharedPreferences에 둔다 (4주차).
 */
public final class CurrentProject {

    private static final String PREFS = "happy_prefs";
    private static final String KEY = "currentTeamId";

    private CurrentProject() {}

    public static String get(Context c) {
        return prefs(c).getString(KEY, "");
    }

    public static void set(Context c, String teamId) {
        prefs(c).edit().putString(KEY, teamId == null ? "" : teamId).apply();
    }

    public static Subscription watch(Context c, Runnable changed) {
        SharedPreferences preferences = prefs(c);
        SharedPreferences.OnSharedPreferenceChangeListener listener = (p, key) -> {
            if (KEY.equals(key)) changed.run();
        };
        preferences.registerOnSharedPreferenceChangeListener(listener);
        return () -> preferences.unregisterOnSharedPreferenceChangeListener(listener);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
