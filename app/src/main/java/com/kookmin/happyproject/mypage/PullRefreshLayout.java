package com.kookmin.happyproject.mypage;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.Ui;

/**
 * 아래로 당겨 새로 고치기.  담당 : 망다흐바야르
 * androidx.swiperefreshlayout 이 의존성에 없고 build.gradle 은 공용 파일이라, 마이페이지 안에서 쓸 만큼만 직접 만든다.
 * 첫 자식(스크롤 뷰)이 맨 위에 있을 때 아래로 끌면 내용이 따라 내려오고 위에 동그라미가 차오른다.
 * 충분히 끌고 놓으면 돌기 시작하며 onRefresh 를 부른다. 다 읽으면 setRefreshing(false).
 */
public class PullRefreshLayout extends FrameLayout {

    private static final float RESISTANCE = 0.5f;

    private View target;
    private final FrameLayout badge;
    private final CircularProgressIndicator spinner;
    private final int touchSlop, trigger, maxPull, badgeSize;
    private float startY;
    private boolean dragging, refreshing;
    private float pull;
    @Nullable private Runnable onRefresh;

    public PullRefreshLayout(@NonNull Context c) { this(c, null); }

    public PullRefreshLayout(@NonNull Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        trigger = Ui.dp(c, 72);
        maxPull = Ui.dp(c, 128);
        badgeSize = Ui.dp(c, 40);

        // 흰 동그라미 안에 도는 고리
        badge = new FrameLayout(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(ContextCompat.getColor(c, R.color.surface));
        bg.setStroke(Ui.dp(c, 1), ContextCompat.getColor(c, R.color.border));
        badge.setBackground(bg);
        badge.setElevation(Ui.dp(c, 4));
        spinner = new CircularProgressIndicator(c);
        spinner.setIndicatorSize(Ui.dp(c, 22));
        spinner.setTrackThickness(Ui.dp(c, 3));
        spinner.setIndicatorColor(ContextCompat.getColor(c, R.color.primary));
        spinner.setMax(100);
        badge.addView(spinner, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        badge.setAlpha(0f);
        badge.setTranslationY(-badgeSize);
        badge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setOnRefresh(@Nullable Runnable r) { onRefresh = r; }

    public boolean isRefreshing() { return refreshing; }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        target = getChildAt(0);
        target.setOverScrollMode(OVER_SCROLL_NEVER);
        LayoutParams lp = new LayoutParams(badgeSize, badgeSize, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Ui.dp(getContext(), 8);
        addView(badge, lp);
    }

    private boolean atTop() {
        return target == null || !target.canScrollVertically(-1);
    }

    // 스크롤 뷰가 맨 위일 때는 손가락을 넘겨받을 수 있어야 한다
    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        if (!disallow || !atTop()) super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (refreshing || !isEnabled() || !atTop()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startY = e.getY();
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (e.getY() - startY > touchSlop) dragging = true;
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                break;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!dragging) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                pull = Math.max(0, Math.min(maxPull, (e.getY() - startY - touchSlop) * RESISTANCE));
                show(pull);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (pull >= trigger) {
                    setRefreshing(true);
                    if (onRefresh != null) onRefresh.run();
                } else {
                    settle();
                }
                return true;
        }
        return true;
    }

    /** 끄는 만큼 내용을 내리고 동그라미를 채운다 */
    private void show(float p) {
        target.setTranslationY(p);
        float ratio = Math.min(1f, p / trigger);
        badge.setAlpha(ratio);
        badge.setTranslationY(p - badgeSize);
        badge.setRotation(ratio * 270f);
        if (spinner.isIndeterminate()) spinner.setIndeterminate(false);
        spinner.setProgressCompat((int) (ratio * 85), false);
    }

    public void setRefreshing(boolean on) {
        if (refreshing == on) return;
        refreshing = on;
        if (on) {
            int rest = Ui.dp(getContext(), 56);
            target.animate().translationY(rest).setDuration(150).start();
            badge.animate().translationY(rest - badgeSize).alpha(1f).rotation(0f).setDuration(150).start();
            spinner.setIndeterminate(true);
        } else {
            settle();
        }
    }

    private void settle() {
        pull = 0;
        target.animate().translationY(0).setDuration(200).start();
        badge.animate().translationY(-badgeSize).alpha(0f).setDuration(200)
                .withEndAction(() -> { if (!refreshing) spinner.setIndeterminate(false); })
                .start();
    }
}
