package com.kookmin.happyproject.data;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.MeetingPoll;
import com.kookmin.happyproject.model.Notice;
import com.kookmin.happyproject.model.Slot;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.User;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;

/**
 * 가짜 저장소에 미리 넣어 두는 샘플. 피그마 v2 목업의 장면(수아·지훈의 대화, 녹취 요약 기한 조정)을 그대로 재현한다.
 * 데모 계정 — demo@happy.kr / happy1234 (adb input text로 넣을 수 있게 영문만 쓴다)
 * 실제 Firestore로 바꾸면 이 파일은 지운다.
 */
final class DemoData {

    static final String DEMO_EMAIL = "demo@happy.kr";
    static final String DEMO_PASSWORD = "happy1234";

    private DemoData() {}

    static void seed(FirestoreRepo r) {
        User me = r.newUser("상준", DEMO_EMAIL);
        r.passwords.put(DEMO_EMAIL, DEMO_PASSWORD);
        User sua = r.newUser("수아", "sua@happy.kr");
        User jihun = r.newUser("지훈", "jihun@happy.kr");
        User seoyeon = r.newUser("서연", "seoyeon@happy.kr");
        User minjae = r.newUser("민재", "minjae@happy.kr");

        // ── 프로젝트 1: 지금 한창 진행 중인 팀 ──
        FirestoreRepo.TeamBox box = r.newTeam("모바일프로그래밍 팀플", Templates.MID, FirestoreRepo.daysFromNow(9));
        for (User u : new User[]{sua, me, jihun, seoyeon, minjae}) r.addMember(box, u, "팀원");
        box.team.leaderUid = sua.uid;
        box.members.get(sua.uid).role = "팀장";
        box.members.get(sua.uid).roleName = "기획";
        box.members.get(me.uid).roleName = "발표";
        box.members.get(jihun.uid).roleName = "조사";
        box.members.get(seoyeon.uid).roleName = "조사";
        box.members.get(minjae.uid).roleName = "설계";

        String[] phases = Templates.phases(Templates.MID);
        String[][] titles = Templates.titles(Templates.MID);
        // 업무마다 담당자와 상태를 정해 둔다. 역할 탭의 업무량·진행 막대가 바로 그려지도록
        User[] owner = {sua, me, me, sua, jihun, seoyeon, seoyeon, minjae, null, minjae, jihun, null};
        String[] status = {"완료", "완료", "진행", "완료", "진행", "대기", "대기", "진행", "대기", "대기", "대기", "대기"};
        int k = 0;
        for (int i = 0; i < phases.length; i++) {
            for (int j = 0; j < titles[i].length; j++, k++) {
                Task t = r.newTask(box, titles[i][j], phases[i], 2 + (k % 4), k % 3 == 0 ? "높음" : "보통");
                t.assigneeUid = owner[k] == null ? "" : owner[k].uid;
                t.status = status[k];
                t.dueDate = FirestoreRepo.daysFromNow(k / 2 - 1);
                Slot s = r.newSlot(box, titles[i][j], phases[i], j);
                s.taskId = t.taskId;
                if ("완료".equals(status[k])) {
                    s.assigneeUid = t.assigneeUid;
                    s.filledAt = FirestoreRepo.daysFromNow(-3 + k);
                    s.linkUrl = "https://docs.google.com/document/d/demo" + k;
                }
            }
        }
        Task summary = byTitle(box, "녹취 요약");

        MeetingPoll poll = new MeetingPoll();
        poll.pollId = "poll1";
        poll.title = "2주차 회의";
        poll.from = FirestoreRepo.daysFromNow(0);
        poll.to = FirestoreRepo.daysFromNow(5);
        poll.minutes = 60;
        poll.confirmedSlot = "화-15";
        box.poll = poll;
        box.votes.put(sua.uid, new ArrayList<>(Arrays.asList("화-14", "화-15", "수-10", "목-16")));
        box.votes.put(jihun.uid, new ArrayList<>(Arrays.asList("화-15", "수-10", "수-11")));
        box.votes.put(seoyeon.uid, new ArrayList<>(Arrays.asList("화-15", "목-16")));

        r.notice(box, "회의확정", "", "회의가 화요일 15시로 정해졌어요", minutesAgo(165)).senderUid = sua.uid;
        r.message(box, sua.uid, "인터뷰 기록 올렸어! 문서 탭 조사 칸에 넣어뒀으니 확인해 줘", minutesAgo(23));
        r.message(box, jihun.uid, "녹취 요약은 시험 끝나고 바로 할게", minutesAgo(15));

        DelayRequest req = new DelayRequest();
        req.reqId = "req1";
        req.taskId = summary.taskId;
        req.requesterUid = jihun.uid;
        req.oldDue = summary.dueDate;
        summary.dueDate = FirestoreRepo.daysFromNow(3);
        req.newDue = summary.dueDate;
        req.reason = "다른 과목 시험";
        req.scope = "팀 전체";
        req.acks = new ArrayList<>(Arrays.asList(sua.uid));
        req.createdAt = minutesAgo(10);
        box.delays.put(req.reqId, req);
        Notice asked = r.notice(box, "지연요청", "", "지훈님이 녹취 요약 기한 조정을 요청했어요", minutesAgo(10));
        asked.senderUid = jihun.uid;
        asked.refId = req.reqId;

        r.message(box, me.uid, "오케이, 확인! 나도 내일까지 경쟁 앱 조사 올릴게", minutesAgo(4));
        r.notice(box, "문서등록", "", "수아님이 인터뷰 기록을 올렸어요", minutesAgo(2)).senderUid = sua.uid;

        // ── 프로젝트 2: 홈 목록이 여러 개로 보이도록 막 시작한 팀 ──
        FirestoreRepo.TeamBox hci = r.newTeam("HCI 팀프로젝트", Templates.FINAL, FirestoreRepo.daysFromNow(23));
        for (User u : new User[]{me, seoyeon, minjae}) r.addMember(hci, u, "팀원");
        String[] fp = Templates.phases(Templates.FINAL);
        String[][] ft = Templates.titles(Templates.FINAL);
        for (int i = 0; i < fp.length; i++) {
            for (int j = 0; j < ft[i].length; j++) {
                Task t = r.newTask(hci, ft[i][j], fp[i], 3, "보통");
                t.dueDate = FirestoreRepo.phaseDue(hci.team.dueDate, i, fp.length);
                r.newSlot(hci, ft[i][j], fp[i], j).taskId = t.taskId;
            }
        }
        byTitle(hci, "주제 기획서").assigneeUid = me.uid;
        r.message(hci, seoyeon.uid, "주제는 다음 주 월요일까지 하나씩 생각해 오기!", minutesAgo(300));
    }

    private static Task byTitle(FirestoreRepo.TeamBox box, String title) {
        for (Task t : box.tasks.values()) if (t.title.equals(title)) return t;
        throw new IllegalStateException(title);
    }

    // 샘플 시각을 "지금 − n분"으로 둔다. 시각을 고정하면 오전에 시연할 때 새로 보낸 메시지가 샘플보다 위로 정렬된다
    private static Timestamp minutesAgo(int minutes) {
        return new Timestamp(new Date(System.currentTimeMillis() - minutes * 60_000L));
    }
}
