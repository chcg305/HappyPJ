package com.kookmin.happyproject.core.data.fake;

import com.kookmin.happyproject.core.data.HomeRepository;
import com.kookmin.happyproject.core.model.Task;

import java.util.List;

/** 홈 담당자가 실제 구현을 만들 때까지 화면을 띄워 주는 가짜.  지우지 말고 그대로 둔다 */
public class FakeHomeRepository implements HomeRepository {

    @Override public int filledSlotCount(long teamId) { return 2; }
    @Override public int totalSlotCount(long teamId) { return 12; }
    @Override public int assignedTaskCount(long teamId) { return 8; }
    @Override public int totalTaskCount(long teamId) { return 12; }
    @Override public List<Task> myTasks(long teamId, long uid) { return SampleData.myTasks(); }
    @Override public String overloadedMemberName(long teamId) { return "박재현"; }
}
