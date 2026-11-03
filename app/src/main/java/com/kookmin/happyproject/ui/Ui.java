package com.kookmin.happyproject.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.RepoException;

/**
 * 여러 화면이 함께 쓰는 작은 UI 부품.  담당 : UI(강상준)
 * 화면마다 아바타를 따로 그리면 크기·색 규칙이 조금씩 달라져서 한곳에 모았다.
 */
public final class Ui {

    private Ui() {}

    private static final int[] AVATARS = {R.color.avatar_1, R.color.avatar_2, R.color.avatar_3, R.color.avatar_4, R.color.avatar_5};

    /** 저장소 오류를 사용자에게 보일 글로 바꾼다. 저장소가 아닌 예외는 일반 문구로 덮는다 (내부 메시지를 그대로 보이지 않게) */
    public static String errorText(Context c, Exception e) {
        if (e instanceof RepoException) return c.getString(((RepoException) e).messageRes);
        return c.getString(R.string.err_unknown);
    }

    /** 시각을 제외한 기기 날짜 차이. 당일 마감을 늦어짐으로 보이지 않게 한다 (역할 F-36, 문서 F-27). */
    public static long daysUntil(java.util.Date date) {
        java.util.Calendar today = java.util.Calendar.getInstance();
        java.util.Calendar due = java.util.Calendar.getInstance();
        due.setTime(date);
        return (dateOrdinal(due) - dateOrdinal(today)) / (24L * 60 * 60 * 1000);
    }

    private static long dateOrdinal(java.util.Calendar local) {
        java.util.Calendar day = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        day.clear();
        day.set(local.get(java.util.Calendar.YEAR), local.get(java.util.Calendar.MONTH),
                local.get(java.util.Calendar.DAY_OF_MONTH));
        return day.getTimeInMillis();
    }

    /**
     * 날짜를 한국어로 쓴다. 기기 언어가 영어인 에뮬레이터에서 요일이 "Tue"로 섞여 나오던 것을 막는다
     * (대화 탭 ChatAdapter 와 같은 규칙, 11/03 에뮬레이터 확인).
     */
    public static String formatKo(String pattern, java.util.Date date) {
        return new java.text.SimpleDateFormat(pattern, java.util.Locale.KOREAN).format(date);
    }

    public static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 이름 첫 글자를 사람 색 동그라미에 담는다. 아바타는 사람마다 다른 색을 쓰는 유일한 예외다 (PRD 6.3 규칙 4) */
    public static TextView avatar(Context c, String name, String color, int sizeDp) {
        TextView t = new TextView(c);
        t.setText(name == null || name.isEmpty() ? "?" : name.substring(0, 1));
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeDp * 0.4f);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(ContextCompat.getColor(c, R.color.on_primary));
        paintAvatar(t, color);
        return t;
    }

    /** 레이아웃에 미리 둔 TextView를 아바타로 칠한다 (RecyclerView 행에서 쓴다) */
    public static void bindAvatar(TextView t, String name, String color) {
        t.setText(name == null || name.isEmpty() ? "?" : name.substring(0, 1));
        paintAvatar(t, color);
    }

    private static void paintAvatar(TextView t, String color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        int parsed;
        try {
            parsed = Color.parseColor(color);
        } catch (Exception e) {
            // Member.color 가 비었으면 avatar_1~5 중에서 이름으로 고른다. 같은 사람은 늘 같은 색이 된다 (PRD 6.3)
            String key = String.valueOf(t.getText());
            parsed = ContextCompat.getColor(t.getContext(), AVATARS[Math.abs(key.hashCode()) % AVATARS.length]);
        }
        bg.setColor(parsed);
        t.setBackground(bg);
    }
}
