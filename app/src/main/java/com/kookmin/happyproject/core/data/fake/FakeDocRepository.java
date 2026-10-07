package com.kookmin.happyproject.core.data.fake;

import com.kookmin.happyproject.core.data.DocRepository;
import com.kookmin.happyproject.core.model.DocSlot;

import java.util.List;

/** 문서 담당자가 실제 구현을 만들 때까지 화면을 띄워 주는 가짜 */
public class FakeDocRepository implements DocRepository {

    @Override public List<DocSlot> slots(long teamId) { return SampleData.docSlots(); }
    @Override public void setLink(long slotId, long uid, String link) { }
}
