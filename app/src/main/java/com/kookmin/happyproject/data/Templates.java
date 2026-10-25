package com.kookmin.happyproject.data;

/**
 * 템플릿이 만들어 줄 단계와 업무(= 제출 칸).
 * 팀을 만들 때와 팀 만들기 화면의 미리보기가 같은 표를 보게 한다.
 * 설계 원칙 1 "빈 판으로 시작하지 않는다" — 직접 만들기도 칸 하나는 깔아 준다.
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

    /** phases()와 같은 순서. 한 줄이 한 단계의 업무 이름들이다 */
    public static String[][] titles(String template) {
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

    public static int count(String template) {
        int n = 0;
        for (String[] row : titles(template)) n += row.length;
        return n;
    }
}
