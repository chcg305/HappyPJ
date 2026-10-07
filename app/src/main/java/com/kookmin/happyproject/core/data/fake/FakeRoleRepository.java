package com.kookmin.happyproject.core.data.fake;

import com.kookmin.happyproject.core.data.RoleRepository;
import com.kookmin.happyproject.core.model.Member;
import com.kookmin.happyproject.core.model.Task;

import java.util.List;

/** 역할 담당자가 실제 구현을 만들 때까지 화면을 띄워 주는 가짜 */
public class FakeRoleRepository implements RoleRepository {

    @Override public List<Task> unassignedTasks(long teamId) { return SampleData.unassignedTasks(); }
    @Override public List<Task> myTasks(long teamId, long uid) { return SampleData.myTasks(); }
    @Override public void take(long taskId, long uid) { }
    @Override public void drop(long taskId) { }
    @Override public long addTask(long teamId, String title, String phase, int estHours) { return 0; }
    @Override public void updateTask(long taskId, String title, String phase, int estHours) { }
    @Override public void deleteTask(long taskId) { }
    @Override public List<Member> workloads(long teamId) { return SampleData.members(); }
    @Override public void setRoleName(long teamId, long uid, String roleName) { }
    @Override public void vote(long teamId, long voterUid, long targetUid) { }

    @Override
    public int voteCount(long teamId, long targetUid) {
        return targetUid == 2 ? 3 : (targetUid == 1 ? 1 : 0);
    }

    @Override public long confirmLeader(long teamId) { return 2; }
}
