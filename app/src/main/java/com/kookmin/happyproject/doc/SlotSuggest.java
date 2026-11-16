package com.kookmin.happyproject.doc;

import com.kookmin.happyproject.model.Slot;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * S-12 칸 추천 — 키워드 규칙 (F-30 ~ F-33).  담당 : 이슬롬벡
 *
 * 화면(ShareReceiveActivity)과 나눈 이유: 저장소도 Context 도 안 쓰는 순수한 계산이라
 * 나중에 단위 테스트를 붙이기 쉽고, 추천 규칙을 바꿀 때 화면 코드를 건드리지 않게 하려고.
 */
final class SlotSuggest {

    private SlotSuggest() {}

    /**
     * 칸을 보여 줄 순서로 정렬한다 — Team.phases 순서, 같은 단계 안에서는 order 순.
     * phases 에 없는 단계(옛 데이터, E-12)는 phases 뒤에, 미배치는 맨 뒤에 둔다 (F-31, Q-19).
     */
    static List<Slot> sorted(List<Slot> slots, List<String> phases) {
        List<Slot> out = new ArrayList<>(slots);
        Collections.sort(out, (a, b) -> {
            int pa = phaseRank(a, phases), pb = phaseRank(b, phases);
            if (pa != pb) return Integer.compare(pa, pb);
            if (pa == Integer.MAX_VALUE - 1) {
                // phases 에 없는 단계끼리는 이름으로 묶어 같은 단계가 흩어지지 않게 한다
                int byName = safe(a.phase).compareTo(safe(b.phase));
                if (byName != 0) return byName;
            }
            return Integer.compare(a.order, b.order);
        });
        return out;
    }

    /**
     * 받은 글자에 칸 이름의 낱말이 들어 있는 첫 칸을 돌려준다. 없으면 null (F-30, F-32).
     * sortedSlots 는 sorted() 로 정렬한 목록이어야 한다 — 여럿 맞으면 앞선 칸이 이긴다 (F-31).
     */
    static Slot recommend(String sharedText, List<Slot> sortedSlots) {
        String haystack = normalize(sharedText);
        if (haystack.isEmpty()) return null;
        for (Slot slot : sortedSlots) {
            for (String word : words(slot.title)) {
                if (haystack.contains(word)) return slot;
            }
        }
        return null;
    }

    /**
     * 노션 · 드라이브 주소에는 문서 제목이 %EA%B2%BD… 처럼 인코딩돼 들어 있다.
     * 풀어 두지 않으면 한글 칸 이름이 절대 맞지 않는다.
     */
    private static String normalize(String text) {
        if (text == null) return "";
        String decoded = text;
        try {
            // '+' 를 공백으로 바꾸는 URLDecoder 규칙은 낱말 찾기에 해가 없다
            decoded = URLDecoder.decode(text, "UTF-8");
        } catch (Exception ignored) {
            // 깨진 % 가 섞인 글자 — 원래 글자로 찾는다
        }
        return decoded.toLowerCase(Locale.ROOT);
    }

    /**
     * 칸 이름을 낱말로 나눈다. 한 글자 낱말("첫", "및")은 거의 모든 주소에 우연히 들어 있어
     * 추천을 망치므로 두 글자 이상만 쓴다.
     */
    private static List<String> words(String title) {
        List<String> out = new ArrayList<>();
        if (title == null) return out;
        StringBuilder cur = new StringBuilder();
        String lower = title.toLowerCase(Locale.ROOT);
        for (int i = 0; i <= lower.length(); i++) {
            char c = i < lower.length() ? lower.charAt(i) : ' ';
            if (Character.isLetterOrDigit(c)) {
                cur.append(c);
            } else {
                if (cur.length() >= 2) out.add(cur.toString());
                cur.setLength(0);
            }
        }
        return out;
    }

    private static int phaseRank(Slot s, List<String> phases) {
        String p = safe(s.phase);
        if (p.isEmpty()) return Integer.MAX_VALUE;            // 미배치는 맨 뒤 (Q-19)
        int idx = phases == null ? -1 : phases.indexOf(p);
        return idx >= 0 ? idx : Integer.MAX_VALUE - 1;      // 모르는 단계는 phases 뒤 (E-12)
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
