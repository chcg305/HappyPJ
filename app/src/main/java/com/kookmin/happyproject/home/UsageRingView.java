package com.kookmin.happyproject.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.kookmin.happyproject.R;

/**
 * 오늘 서버 사용량(추정)을 원형 배터리로 그린다.  담당 : 홈(박재현)
 * 70% 아래는 primary, 90% 아래는 request(주황), 그 이상은 late(빨강). 100% 를 넘어도 원은 다 찬 상태로 멈춘다.
 */
public class UsageRingView extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int percent = 0;

    public UsageRingView(Context c) { this(c, null); }

    public UsageRingView(Context c, @Nullable AttributeSet a) {
        super(c, a);
        float stroke = getResources().getDisplayMetrics().density * 3.5f;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(stroke);
        track.setColor(ContextCompat.getColor(c, R.color.border));
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(stroke);
        fill.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setPercent(int p) {
        percent = Math.max(0, p);
        int color = percent < 70 ? R.color.primary : percent < 90 ? R.color.request : R.color.late;
        fill.setColor(ContextCompat.getColor(getContext(), color));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float half = track.getStrokeWidth() / 2f;
        box.set(half, half, getWidth() - half, getHeight() - half);
        canvas.drawOval(box, track);
        // 12시 방향부터 시계 방향으로 채운다
        if (percent > 0) canvas.drawArc(box, -90f, 360f * Math.min(100, percent) / 100f, false, fill);
    }
}
