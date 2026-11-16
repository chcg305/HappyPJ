package com.kookmin.happyproject.home;

import android.content.Context;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

/** 홈과 메뉴의 마감 표시·정렬이 어긋나지 않게 함께 쓴다 (F-03~F-05a, F-11, F-45). */
final class ProjectDisplay {
    private ProjectDisplay() {}

    static String dday(Context context, Timestamp due) {
        if (due == null) return context.getString(R.string.home_dday_unset);
        long days = Ui.daysUntil(due.toDate());
        if (days == 0) return context.getString(R.string.home_dday_today);
        return context.getString(days > 0 ? R.string.home_dday_format : R.string.home_dday_over,
                Math.abs(days));
    }

    static int dueColor(Timestamp due) {
        // 마감일이 없을 때의 큰 "—" 가 primary 면 막대처럼 보여서 muted 로 칠한다 (11/04 시험에서 발견)
        if (due == null) return R.color.muted;
        return Ui.daysUntil(due.toDate()) <= 2 ? R.color.late : R.color.primary;
    }

    static String date(Context context, Timestamp due, int unset) {
        return due == null ? context.getString(unset)
                : Ui.formatKo(context, context.getString(R.string.date_format_md), due.toDate());
    }

    static int compareDates(Timestamp a, Timestamp b) {
        if (a == null) return b == null ? 0 : 1;
        if (b == null) return -1;
        // 같은 날짜의 시각 차이로 이름순이 바뀌지 않게 한다 (F-11).
        return Long.compare(Ui.daysUntil(a.toDate()), Ui.daysUntil(b.toDate()));
    }

    static Comparator<Team> teamOrder() {
        Collator names = Collator.getInstance(Locale.KOREAN);
        return (a, b) -> {
            int due = compareDates(a.dueDate, b.dueDate);
            return due != 0 ? due : names.compare(a.name, b.name);
        };
    }
}
