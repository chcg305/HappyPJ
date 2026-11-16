package com.kookmin.happyproject.ui;

import android.content.Context;
import com.kookmin.happyproject.R;

/** 저장·비교 값은 바꾸지 않고 화면의 고정 어휘만 번역한다. 사용자 작성 단계명은 보존한다. */
public final class DisplayText {
    private DisplayText() {}
    public static String status(Context c, String raw) {
        if ("완료".equals(raw)) return c.getString(R.string.display_status_done);
        if ("진행".equals(raw)) return c.getString(R.string.display_status_doing);
        if ("대기".equals(raw)) return c.getString(R.string.display_status_waiting);
        return raw == null ? "" : raw;
    }
    public static String priority(Context c, String raw) {
        if ("높음".equals(raw)) return c.getString(R.string.role_priority_high);
        if ("보통".equals(raw)) return c.getString(R.string.role_priority_normal);
        if ("낮음".equals(raw)) return c.getString(R.string.role_priority_low);
        return raw == null ? "" : raw;
    }
    public static String template(Context c, String raw) {
        if ("중간발표".equals(raw)) return c.getString(R.string.display_template_mid);
        if ("최종발표".equals(raw)) return c.getString(R.string.display_template_final);
        if ("직접 만들기".equals(raw)) return c.getString(R.string.display_template_custom);
        return raw == null ? "" : raw;
    }
    public static String reason(Context c, String raw) {
        String[] values = {"다른 과목 시험", "알바·대외활동", "개인 사정", "앞 업무를 기다려요"};
        int[] labels = {R.string.delay_reason_exam, R.string.delay_reason_job, R.string.delay_reason_personal, R.string.delay_reason_wait};
        for (int i = 0; i < values.length; i++) if (values[i].equals(raw)) return c.getString(labels[i]);
        return raw == null ? "" : raw;
    }
    public static String weekday(Context c, String raw) {
        String[] days = {"일", "월", "화", "수", "목", "금", "토"};
        String[] labels = new java.text.DateFormatSymbols(c.getResources().getConfiguration().getLocales().get(0)).getShortWeekdays();
        for (int i = 0; i < days.length; i++) if (days[i].equals(raw)) return labels[i + 1];
        return raw;
    }
}
