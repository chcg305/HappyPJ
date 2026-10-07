package com.kookmin.happyproject.core.data.fake;

import com.kookmin.happyproject.core.data.ScheduleRepository;
import com.kookmin.happyproject.core.model.TimeSlot;

import java.util.List;

/** 일정 담당자가 실제 구현을 만들 때까지 화면을 띄워 주는 가짜 */
public class FakeScheduleRepository implements ScheduleRepository {

    @Override
    public List<TimeSlot> slots(long teamId, long uid) { return SampleData.timeSlots(); }

    @Override
    public void toggleMySlot(long teamId, long uid, int day, int hour) {
        // 가짜라서 저장하지 않는다
    }

    @Override
    public TimeSlot bestSlot(long teamId) {
        for (TimeSlot s : SampleData.timeSlots()) if (s.count == 5) return s;
        return null;
    }

    @Override
    public void confirmMeeting(long teamId, int day, int hour) { }

    @Override
    public TimeSlot confirmedMeeting(long teamId) {
        for (TimeSlot s : SampleData.timeSlots()) if (s.confirmed) return s;
        return null;
    }
}
