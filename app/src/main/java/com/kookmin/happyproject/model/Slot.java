package com.kookmin.happyproject.model;

public class Slot {
    public String slotId;
    public String phase;     // "기획" | "조사" | "설계" | "발표" | "제출"
    public int order;
    public String title;
    public String assigneeUid;
    public String fileId;
    public String linkUrl;

    public Slot() {}
}
