package com.kookmin.happyproject.role;

import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;

import java.util.ArrayList;
import java.util.List;

/**
 * 기여도 점수 계산 (v1.8, 11/16 스프린트 리뷰).  화면에 기대지 않는 순수 계산만 둔다.
 * 크레딧 세그 · 계산 방법 시트 · 업무 줄이 모두 여기 것을 써서, 같은 업무가 화면마다 다른 점수로 보이지 않게 한다.
 *
 *   점수 = 예상 시간 × 난이도 가중치(하 1 · 중 2 · 상 3)
 *   예상 시간 : 항목이 꺼졌거나 값이 비었으면(0 이하) 1시간
 *   난이도    : 항목이 꺼졌거나 값이 비었거나 팀장 승인 전이면 "중"
 *
 * 둘 다 꺼지면 모든 업무가 같은 점수(1 × 2)라서 지분이 끝낸 건수 비율과 같아진다.
 * 점수는 저장하지 않고 볼 때마다 지금 양식(Team)으로 계산한다 — 양식을 바꾸면 지난 업무도 바로 새 양식을 따른다.
 * 우선순위 · 마감은 정리용이라 점수에 넣지 않는다.
 */
final class CreditScore {

    /** 예상 시간이 없을 때 세는 시간 */
    static final int BLANK_HOURS = 1;

    private CreditScore() {}

    static boolean hoursOn(Team form) {
        return Team.fieldOn(form, Team.FIELD_HOURS);
    }

    static boolean difficultyOn(Team form) {
        return Team.fieldOn(form, Team.FIELD_DIFFICULTY);
    }

    /** 업무에 적힌 난이도. 1 · 2 · 3 이 아니면 빈 값(null) */
    static Integer written(Task t) {
        Integer d = t.difficulty;
        return d != null && d >= Task.DIFFICULTY_LOW && d <= Task.DIFFICULTY_HIGH ? d : null;
    }

    /** 난이도를 적었지만 팀장이 아직 승인하지 않았나 */
    static boolean pending(Task t) {
        return written(t) != null && !t.difficultyApproved;
    }

    static boolean hoursBlank(Task t) {
        return t.estHours <= 0;
    }

    /** 점수에 쓰는 시간 */
    static int hours(Task t, Team form) {
        return hoursOn(form) && !hoursBlank(t) ? t.estHours : BLANK_HOURS;
    }

    /** 점수에 쓰는 난이도(1 · 2 · 3). 승인된 값만 그대로 쓰고 나머지는 "중" */
    static int level(Task t, Team form) {
        Integer d = written(t);
        return difficultyOn(form) && d != null && t.difficultyApproved ? d : Task.DIFFICULTY_MID;
    }

    /** 가중치는 하 1 · 중 2 · 상 3 으로 고정이다. 숫자가 난이도 값과 같지만, 나중에 달라져도 여기만 고치면 되게 따로 둔다 */
    static int weight(int level) {
        return level;
    }

    static int score(Task t, Team form) {
        return hours(t, form) * weight(level(t, form));
    }

    /** 켜진 점수 항목 가운데 이 업무에 비어 있는 것이 있나 — 있으면 맡은 사람이 값을 적어 수정 요청을 보낼 수 있다 */
    static boolean hasBlank(Task t, Team form) {
        return (hoursOn(form) && hoursBlank(t)) || (difficultyOn(form) && written(t) == null);
    }

    /** 팀장 승인을 기다리는 난이도가 있는 업무. 난이도 항목이 꺼져 있으면 물을 것이 없어 빈 목록 */
    static List<Task> waitingDifficulty(List<Task> tasks, Team form) {
        List<Task> out = new ArrayList<>();
        if (!difficultyOn(form)) return out;
        for (Task t : tasks) if (pending(t)) out.add(t);
        return out;
    }
}
