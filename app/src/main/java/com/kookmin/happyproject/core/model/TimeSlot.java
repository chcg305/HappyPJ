package com.kookmin.happyproject.core.model;

/** 회의 시간표의 한 칸 (요일 X 시각) */
public class TimeSlot {
    public int day;        // 0 = 월 … 4 = 금
    public int hour;       // 10 = 10시
    public int count;      // 이 칸이 된다고 한 사람 수
    public boolean mine;   // 내가 칠한 칸인가
    public boolean confirmed;  // 회의로 확정된 칸인가

    public TimeSlot() {}
}
