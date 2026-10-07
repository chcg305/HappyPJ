package com.kookmin.happyproject.core.data;

import android.content.Context;
import android.content.SharedPreferences;

/** 지금 로그인한 사람과 팀을 기억한다.  담당 : 몸통(공통) */
public class Session {

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("happy", Context.MODE_PRIVATE);
    }

    public static long uid(Context c) { return p(c).getLong("uid", 0); }
    public static void setUid(Context c, long uid) { p(c).edit().putLong("uid", uid).apply(); }

    public static long teamId(Context c) { return p(c).getLong("teamId", 0); }
    public static void setTeamId(Context c, long id) { p(c).edit().putLong("teamId", id).apply(); }

    public static void logout(Context c) { p(c).edit().clear().apply(); }
}
