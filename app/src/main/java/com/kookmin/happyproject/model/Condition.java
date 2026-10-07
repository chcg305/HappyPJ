package com.kookmin.happyproject.model;

import java.util.Map;

public class Condition {
    public String week;              // 문서 id, 예: "2026-W40"
    public Map<String, Integer> counts;  // 키: "여유" · "괜찮음" · "빠듯" · "버거움" — 보낸 사람 저장 안 함

    public Condition() {}
}
