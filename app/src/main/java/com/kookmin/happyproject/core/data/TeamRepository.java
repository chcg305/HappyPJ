package com.kookmin.happyproject.core.data;

import com.kookmin.happyproject.core.model.Member;
import com.kookmin.happyproject.core.model.Team;

import java.util.List;

/**
 * 팀 만들기 · 참여 · 팀원 목록.  담당 : 몸통(공통) — 이 파일은 고치지 않는다.
 *
 * 화면 : TeamCreateActivity, TeamInviteActivity, TeamJoinActivity
 */
public interface TeamRepository {

    /** 팀을 만들고 템플릿에 맞는 업무와 제출 칸을 함께 생성한다. 만들어진 teamId */
    long create(String name, long leaderUid, String dueDate, String template);

    /** 초대 코드로 팀 찾기. 없으면 null */
    Team byCode(String inviteCode);

    /** 팀에 들어가기 */
    void join(long teamId, long uid, String role);

    /** 이 사람이 속한 팀. 없으면 0 */
    long myTeam(long uid);

    /** 팀 하나. 없으면 null */
    Team team(long teamId);

    /** 팀원 목록. 가입 순서 */
    List<Member> members(long teamId);
}
