package com.kookmin.happyproject.chat;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 대화 탭이 이 기기에만 두는 값 — 프로젝트마다 마지막으로 보던 방 (11/16).
 * 서버에 두지 않는다. 기기마다 보던 방이 다를 수 있고, 다른 팀원과 나눌 값이 아니다.
 * "전체" 방은 빈 글자("")다. 저장된 방이 지워졌으면 화면이 전체로 돌린다.
 */
public final class ChatPrefs {

    private static final String PREFS = "chat_prefs";

    private ChatPrefs() {}

    static String lastRoom(Context c, String teamId) {
        return prefs(c).getString("last_room_" + teamId, "");
    }

    static void setLastRoom(Context c, String teamId, String roomId) {
        prefs(c).edit().putString("last_room_" + teamId, roomId == null ? "" : roomId).apply();
    }

    /** 알림함의 [대화로] 는 시스템 소식을 보러 오는 길이다. 소식은 전체 방에만 있으니 다음에 전체 방을 열게 한다 */
    public static void openMainRoomNext(Context c, String teamId) {
        if (teamId != null && !teamId.isEmpty()) setLastRoom(c, teamId, "");
    }

    /** 삭제한 프로젝트의 마지막 방 선택을 기기에서도 지운다. */
    public static void clear(Context c, String teamId) {
        prefs(c).edit().remove("last_room_" + teamId).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
