package com.kookmin.happyproject.core.data;

/**
 * 템플릿이 만들어 줄 단계와 제출 칸.  담당 : 몸통(공통)
 *
 * 팀을 만들 때와 화면에서 미리 보여 줄 때가 같은 표를 보게 한다.
 */
public final class Templates {

    public static final String MID = "중간발표";
    public static final String FINAL = "최종발표";
    public static final String CUSTOM = "직접 만들기";

    private Templates() {}

    public static String[] phases(String template) {
        if (FINAL.equals(template)) return new String[]{"기획", "조사", "설계", "구현", "발표"};
        if (CUSTOM.equals(template)) return new String[]{"기획"};
        return new String[]{"기획", "조사", "설계", "발표"};
    }

    public static String[][] slotTitles(String template) {
        if (FINAL.equals(template)) return new String[][]{
                {"주제 기획서", "인터뷰 질문", "경쟁사 분석"},
                {"인터뷰 기록", "녹취 요약", "페르소나"},
                {"여정 지도", "정보 구조도", "와이어"},
                {"화면 개발", "데이터 연결", "시연 영상"},
                {"최종발표 PPT", "발표 대본", "최종 보고서"}
        };
        if (CUSTOM.equals(template)) return new String[][]{{"첫 제출 칸"}};
        return new String[][]{
                {"주제 기획서", "인터뷰 질문", "경쟁사 분석"},
                {"인터뷰 기록", "녹취 요약", "페르소나"},
                {"여정 지도", "정보 구조도", "와이어"},
                {"중간발표 PPT", "발표 대본", "최종 보고서"}
        };
    }

    public static int slotCount(String template) {
        int n = 0;
        for (String[] row : slotTitles(template)) n += row.length;
        return n;
    }
}
