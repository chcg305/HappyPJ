package com.kookmin.happyproject.core.model;

/** 제출 칸 하나. 링크를 넣으면 채워진 것으로 본다 */
public class DocSlot {
    public long slotId;
    public String phase;
    public String title;
    public String link;          // 비어 있으면 아직 안 낸 칸
    public String filledByName;

    public boolean isFilled() { return link != null && !link.isEmpty(); }

    public DocSlot() {}
}
