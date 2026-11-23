package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.List;

public class Team {
    public String teamId;
    public String name;
    public String leaderUid;
    public String inviteCode;
    public Timestamp dueDate;
    public String template;
    public String plan;              // 한도 표를 고르는 값. 없으면 free (data/Limits)
    public boolean invitePublished;  // inviteCodes 안내 문서를 만들어 두었는가. 옛 팀을 팀장이 한 번만 채운다 (배포 준비)
    public boolean deleting;        // 프로젝트 삭제가 시작되면 새 참여와 팀장 교체를 막고 정리를 재시도한다
    public int memberCount;          // 인원 한도 확인용. 없는 옛 팀은 0 이라 members 를 직접 센다
    public List<String> phases;      // 단계 목록의 정본. 팀이 새 단계를 더할 수 있다 (v1.3)
    // 기여도 양식 — 팀장이 켠 항목의 키 (v1.8, 11/16). null 이면 아직 정하지 않은 팀이라 네 항목 모두 켠 것으로 본다.
    // 빈 목록은 "모두 껐다"는 뜻이라 null 과 다르다
    public List<String> creditFields;
    public long creditFormRevision;  // 양식을 바꿀 때마다 1 씩 오른다. 낡은 화면에서 온 저장을 걸러 낸다 (v1.8)

    // creditFields 에 들어가는 키. 저장되는 값이라 바꾸지 않는다
    public static final String FIELD_HOURS = "estHours";
    public static final String FIELD_PRIORITY = "priority";
    public static final String FIELD_DUE = "dueDate";
    public static final String FIELD_DIFFICULTY = "difficulty";
    public static final String[] CREDIT_FIELDS = {FIELD_HOURS, FIELD_PRIORITY, FIELD_DUE, FIELD_DIFFICULTY};

    /** 이 팀의 양식에서 그 항목이 켜져 있나. 팀을 못 읽었거나(null) 양식을 정하지 않은 팀은 모두 켠 것으로 본다 */
    public static boolean fieldOn(Team team, String field) {
        return team == null || team.creditFields == null || team.creditFields.contains(field);
    }

    public Team() {}
}
