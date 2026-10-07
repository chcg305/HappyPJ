package com.kookmin.happyproject.core.data;

import com.kookmin.happyproject.core.model.DocSlot;

import java.util.List;

/**
 * 제출 칸 채우기.  담당 : 문서 담당자
 *
 * 화면 : DocFragment
 * 돌려주는 순서 : 단계 순서대로, 같은 단계 안에서는 만든 순서대로
 * 비어 있을 때 : 칸은 항상 있으므로 빈 목록이 나오면 안 된다
 * 이번 단계에서 하지 않는 것 : 파일 올리기, 미리보기
 */
public interface DocRepository {

    /** 팀의 제출 칸 전부 */
    List<DocSlot> slots(long teamId);

    /** 칸에 링크를 넣는다 (빈 문자열을 넣으면 비운다) */
    void setLink(long slotId, long uid, String link);
}
