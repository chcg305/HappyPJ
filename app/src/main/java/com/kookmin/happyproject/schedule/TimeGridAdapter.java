package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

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
 */
public class TimeGridAdapter extends RecyclerView.Adapter<TimeGridAdapter.ViewHolder> {

    public static final String[] DAYS = {"월", "화", "수", "목", "금"};
    public static final int FIRST_HOUR = 9;
    public static final int LAST_HOUR = 17;
    public static final int HOURS = LAST_HOUR - FIRST_HOUR + 1;

    public interface OnCellClick {
        void onCellClick(String slotKey);
    }

    private final OnCellClick listener;
    private Map<String, Integer> counts = new HashMap<>();
    private Set<String> mine = new HashSet<>();
    private int memberCount = 1;
    private String confirmedSlot = "";
    private boolean editable = true;

    public TimeGridAdapter(OnCellClick listener) {
        this.listener = listener;
    }

    /** 칸 이름은 "요일-시" (예 "화-15") — 계약 3.4 */
    public static String keyAt(int position) {
        return DAYS[position % DAYS.length] + "-" + (FIRST_HOUR + position / DAYS.length);
    }

    public void setData(Map<String, Integer> counts, Set<String> mine, int memberCount,
                        String confirmedSlot, boolean editable) {
        this.counts = counts;
        this.mine = mine;
        this.memberCount = Math.max(1, memberCount);
        this.confirmedSlot = confirmedSlot == null ? "" : confirmedSlot;
        this.editable = editable;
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

        holder.itemView.setBackground(cellBackground(c, count, memberCount, mine.contains(key), confirmed));
        holder.ivCheck.setVisibility(confirmed ? View.VISIBLE : View.GONE);
        holder.itemView.setContentDescription(key);
        holder.itemView.setClickable(editable);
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
            float ratio = Math.min(1f, count / (float) memberCount);
            bg.setColor(ColorUtils.setAlphaComponent(primary, Math.round(ratio * 255)));
        }
        if (selected) bg.setStroke(Ui.dp(c, 2), primary);
        else bg.setStroke(Ui.dp(c, 1), ContextCompat.getColor(c, R.color.border));
        return bg;
    }

    @Override
    public int getItemCount() {
        return DAYS.length * HOURS;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivCheck;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivCheck = itemView.findViewById(R.id.ivCheck);
        }
    }
}
