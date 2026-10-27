package com.kookmin.happyproject.chat;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.Message;
import com.kookmin.happyproject.model.Notice;

/** 대화 흐름의 한 줄. 사람 메시지 · 시스템 소식 · 기한 조정 카드를 시간 순서 하나로 섞기 위해 둔다 */
class ChatItem {

    static final int MINE = 0;
    static final int OTHER = 1;
    static final int SYSTEM = 2;
    static final int DELAY = 3;
    /** 날짜 구분 줄. 저장소에는 없고 화면이 F-30 으로 끼워 넣는다 */
    static final int DATE = 4;

    final int type;
    final Timestamp at;
    Message message;
    Notice notice;
    DelayRequest delay;
    /** 같은 사람이 이어 보낸 둘째 줄부터는 아바타와 이름을 숨긴다 */
    boolean continued;

    private ChatItem(int type, Timestamp at) {
        this.type = type;
        this.at = at == null ? Timestamp.now() : at;
    }

    static ChatItem of(Message m, String myUid) {
        ChatItem i = new ChatItem(myUid.equals(m.senderUid) ? MINE : OTHER, m.createdAt);
        i.message = m;
        return i;
    }

    static ChatItem of(Notice n) {
        ChatItem i = new ChatItem(SYSTEM, n.createdAt);
        i.notice = n;
        return i;
    }

    static ChatItem of(DelayRequest d) {
        ChatItem i = new ChatItem(DELAY, d.createdAt);
        i.delay = d;
        return i;
    }

    static ChatItem date(Timestamp at) {
        return new ChatItem(DATE, at);
    }

    String senderUid() {
        if (message != null) return message.senderUid;
        if (delay != null) return delay.requesterUid;
        return "";
    }
}
