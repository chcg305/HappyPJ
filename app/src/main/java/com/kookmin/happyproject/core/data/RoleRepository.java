package com.kookmin.happyproject.core.data;

import com.kookmin.happyproject.core.model.Member;
import com.kookmin.happyproject.core.model.Task;

import java.util.List;

/**
 * 업무 나누기 · 업무량 · 팀장 뽑기.  담당 : 역할 담당자
 *
 * 화면 : RoleFragment (탭 3개)
 * 비어 있을 때 : 주인 없는 업무가 0개면 "모든 업무에 담당자가 있어요"
 * 이번 단계에서 하지 않는 것 : 업무 순서 바꾸기, 하위 업무
 */
public interface RoleRepository {

    /** 아직 주인이 없는 업무 */
    List<Task> unassignedTasks(long teamId);

    /** 내가 맡은 업무 */
    List<Task> myTasks(long teamId, long uid);

    /** 업무를 가져간다 */
    void take(long taskId, long uid);

    /** 맡은 업무를 놓는다 */
    void drop(long taskId);

    /** 업무를 직접 만든다. 만들어진 taskId */
    long addTask(long teamId, String title, String phase, int estHours);

    /** 업무 내용을 고친다 */
    void updateTask(long taskId, String title, String phase, int estHours);

    /** 업무를 지운다 */
    void deleteTask(long taskId);

    /** 사람별 맡은 시간 (Member.assignedHours 가 채워져서 온다) */
    List<Member> workloads(long teamId);

    /** 이 사람이 역할 이름을 적는다 (기획 · 개발 …) */
    void setRoleName(long teamId, long uid, String roleName);

    /** 팀장 투표 */
    void vote(long teamId, long voterUid, long targetUid);
    int voteCount(long teamId, long targetUid);

    /** 표가 가장 많은 사람을 팀장으로 확정한다. 확정된 사람 uid, 못 하면 0 */
    long confirmLeader(long teamId);
}
