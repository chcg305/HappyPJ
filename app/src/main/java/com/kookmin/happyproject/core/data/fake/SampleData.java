package com.kookmin.happyproject.core.data.fake;

import com.kookmin.happyproject.core.model.DocSlot;
import com.kookmin.happyproject.core.model.Member;
import com.kookmin.happyproject.core.model.NewsItem;
import com.kookmin.happyproject.core.model.Task;
import com.kookmin.happyproject.core.model.TimeSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * 화면 모양을 확인하려고 만든 가짜 자료다.  담당 : 몸통(공통)
 *
 * 여기 있는 사람 이름과 업무는 실제 자료가 아니라 UI 확인용이다.
 * 자기 모듈을 다 만든 사람은 Repos 에서 자기 줄을 실제 구현으로 바꾸면
 * 이 자료는 더 이상 쓰이지 않는다.
 *
 * 일부러 아래 경우를 섞어 두었다.
 *   · 업무를 하나도 안 맡은 사람 · 너무 많이 맡은 사람
 *   · 제목이 긴 제출 칸 · 채운 칸과 빈 칸
 *   · 겹치는 사람이 많은 시간과 아무도 없는 시간
 */
public final class SampleData {

    private SampleData() {}

    public static final String TEAM_NAME = "모바일프로그래밍 2팀";
    public static final String INVITE_CODE = "HP26QT";

    /** 데모용 사람 다섯. 로그인한 나는 members().get(0) 으로 본다 */
    public static List<Member> members() {
        List<Member> list = new ArrayList<>();
        list.add(member(1, "강상준", "#4B5CF2", "팀원", "", 8, 6));
        list.add(member(2, "박재현", "#1E9E6A", "팀원", "기획", 8, 12));   // 몰린 사람
        list.add(member(3, "islombek", "#E8851A", "팀원", "조사", 6, 4));
        list.add(member(4, "aigerim", "#7C4DFF", "팀원", "", 8, 0));      // 아직 없는 사람
        list.add(member(5, "진혁", "#D93025", "팀원", "발표", 10, 7));
        return list;
    }

    public static List<Task> unassignedTasks() {
        List<Task> list = new ArrayList<>();
        list.add(task(11, "경쟁사 분석", "기획", 3, 0, null, null));
        list.add(task(12, "인터뷰 질문 다듬기", "기획", 4, 0, null, null));
        list.add(task(13, "페르소나 정리", "조사", 3, 0, null, null));
        list.add(task(14, "정보 구조도", "설계", 5, 0, null, null));
        return list;
    }

    public static List<Task> myTasks() {
        List<Task> list = new ArrayList<>();
        list.add(task(1, "주제 기획서", "기획", 4, 1, "강상준", "#4B5CF2"));
        list.add(task(2, "여정 지도", "설계", 2, 1, "강상준", "#4B5CF2"));
        return list;
    }

    public static List<DocSlot> docSlots() {
        List<DocSlot> list = new ArrayList<>();
        list.add(doc(1, "기획", "주제 기획서", "https://docs.example.com/plan", "강상준"));
        list.add(doc(2, "기획", "인터뷰 질문", "", null));
        list.add(doc(3, "기획", "경쟁사 분석", "", null));
        list.add(doc(4, "조사", "인터뷰 기록", "https://docs.example.com/interview", "박재현"));
        list.add(doc(5, "조사", "녹취 요약", "", null));
        list.add(doc(6, "조사", "페르소나", "", null));
        list.add(doc(7, "설계", "여정 지도", "", null));
        list.add(doc(8, "설계", "정보 구조도", "", null));
        list.add(doc(9, "설계", "와이어", "", null));
        list.add(doc(10, "발표", "중간발표 PPT 와 발표 대본 초안", "", null));
        list.add(doc(11, "발표", "발표 대본", "", null));
        list.add(doc(12, "발표", "최종 보고서", "", null));
        return list;
    }

    /** 월~금 X 10시~17시 마흔 칸 */
    public static List<TimeSlot> timeSlots() {
        List<TimeSlot> list = new ArrayList<>();
        for (int day = 0; day < 5; day++) {
            for (int hour = 10; hour < 18; hour++) {
                TimeSlot s = new TimeSlot();
                s.day = day; s.hour = hour;
                s.count = count(day, hour);
                s.mine = (day == 1 && hour >= 14 && hour <= 16);
                s.confirmed = (day == 1 && hour == 15);
                list.add(s);
            }
        }
        return list;
    }

    private static int count(int day, int hour) {
        if (day == 1 && hour == 15) return 5;        // 모두 되는 시간
        if (day == 1 && (hour == 14 || hour == 16)) return 4;
        if (day == 3 && hour >= 13 && hour <= 15) return 3;
        if (day == 0 && hour >= 16) return 2;
        if (day == 4) return 0;                      // 아무도 안 되는 날
        return (day + hour) % 3;
    }

    public static List<NewsItem> news() {
        List<NewsItem> list = new ArrayList<>();
        list.add(news(1, "회의확정", "회의가 화요일 15시로 정해졌어요", "다섯 명 모두 되는 시간이에요", "10월 7일"));
        list.add(news(2, "기한조정", "박재현님이 기한을 미루고 싶어 해요", "다른 과목 시험이 겹쳤어요", "10월 6일"));
        list.add(news(3, "문서등록", "강상준님이 주제 기획서를 올렸어요", "", "10월 5일"));
        list.add(news(4, "문서등록", "팀이 만들어졌어요", "제출 칸 12개가 자동으로 생겼습니다", "10월 5일"));
        return list;
    }

    // ───────── 만들기 도우미 ─────────

    private static Member member(long uid, String name, String color, String role,
                                 String roleName, int weekly, int assigned) {
        Member m = new Member();
        m.uid = uid; m.name = name; m.color = color; m.role = role;
        m.roleName = roleName; m.weeklyHours = weekly; m.assignedHours = assigned;
        return m;
    }

    private static Task task(long id, String title, String phase, int est,
                             long uid, String name, String color) {
        Task t = new Task();
        t.taskId = id; t.title = title; t.phase = phase; t.estHours = est;
        t.assigneeUid = uid; t.assigneeName = name; t.assigneeColor = color;
        t.dueDate = ""; t.status = uid == 0 ? "대기" : "진행";
        return t;
    }

    private static DocSlot doc(long id, String phase, String title, String link, String by) {
        DocSlot d = new DocSlot();
        d.slotId = id; d.phase = phase; d.title = title; d.link = link; d.filledByName = by;
        return d;
    }

    private static NewsItem news(long id, String type, String title, String body, String at) {
        NewsItem n = new NewsItem();
        n.newsId = id; n.type = type; n.title = title; n.body = body; n.createdAt = at;
        return n;
    }
}
