package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.Ui;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * S-07 의 45칸 격자 (월~금 × 9~17시, 한 시간 칸).  담당 : 망다흐바야르
 * 줄이 시각, 열이 요일이다. 위치 p 는 (p / 5) 번째 시각 줄, (p % 5) 번째 요일 열.
 *
 * 진하기는 저장된 투표로만, 테두리는 화면의 내 선택으로만 그린다 — 둘을 섞지 않는다 (스펙 F-16, F-17)
 * 저장한 칸을 지우면 [저장하기] 전까지 진하기가 그대로라 안 지워진 것처럼 보인다. 그래서 점선 테두리로 알려 준다
 */
public class TimeGridAdapter extends RecyclerView.Adapter<TimeGridAdapter.ViewHolder> {

    public static final String[] DAYS = {"월", "화", "수", "목", "금"};
    public static final int FIRST_HOUR = 9;
    public static final int LAST_HOUR = 17;
    public static final int HOURS = LAST_HOUR - FIRST_HOUR + 1;

    public interface OnCellClick {
        void onCellClick(String slotKey);
    }

    public interface OnDragPaint {
        void onDragPaint(Set<String> slotKeys, boolean select);
    }

    // 지우는 칸은 손을 떼기 전까지 40% 로 흐리게 보여 준다. 손을 떼야 진짜로 지워진다
    private static final int ERASING_ALPHA = Math.round(255 * 0.4f);

    private final OnCellClick listener;
    private final OnDragPaint dragListener;
    private Map<String, Integer> counts = new HashMap<>();
    private Set<String> mine = new HashSet<>();
    private Set<String> savedMine = new HashSet<>();
    private final Set<String> erasing = new HashSet<>();
    private int memberCount = 1;
    private String confirmedSlot = "";
    private String highlightSlot = "";
    private boolean editable = true;
    private boolean showCounts = false;
    private int maxCount = 0;

    public TimeGridAdapter(OnCellClick listener, OnDragPaint dragListener) {
        this.listener = listener;
        this.dragListener = dragListener;
    }

    /** rvGrid 에 붙이는 터치 처리. 손가락으로 칸을 누르고 위아래로 밀면 같은 요일의 칸이 함께 바뀐다 */
    public RecyclerView.OnItemTouchListener dragPainter() {
        return new DragPainter();
    }

    /** 칸 이름은 "요일-시" (예 "화-15") — 계약 3.4 */
    public static String keyAt(int position) {
        return DAYS[position % DAYS.length] + "-" + (FIRST_HOUR + position / DAYS.length);
    }

    /** 전체 보기에서는 가장 많이 겹친 칸에 사람 수를 적는다 */
    public void setShowCounts(boolean show) {
        showCounts = show;
    }

    /** 팀장이 후보에서 고른 칸. 어느 칸을 고르는지 격자에서도 보이게 한다 */
    public void setHighlight(String slotKey) {
        highlightSlot = slotKey == null ? "" : slotKey;
    }

    public void setData(Map<String, Integer> counts, Set<String> mine, Set<String> savedMine,
                        int memberCount, String confirmedSlot, boolean editable) {
        this.counts = counts;
        this.mine = mine;
        this.savedMine = savedMine;
        this.memberCount = Math.max(1, memberCount);
        this.confirmedSlot = confirmedSlot == null ? "" : confirmedSlot;
        this.editable = editable;
        maxCount = 0;
        for (Integer v : counts.values()) if (v != null && v > maxCount) maxCount = v;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_time_cell, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Context c = holder.itemView.getContext();
        String key = keyAt(position);
        Integer n = counts.get(key);
        int count = n == null ? 0 : n;
        boolean confirmed = key.equals(confirmedSlot);

        boolean picked = mine.contains(key);
        GradientDrawable bg = cellBackground(c, count, memberCount, picked, confirmed);
        // 전체 보기에서는 primary 테두리가 진한 칸에 묻힌다. 내 칸은 검정(ink) 1.5dp 테두리 + 오른쪽 위 접힌 모서리로 알린다.
        // 확정 칸도 검정 테두리지만 체크 표시가 있고, 지우는 칸은 점선이라 모서리 표시로 구분된다
        boolean markMine = showCounts && picked && !confirmed;
        if (markMine) {
            int stroke = Math.round(1.5f * c.getResources().getDisplayMetrics().density);
            bg.setStroke(stroke, ContextCompat.getColor(c, R.color.ink));
        }
        holder.viewMine.setVisibility(markMine ? View.VISIBLE : View.GONE);
        if (erasing.contains(key)) bg.setAlpha(ERASING_ALPHA);
        // ink 를 쓰는 까닭: primary 점선은 진한 칸 위에서 보이지 않는다. 확정 칸의 테두리(F-33)는 건드리지 않는다
        if (!confirmed && savedMine.contains(key) && !mine.contains(key)) {
            bg.setStroke(Ui.dp(c, 2), ContextCompat.getColor(c, R.color.ink), Ui.dp(c, 4), Ui.dp(c, 3));
        }
        if (key.equals(highlightSlot)) bg.setStroke(Ui.dp(c, 2), ContextCompat.getColor(c, R.color.ink));
        holder.itemView.setBackground(bg);
        holder.ivCheck.setVisibility(confirmed ? View.VISIBLE : View.GONE);
        // 숫자는 가장 많이 겹친 칸에만 쓴다. 모든 칸에 쓰면 어디가 제일 많은지 오히려 안 보인다
        boolean numbered = showCounts && !confirmed && count > 0 && count == maxCount;
        holder.tvCount.setVisibility(numbered ? View.VISIBLE : View.GONE);
        if (numbered) {
            holder.tvCount.setText(String.valueOf(count));
            // 진한 칸 위에는 on_primary 글자, 연한 칸 위에는 primary 글자 (어두운 화면에서는 ink — grid_count_faint 토큰)
            holder.tvCount.setTextColor(ContextCompat.getColor(c,
                    count * 2 >= memberCount ? R.color.on_primary : R.color.grid_count_faint));
        }
        holder.itemView.setContentDescription(key);
        holder.itemView.setClickable(editable);
        // 손가락 터치는 DragPainter 가 먼저 받는다. 클릭은 TalkBack 으로 칸을 고를 때를 위해 남긴다
        holder.itemView.setOnClickListener(editable ? v -> listener.onCellClick(key) : null);
    }

    /** 칸 하나와 범례 한 칸이 같은 규칙으로 칠해지도록 밖에서도 쓴다 */
    static GradientDrawable cellBackground(Context c, int count, int memberCount, boolean selected, boolean confirmed) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(c, 6));
        int primary = ContextCompat.getColor(c, R.color.primary);
        int surface = ContextCompat.getColor(c, R.color.surface);
        if (confirmed) {
            bg.setColor(primary);
            bg.setStroke(Ui.dp(c, 2), ContextCompat.getColor(c, R.color.ink));   // F-33
            return bg;
        }
        if (count == 0) {
            bg.setColor(surface);
        } else {
            // 사람마다 다른 색을 쓰지 않고 primary 의 투명도만 바꾼다 (마스터 6.3). 진하기는 사람 수 ÷ 팀원 수에 비례 (F-17)
            // 한 명만 칠한 칸도 바탕과 또렷이 갈리게 20% 에서 시작한다 (5명이면 36 · 52 · 68 · 84 · 100%)
            float ratio = Math.min(1f, count / (float) memberCount);
            bg.setColor(ColorUtils.setAlphaComponent(primary, Math.round((0.2f + 0.8f * ratio) * 255)));
        }
        if (selected) bg.setStroke(Ui.dp(c, 2), primary);
        else bg.setStroke(Ui.dp(c, 1), ContextCompat.getColor(c, R.color.border));
        return bg;
    }

    @Override
    public int getItemCount() {
        return DAYS.length * HOURS;
    }

    /**
     * 처음 누른 칸이 동작을 정한다. 빈 칸에서 시작하면 칠하고, 칠한 칸에서 시작하면 지운다.
     * 옆 요일이 잘못 칠해지지 않게 처음 누른 요일 열만 바꾼다.
     */
    private class DragPainter extends RecyclerView.SimpleOnItemTouchListener {
        private int column, lastRow, touchSlop;
        private float downY;
        private boolean select, moved;

        @Override
        public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
            // 읽기 전용이면 터치를 뺏지 않아 격자 위에서도 화면이 스크롤된다
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN || !editable) return false;
            // 칸 사이 틈을 눌러도 놓치지 않게 자식 뷰가 아니라 좌표로 칸을 찾는다
            column = clamp((int) (e.getX() * DAYS.length / rv.getWidth()), DAYS.length);
            lastRow = rowAt(rv, e.getY());
            downY = e.getY();
            moved = false;
            touchSlop = ViewConfiguration.get(rv.getContext()).getScaledTouchSlop();
            select = !mine.contains(keyAt(lastRow * DAYS.length + column));
            // 바깥 NestedScrollView 가 위아래 움직임을 스크롤로 가져가지 않게 막는다
            rv.getParent().requestDisallowInterceptTouchEvent(true);
            apply(lastRow, lastRow);
            return true;
        }

        @Override
        public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    // 탭하다 손이 조금 떨려 칸 경계를 넘어도 옆 칸이 칠해지지 않게 한다
                    if (!moved && Math.abs(e.getY() - downY) < touchSlop) return;
                    moved = true;
                    int row = rowAt(rv, e.getY());
                    if (row != lastRow) {
                        // 빠르게 밀면 MOVE 가 칸을 건너뛰므로 사이 칸까지 채운다
                        apply(Math.min(lastRow, row), Math.max(lastRow, row));
                        lastRow = row;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (!erasing.isEmpty()) {
                        Set<String> keys = new HashSet<>(erasing);
                        erasing.clear();
                        // 화면이 저장 못 하는 상태여도 흐린 칸이 남지 않게 먼저 되돌린다
                        notifyDataSetChanged();
                        dragListener.onDragPaint(keys, false);
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    erasing.clear();
                    notifyDataSetChanged();
                    break;
                default:
                    break;
            }
        }

        private void apply(int fromRow, int toRow) {
            Set<String> keys = new HashSet<>();
            for (int r = fromRow; r <= toRow; r++) {
                int position = r * DAYS.length + column;
                String key = keyAt(position);
                if (select) {
                    keys.add(key);
                } else if (mine.contains(key) && erasing.add(key)) {
                    notifyItemChanged(position);
                }
            }
            if (select) dragListener.onDragPaint(keys, true);
        }

        private int rowAt(RecyclerView rv, float y) {
            return clamp((int) (y * HOURS / rv.getHeight()), HOURS);
        }

        private int clamp(int value, int size) {
            return Math.max(0, Math.min(size - 1, value));
        }
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivCheck;
        final TextView tvCount;
        final View viewMine;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivCheck = itemView.findViewById(R.id.ivCheck);
            tvCount = itemView.findViewById(R.id.tvCount);
            viewMine = itemView.findViewById(R.id.viewMine);
        }
    }
}
