package com.kookmin.happyproject.core.data;

import com.kookmin.happyproject.core.model.Task;

import java.util.List;

/**
 * 홈 화면이 쓰는 것.  담당 : 홈 담당자
 *
 * 화면 : HomeFragment
 * 들어오는 값 : teamId, uid
 * 비어 있을 때 : myTasks 가 빈 목록이면 "맡은 업무가 없어요" 안내를 띄운다
 * 이번 단계에서 하지 않는 것 : 알림 보내기, 주간 리포트
 */
public interface HomeRepository {

    /** 제출 칸 몇 개 중 몇 개가 채워졌는지 */
    int filledSlotCount(long teamId);
    int totalSlotCount(long teamId);

    /** 담당자가 정해진 업무 수 / 전체 업무 수 */
    int assignedTaskCount(long teamId);
    int totalTaskCount(long teamId);

    /** 내가 맡은 업무. 없으면 빈 목록 (null 을 돌려주지 않는다) */
    List<Task> myTasks(long teamId, long uid);

    /** 업무가 가장 많이 몰린 사람 이름. 몰린 사람이 없으면 null */
    String overloadedMemberName(long teamId);
}
