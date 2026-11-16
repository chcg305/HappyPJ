package com.kookmin.happyproject.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.RepoException;
import com.kookmin.happyproject.model.Member;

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
    public static String formatKo(Context context, String pattern, java.util.Date date) {
        return new java.text.SimpleDateFormat(pattern, context.getResources().getConfiguration().getLocales().get(0)).format(date);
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
        t.setTextColor(ContextCompat.getColor(c, R.color.on_avatar));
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

    // ───────────────────────── 팀장 왕관 (v1.5) ─────────────────────────
    // 팀장은 앱 어디서나 아바타에 👑 를 단다. 팀장인지는 Member.role 로 안다 — setLeader 가 모든 팀원의 role 을 함께 바꾼다

    /** 팀원 아바타. 팀장이면 왕관을 단다. 목록 행에서 재사용될 때 왕관도 지워지도록 늘 다시 정한다 */
    public static void bindAvatar(TextView t, Member m) {
        bindAvatar(t, m == null ? null : m.name, m == null ? null : m.color);
        setCrown(t, isLeader(m));
    }

    /** 코드로 만드는 팀원 아바타. 팀장이면 왕관을 단다 */
    public static TextView avatar(Context c, Member m, int sizeDp) {
        TextView t = avatar(c, m == null ? null : m.name, m == null ? null : m.color, sizeDp);
        setCrown(t, isLeader(m));
        return t;
    }

    public static boolean isLeader(Member m) {
        return m != null && "팀장".equals(m.role);
    }

    public static void setCrown(TextView t, boolean on) {
        t.setForeground(on ? new CrownBadge() : null);
    }

    /** 아바타 오른쪽 위에 얹는 작은 왕관. 아바타 크기에 맞춰 그려서 어느 화면에서도 같은 모양이 된다 */
    private static final class CrownBadge extends Drawable {
        private static final String CROWN = "\uD83D\uDC51";
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override
        public void draw(Canvas canvas) {
            float w = getBounds().width();
            float size = w * 0.46f;
            paint.setTextSize(size);
            float x = getBounds().right - paint.measureText(CROWN) + size * 0.05f;
            float y = getBounds().top + size * 0.85f;
            canvas.drawText(CROWN, x, y, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
