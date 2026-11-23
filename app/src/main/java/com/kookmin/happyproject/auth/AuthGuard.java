package com.kookmin.happyproject.auth;

import android.content.Context;
import android.content.SharedPreferences;

/** 서버 제한은 Firebase Auth가 맡고, 이것은 이 기기 화면의 보조 장치다 (A-3). */
final class AuthGuard {
    static final long LOCK_MS = 5 * 60_000L;
    private final SharedPreferences prefs;

    AuthGuard(Context context) { prefs = context.getSharedPreferences("auth_guard", Context.MODE_PRIVATE); }

    long remaining(long now) {
        long until = prefs.getLong("unlockAt", 0);
        if (until != 0 && until <= now) { clear(); return 0; }
        return Math.max(0, until - now);
    }

    void failed(long now) {
        if (remaining(now) > 0) return;
        int count = prefs.getInt("failures", 0) + 1;
        if (count >= 5) lock(now);
        else prefs.edit().putInt("failures", count).commit();
    }

    void lock(long now) { prefs.edit().putInt("failures", 5).putLong("unlockAt", now + LOCK_MS).commit(); }
    void clear() { prefs.edit().clear().commit(); }
}
