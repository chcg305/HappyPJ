package com.kookmin.happyproject.role;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.Ui;

/**
 * 도넛(원형) 그래프. 값 비율대로 호를 그린다. 값이 모두 0 이면 빈 고리만 그린다.
 * 새 라이브러리를 더하지 않으려고 Canvas 로 직접 그린다 (마스터 7절). 가운데 글씨는 겹쳐 둔 TextView 가 맡는다.
 */
public class DonutChartView extends View {

    private static final float GAP_DEGREES = 2f;   // 조각 사이 틈. 한 조각뿐이면 틈을 두지 않는다

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float stroke;
    private float[] values = new float[0];
    private int[] colors = new int[0];

    public DonutChartView(Context c) { this(c, null); }

    public DonutChartView(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        stroke = Ui.dp(c, 26);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    /** values 와 colors 는 같은 길이. 0 이하인 값은 그리지 않는다 */
    public void setData(float[] values, int[] colors) {
        this.values = values;
        this.colors = colors;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        float pad = stroke / 2f + 2f;
        float left = (getWidth() - size) / 2f + pad, top = (getHeight() - size) / 2f + pad;
        box.set(left, top, left + size - 2 * pad, top + size - 2 * pad);

        float total = 0;
        int shown = 0;
        for (float v : values) if (v > 0) { total += v; shown++; }
        if (total <= 0) {
            paint.setColor(ContextCompat.getColor(getContext(), R.color.border));
            canvas.drawArc(box, 0, 360, false, paint);
            return;
        }
        float gap = shown > 1 ? GAP_DEGREES : 0f;
        float start = -90f;   // 위에서 시작해 시계 방향
        for (int i = 0; i < values.length; i++) {
            if (values[i] <= 0) continue;
            float sweep = 360f * values[i] / total;
            paint.setColor(colors[i]);
            canvas.drawArc(box, start + gap / 2f, Math.max(0.5f, sweep - gap), false, paint);
            start += sweep;
        }
    }
}
