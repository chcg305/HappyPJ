package com.kookmin.happyproject.settings;

import android.content.Context;

import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.mypage.ProfilePhotos;

import java.io.File;

/** 앱이 실제로 저장하는 계정별 기기 값만 정리하고 화면 모드는 보존한다. */
final class AccountLocalData {
    private AccountLocalData() {}

    static boolean pending(Context context) {
        return context.getSharedPreferences("account_cleanup", Context.MODE_PRIVATE).getBoolean("pending", false);
    }

    static boolean setPending(Context context, boolean value) {
        return context.getSharedPreferences("account_cleanup", Context.MODE_PRIVATE).edit().clear().putBoolean("pending", value).commit();
    }

    static boolean clear(Context context) {
        Context app = context.getApplicationContext();
        boolean cleared = true;
        CurrentProject.set(app, "");
        // 업무노트 초안(work_note_drafts)도 탈퇴할 때 지워야 할 개인 노트다. 열쇠에 uid가 있어 다른 계정이 읽지는 못해도 기기에 남는다.
        for (String name : new String[]{"happy_prefs", "home_prefs", "chat_prefs", "auth_guard", "account_signup", "work_note_drafts"})
            cleared &= app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit();
        String mode = AppSettings.screenMode(app);
        cleared &= app.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().putString("screenMode", mode).commit();
        cleared &= clearFiles(new File(app.getFilesDir(), "mypage"));
        // 문서 미리보기에서 내려받은 viewer*.pdf도 다음 계정에 남기지 않는다.
        File[] cached = app.getCacheDir().listFiles();
        if (cached != null) for (File file : cached)
            if (file.getName().startsWith("viewer") && file.getName().endsWith(".pdf")) cleared &= file.delete();
        ProfilePhotos.clearAccountCache();
        // 대화 초안은 Fragment의 메모리/저장 상태에만 있어 CLEAR_TASK로 이전 화면을 버릴 때 없어진다.
        return cleared;
    }
    private static boolean clearFiles(File directory) {
        if (!directory.exists()) return true;
        File[] files = directory.listFiles();
        if (files == null) return false;
        boolean cleared = true;
        for (File file : files) cleared &= file.isDirectory() ? clearFiles(file) : file.delete();
        return directory.delete() && cleared;
    }
}
