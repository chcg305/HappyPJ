package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.List;

/**
 * 나의 업무노트 (v1.7). 프로젝트마다 사람마다 하나. 체크리스트와 메모를 적어 둔다.
 * 문서 ID 가 내 uid 라서 다른 사람 노트와 섞이지 않는다.
 */
public class WorkNote {
    public String memo;            // v1.7 처음의 단일 메모. 지금은 memos 로 옮기고 비워 둔다 (옛 노트를 읽을 때만 값이 있다)
    public List<Memo> memos;       // 제목 → 내용으로 여러 개 적는 메모장
    public List<Item> items;
    public Timestamp updatedAt;

    public WorkNote() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요

    /** 메모 하나 — 제목과 내용 */
    public static class Memo {
        public String title;
        public String body;

        public Memo() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요

        public Memo(String title, String body) {
            this.title = title;
            this.body = body;
        }
    }

    /** 체크리스트 한 줄 */
    public static class Item {
        public String text;
        public boolean done;

        public Item() {}     // Firestore가 자동 변환할 때 반드시 필요 — 지우지 마세요

        public Item(String text, boolean done) {
            this.text = text;
            this.done = done;
        }
    }

    /** 비어 있어도 null 이 되지 않게 맞춘다 */
    public WorkNote normalized() {
        if (items == null) items = new ArrayList<>();
        if (memos == null) memos = new ArrayList<>();
        // 단일 메모로 적어 둔 노트는 "메모"라는 제목의 메모 하나로 옮긴다
        if (memo != null && !memo.trim().isEmpty() && memos.isEmpty()) memos.add(new Memo("메모", memo));
        memo = "";
        return this;
    }
}
