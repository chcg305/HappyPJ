package com.kookmin.happyproject.data;

import android.content.Context;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.Ui;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * 무료 요금제(Spark)의 하루 사용량이 다 찼을 때 "언제 다시 쓸 수 있는지" 알려 준다.  담당 : 백엔드(박재현)
 *
 * 하루 한도(읽기 5만 · 쓰기 2만 · 삭제 2만)는 앱 전체가 나눠 쓰고, 미국 태평양 시간 자정에 다시 채워진다.
 * 한국 시간으로는 서머타임이면 오후 4시, 아니면 오후 5시라 시각을 고정하지 않고 시간대로 계산한다.
 * 남은 양은 Firebase 가 앱에 알려 주지 않아 보여 주지 않는다 — 다 찼다는 오류(RESOURCE_EXHAUSTED)가 왔을 때만 쓴다.
 */
public final class QuotaReset {

    private QuotaReset() {}

    private static final TimeZone PACIFIC = TimeZone.getTimeZone("America/Los_Angeles");

    /** now 다음에 오는 태평양 시간 자정 (밀리초) */
    public static long nextResetMillis(long now) {
        Calendar c = Calendar.getInstance(PACIFIC);
        c.setTimeInMillis(now);
        c.add(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** "약 2시간 10분 뒤(오후 5:00)에 다시 쓸 수 있어요" — 기기 시간대로 시각을 쓴다 */
    public static String message(Context c) {
        long now = System.currentTimeMillis();
        long reset = nextResetMillis(now);
        long minutes = Math.max(1, (reset - now + 59_999) / 60_000);   // 올림 — "0분 뒤"를 보이지 않게
        long h = minutes / 60, m = minutes % 60;
        String left = h == 0 ? c.getString(R.string.quota_left_minutes, m)
                : m == 0 ? c.getString(R.string.quota_left_hours, h)
                : c.getString(R.string.quota_left_hours_minutes, h, m);
        return c.getString(R.string.err_quota_format, left, resetAtText(c, reset));
    }

    /** "오후 5:00" 또는 "내일 오후 5:00" — 홈 카드 배터리도 같이 쓴다 */
    public static String resetAtText(Context c) { return resetAtText(c, nextResetMillis(System.currentTimeMillis())); }

    private static String resetAtText(Context c, long reset) {
        String at = Ui.formatKo(c, "a h:mm", new java.util.Date(reset));
        // 한국에서는 초기화가 늘 오후라 밤에 막히면 "내일"이다. 날짜가 바뀌는지 기기 시간대로 본다
        if (Ui.daysUntil(new java.util.Date(reset)) >= 1) at = c.getString(R.string.quota_at_tomorrow, at);
        return at;
    }
}
