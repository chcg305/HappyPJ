package com.kookmin.happyproject.core.data;

import com.kookmin.happyproject.core.model.TimeSlot;

import java.util.List;

/**
 * 회의 시간 맞추기.  담당 : 일정 담당자
 *
 * 화면 : ScheduleFragment
 * 시간표 범위 : 월~금(0~4) X 10시~17시
 * 비어 있을 때 : 아무도 안 칠했으면 "아직 아무도 시간을 칠하지 않았어요"
 * 이번 단계에서 하지 않는 것 : 주 단위 이동, 구글 캘린더 연동
 */
public interface ScheduleRepository {

    /** 시간표 전체. 40칸(5일 X 8시간)을 모두 돌려준다 */
    List<TimeSlot> slots(long teamId, long uid);

    /** 내가 되는 시간으로 칠하거나 지운다 */
    void toggleMySlot(long teamId, long uid, int day, int hour);

    /** 가장 많이 겹치는 칸. 아무도 안 칠했으면 null */
    TimeSlot bestSlot(long teamId);

    /** 회의 시간을 확정한다 */
    void confirmMeeting(long teamId, int day, int hour);

    /** 확정된 회의. 없으면 null */
    TimeSlot confirmedMeeting(long teamId);
}
