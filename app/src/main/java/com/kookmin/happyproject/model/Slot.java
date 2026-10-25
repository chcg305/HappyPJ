package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

public class Slot {
    public String slotId;
    public String phase;     // 그 팀의 Team.phases 중 하나. "" 이면 미배치 (v1.3)
    public int order;
    public String title;
    public String assigneeUid;   // 칸을 채운 사람 (saveSlotLink가 쓴다, v1.4)
    public String taskId;        // 이 칸을 만든 업무. 빈 칸의 D-day는 업무 dueDate로 보여 준다 (v1.4)
    public Timestamp filledAt;   // 채운 때. 없으면 null (v1.4)
    public String fileId;
    public String linkUrl;

    public Slot() {}
}
