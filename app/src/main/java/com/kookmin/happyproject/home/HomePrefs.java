package com.kookmin.happyproject.home;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 홈이 내 기기에만 두는 팀별 설정 (F-54, F-55). 서버에 저장하지 않으므로 다른 기기 · 다른 팀원에게는 영향이 없다.
 * 알림 끄기는 값이 없으면 켜짐이다.
 */
final class HomePrefs {
    private static final String PREFS = "home_prefs";

    private HomePrefs() {}

    static boolean noticeOn(Context c, String teamId) {
        return prefs(c).getBoolean("notice_on_" + teamId, true);
    }

    static void setNoticeOn(Context c, String teamId, boolean on) {
        prefs(c).edit().putBoolean("notice_on_" + teamId, on).apply();
    }

    static boolean isDone(Context c, String teamId) {
        return prefs(c).getBoolean("done_" + teamId, false);
    }

    static void setDone(Context c, String teamId, boolean done) {
        prefs(c).edit().putBoolean("done_" + teamId, done).apply();
    }

    /** 팀을 나갈 때 그 팀의 값을 지운다 (F-56) */
    static void clear(Context c, String teamId) {
        prefs(c).edit().remove("notice_on_" + teamId).remove("done_" + teamId).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
