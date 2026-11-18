package com.kookmin.happyproject.doc;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.DragEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Slot;
import com.kookmin.happyproject.ui.Ui;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 제출판에서 칸을 끌어 폴더에 넣기 (F-10 · F-11).  담당 : 이슬롬벡 (11/16 스프린트 리뷰 반영, 강상준)
 *
 * 길게 눌러 폴더를 고르는 기존 동작과 같은 "길게 누르기"에서 갈린다.
 *   길게 누른 뒤 손을 뗀다       → 기존 폴더 고르기 창 (Host.onPickFolder)
 *   길게 누른 채 손가락을 움직인다 → 끌기 시작, 폴더 위에 놓으면 Host.onDropToFolder
 * 끌기를 쓰기 어려운 사용자(TalkBack · 키보드)는 터치 없이 길게 누르기가 오므로 바로 폴더 고르기 창을 띄운다.
 * 무엇을 저장할지는 DocFragment 가 정한다. 여기서는 손가락과 그림만 다룬다.
 */
final class SlotDragHelper implements RecyclerView.OnItemTouchListener, View.OnDragListener {

    interface Host {
        /** 길게 누른 뒤 움직이지 않고 손을 뗐다 — 기존 폴더 고르기 */
        void onPickFolder(Slot slot);
        /** 끌어서 phase 폴더 위에 놓았다 */
        void onDropToFolder(Slot slot, String phase);
    }

    /** 끄는 동안 원래 자리의 칸을 흐리게 둔다 — 어디서 집었는지 보이게 */
    static final float DRAG_ALPHA = 0.35f;
    /** 길게 눌러 집힌 칸을 살짝 키운다 — 창이 바로 안 뜨는 대신 "집혔다"를 알려 주려고 */
    private static final float LIFT_SCALE = 1.05f;

    private final RecyclerView rv;
    private final SlotBoardAdapter adapter;
    private final Host host;
    private final int touchSlop, edge, step;
    private final float radius;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float strokeThin, strokeBold;

    // 손가락이 목록 위에 있는가. 없는데 길게 누르기가 오면 접근성 동작이다
    private boolean touching;
    private float lastX, lastY;

    // 길게 눌러 집었지만 아직 끌기도 고르기도 아닌 상태
    private Slot armed;
    private View armedView;
    private float armX, armY;

    // 끄는 중
    private Slot dragging;
    private String sourcePhase;
    private String hoverPhase;
    private float dragX, dragY;
    private int scrollDir;

    SlotDragHelper(RecyclerView rv, SlotBoardAdapter adapter, Host host) {
        this.rv = rv;
        this.adapter = adapter;
        this.host = host;
        touchSlop = ViewConfiguration.get(rv.getContext()).getScaledTouchSlop();
        edge = rv.getResources().getDimensionPixelSize(R.dimen.doc_drag_edge);
        step = rv.getResources().getDimensionPixelSize(R.dimen.doc_drag_step);
        radius = rv.getResources().getDimension(R.dimen.card_radius);
        strokeThin = rv.getResources().getDimension(R.dimen.card_stroke);
        strokeBold = strokeThin * 2;
        int primary = ContextCompat.getColor(rv.getContext(), R.color.primary);
        // primary_tint 는 밝은 화면 바탕(bg)과 거의 같아 안 보인다. primary 를 옅게 깔면 밝게 · 어둡게 모두 보인다
        fill.setColor(ColorUtils.setAlphaComponent(primary, 0x30));
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(primary);
        rv.addOnItemTouchListener(this);
        rv.setOnDragListener(this);
        rv.addItemDecoration(new ZoneDecoration());
    }

    /** 어댑터의 길게 누르기에서 부른다 */
    void onLongPress(View cell, Slot slot) {
        if (dragging != null) return;
        if (!touching) { host.onPickFolder(slot); return; }
        disarm();
        armed = slot;
        armedView = cell;
        armX = lastX;
        armY = lastY;
        cell.animate().scaleX(LIFT_SCALE).scaleY(LIFT_SCALE).setDuration(100).start();
    }

    /** 목록을 새로 그리면 집어 둔 뷰가 다른 칸으로 재사용될 수 있어 집은 것을 놓는다 */
    void onItemsChanged() { disarm(); }

    /** 화면이 사라질 때 — 끌기를 취소하고 아무것도 저장하지 않는다 (E-16) */
    void cancel() {
        disarm();
        touching = false;
        if (dragging != null) {
            rv.cancelDragAndDrop();
            finish();
        }
    }

    private void disarm() {
        if (armedView != null) {
            armedView.animate().cancel();
            armedView.setScaleX(1f);
            armedView.setScaleY(1f);
        }
        armed = null;
        armedView = null;
    }

    private void pickArmed() {
        Slot s = armed;
        disarm();
        if (s != null) host.onPickFolder(s);
    }

    // ── 터치: 길게 누른 뒤 손을 떼는지 움직이는지 본다 ─────────────────────────

    @Override
    public boolean onInterceptTouchEvent(@NonNull RecyclerView r, @NonNull MotionEvent e) {
        lastX = e.getX();
        lastY = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touching = true;
                disarm();
                break;
            case MotionEvent.ACTION_MOVE:
                // 집은 뒤의 움직임은 여기서 가져간다 — 목록이 스크롤로 가져가면 끌기를 시작할 수 없다
                if (armed != null) {
                    maybeStartDrag();
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
                touching = false;
                pickArmed();
                break;
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                disarm();
                break;
            default:
                break;
        }
        return false;
    }

    @Override
    public void onTouchEvent(@NonNull RecyclerView r, @NonNull MotionEvent e) {
        lastX = e.getX();
        lastY = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                maybeStartDrag();
                break;
            case MotionEvent.ACTION_UP:
                touching = false;
                pickArmed();
                break;
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                disarm();
                break;
            default:
                break;
        }
    }

    @Override public void onRequestDisallowInterceptTouchEvent(boolean disallow) { }

    /** 손 떨림은 끌기로 치지 않는다. 터치 슬롭을 넘게 움직여야 끌기다 */
    private void maybeStartDrag() {
        if (armed == null || armedView == null) return;
        if (Math.hypot(lastX - armX, lastY - armY) <= touchSlop) return;
        Slot s = armed;
        View cell = armedView;
        disarm();
        if (!cell.isAttachedToWindow()) return;
        dragging = s;
        sourcePhase = s.phase == null ? "" : s.phase;
        // 앱 안에서만 쓰는 끌기라 넘길 데이터(ClipData)는 없다. 무엇을 끄는지는 localState 로 알아본다
        if (!cell.startDragAndDrop(null, new View.DragShadowBuilder(cell), s, 0)) {
            dragging = null;
            return;
        }
        adapter.setDraggingSlotId(s.slotId);
        cell.setAlpha(DRAG_ALPHA);
        rv.invalidate();
    }

    // ── 끌기: 폴더 강조 · 가장자리 자동 스크롤 · 놓기 ─────────────────────────

    @Override
    public boolean onDrag(View v, DragEvent ev) {
        // 다른 앱 · 다른 화면에서 시작한 끌기는 받지 않는다
        if (dragging == null || ev.getLocalState() != dragging) return false;
        switch (ev.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
            case DragEvent.ACTION_DRAG_ENTERED:
                return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                dragX = ev.getX();
                dragY = ev.getY();
                updateHover();
                updateAutoScroll();
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                stopAutoScroll();
                setHover(null);
                return true;
            case DragEvent.ACTION_DROP: {
                String phase = phaseAt(ev.getX(), ev.getY());
                // 폴더가 아닌 곳에 놓으면 아무 일도 없다 (A-6)
                if (phase == null) return false;
                host.onDropToFolder(dragging, phase);
                return true;
            }
            case DragEvent.ACTION_DRAG_ENDED:
                finish();
                return true;
            default:
                return false;
        }
    }

    private void finish() {
        dragging = null;
        sourcePhase = null;
        hoverPhase = null;
        stopAutoScroll();
        // 자동 스크롤로 화면 밖에 나간 원래 칸은 다시 묶이지 않고 돌아올 수 있다. 그 칸까지 어댑터가 다시 묶게 한다
        adapter.clearDragging();
        for (int i = 0; i < rv.getChildCount(); i++) rv.getChildAt(i).setAlpha(1f);
        rv.invalidate();
    }

    private void updateHover() { setHover(phaseAt(dragX, dragY)); }

    private void setHover(String phase) {
        if (phase == null ? hoverPhase == null : phase.equals(hoverPhase)) return;
        hoverPhase = phase;
        rv.invalidate();
    }

    private String phaseAt(float x, float y) {
        for (Map.Entry<String, RectF> z : zones().entrySet()) {
            if (z.getValue().contains(x, y)) return z.getKey();
        }
        return null;
    }

    /**
     * 지금 화면에 보이는, 놓을 수 있는 폴더 구역. 폴더의 라벨 · 칸 · 접힌 줄을 한 덩어리로 묶는다 (F-11).
     * 지금 들어 있는 폴더와 미배치 줄은 뺀다 — 폴더 고르기 창에도 없는 선택지다
     */
    private Map<String, RectF> zones() {
        Map<String, RectF> out = new LinkedHashMap<>();
        Rect r = new Rect();
        for (int i = 0; i < rv.getChildCount(); i++) {
            View child = rv.getChildAt(i);
            String phase = adapter.dropPhaseAt(rv.getChildAdapterPosition(child));
            if (phase == null || phase.equals(sourcePhase)) continue;
            rv.getDecoratedBoundsWithMargins(child, r);
            RectF zone = out.get(phase);
            if (zone == null) out.put(phase, new RectF(r));
            else zone.union(r.left, r.top, r.right, r.bottom);
        }
        return out;
    }

    private void updateAutoScroll() {
        int dir = dragY < edge ? -1 : dragY > rv.getHeight() - edge ? 1 : 0;
        if (dir == scrollDir) return;
        scrollDir = dir;
        // 가운데로 나왔다 곧바로 다시 들어오면 예약이 둘이 되어 두 배로 빨라진다. 늘 하나만 둔다
        rv.removeCallbacks(scroller);
        if (dir != 0) rv.postOnAnimation(scroller);
    }

    private void stopAutoScroll() {
        scrollDir = 0;
        rv.removeCallbacks(scroller);
    }

    // 손가락이 가장자리에 멈춰 있으면 위치 이벤트가 더 오지 않는다. 그래서 프레임마다 스스로 민다
    private final Runnable scroller = new Runnable() {
        @Override public void run() {
            if (dragging == null || scrollDir == 0) return;
            if (!rv.canScrollVertically(scrollDir)) { scrollDir = 0; return; }
            rv.scrollBy(0, scrollDir * step);
            // 목록이 움직였으니 손가락 밑의 폴더가 달라졌을 수 있다
            updateHover();
            rv.postOnAnimation(this);
        }
    };

    /** 칸 뷰를 건드리지 않고 목록 바탕에 그린다 — 재사용되는 뷰에 강조가 남는 일이 없다 */
    private class ZoneDecoration extends RecyclerView.ItemDecoration {
        @Override
        public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            if (dragging == null) return;
            for (Map.Entry<String, RectF> z : zones().entrySet()) {
                boolean hover = z.getKey().equals(hoverPhase);
                RectF r = z.getValue();
                if (hover) c.drawRoundRect(r, radius, radius, fill);
                stroke.setStrokeWidth(hover ? strokeBold : strokeThin);
                // 놓을 수 있는 폴더는 모두 옅은 테두리, 손가락 밑 폴더만 진하게
                stroke.setAlpha(hover ? 0xFF : 0x66);
                c.drawRoundRect(r, radius, radius, stroke);
            }
        }
    }
}
