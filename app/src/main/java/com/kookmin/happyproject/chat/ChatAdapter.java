package com.kookmin.happyproject.chat;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 대화 흐름 목록. 줄 종류마다 레이아웃이 다르다 (내 말 · 남의 말 · 시스템 소식 · 기한 조정 카드) */
class ChatAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface OnAck {
        void ack(DelayRequest d);
    }

    private final List<ChatItem> items = new ArrayList<>();
    private final Map<String, Member> members = new HashMap<>();
    private final Map<String, Task> tasks = new HashMap<>();
    private final OnAck onAck;
    private String myUid = "";
    private SimpleDateFormat time;

    ChatAdapter(OnAck onAck) {
        this.onAck = onAck;
    }

    private String timeOf(android.content.Context c, com.google.firebase.Timestamp at) {
        if (time == null) time = new SimpleDateFormat(c.getString(R.string.time_format_ahm), java.util.Locale.KOREAN);
        return time.format(at.toDate());
    }

    /** "10월 12일 일요일". 올해가 아니면 "2025년 10월 12일 일요일" (F-31) */
    private String dateOf(android.content.Context c, Timestamp at) {
        Calendar d = Calendar.getInstance();
        d.setTime(at.toDate());
        boolean thisYear = d.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR);
        String pattern = c.getString(thisYear ? R.string.chat_date_format : R.string.chat_date_format_year);
        return new SimpleDateFormat(pattern, java.util.Locale.KOREAN).format(at.toDate());
    }

    void setData(List<ChatItem> next, List<Member> ms, List<Task> ts, String uid) {
        items.clear();
        items.addAll(next);
        members.clear();
        for (Member m : ms) members.put(m.uid, m);
        tasks.clear();
        for (Task t : ts) tasks.put(t.taskId, t);
        myUid = uid;
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position).type;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        int layout;
        if (type == ChatItem.MINE) layout = R.layout.item_chat_mine;
        else if (type == ChatItem.OTHER) layout = R.layout.item_chat_other;
        else if (type == ChatItem.SYSTEM) layout = R.layout.item_chat_system;
        else if (type == ChatItem.DATE) layout = R.layout.item_chat_date;
        else layout = R.layout.item_chat_delay;
        return new Holder(inf.inflate(layout, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder vh, int position) {
        Holder h = (Holder) vh;
        ChatItem item = items.get(position);
        switch (item.type) {
            case ChatItem.MINE:
                h.body.setText(item.message.body);
                h.time.setText(timeOf(h.itemView.getContext(), item.at));
                break;
            case ChatItem.OTHER:
                bindSender(h, item);
                h.body.setText(item.message.body);
                h.time.setText(timeOf(h.itemView.getContext(), item.at));
                break;
            case ChatItem.DATE:
                h.date.setText(dateOf(h.itemView.getContext(), item.at));
                break;
            case ChatItem.SYSTEM:
                h.system.setText(com.kookmin.happyproject.ui.NoticeText.body(h.itemView.getContext(), item.notice));
                // 소식 종류별 점 색 — 문서등록 done, 그 밖은 primary (계약 5절). 상태색 세 개 규칙 안에서만 고른다
                int dot = "문서등록".equals(item.notice.type) ? R.color.done : R.color.primary;
                h.dot.getBackground().mutate().setTint(androidx.core.content.ContextCompat.getColor(h.itemView.getContext(), dot));
                break;
            default:
                bindSender(h, item);
                bindDelay(h, item.delay);
        }
    }

    private void bindSender(Holder h, ChatItem item) {
        Member m = members.get(item.senderUid());
        String name = m == null || m.name == null || m.name.isEmpty()
                ? h.itemView.getContext().getString(R.string.account_deleted_user) : m.name;
        Ui.bindAvatar(h.avatar, name, m == null ? null : m.color);
        com.kookmin.happyproject.mypage.ProfilePhotos.bind(h.avatar, m == null ? null : m.uid);   // 프로필 사진 (마이페이지)
        Ui.setCrown(h.avatar, Ui.isLeader(m));   // 팀장이면 👑 (v1.5)
        h.avatar.setVisibility(item.continued ? View.INVISIBLE : View.VISIBLE);
        if (h.name != null) {
            h.name.setText(name);
            h.name.setVisibility(item.continued ? View.GONE : View.VISIBLE);
        }
    }

    private void bindDelay(Holder h, DelayRequest d) {
        android.content.Context c = h.itemView.getContext();
        Task t = tasks.get(d.taskId);
        String dates = c.getString(R.string.chat_delay_dates_format, day(c, d.oldDue, null), day(c, d.newDue, d.oldDue));
        // 업무가 지워졌으면 이름 없이 날짜만 (대화 스펙 E-3)
        h.delayTitle.setText(t == null ? dates : c.getString(R.string.chat_delay_title_format, t.title, dates));
        // 팀장에게만 보낸 요청은 보낸 사람과 팀장만 본다. 카드에 표시가 없으면 보낸 사람은 팀 전체에 간 줄 안다 (11/24 화면 확인)
        ((TextView) h.itemView.findViewById(R.id.tvLabel)).setText("팀장에게만".equals(d.scope)
                ? R.string.chat_delay_label_private : R.string.chat_delay_label);
        h.reason.setText(d.reason == null || d.reason.isEmpty()
                ? c.getString(R.string.chat_delay_no_reason)
                : c.getString(R.string.chat_delay_reason_format, DisplayText.reason(c, d.reason)));

        boolean mine = myUid.equals(d.requesterUid);
        boolean acked = d.acks != null && d.acks.contains(myUid);
        // 보낸 사람은 누를 일이 없고, 이미 누른 사람은 다시 누를 필요가 없다
        h.ack.setVisibility(mine || acked ? View.GONE : View.VISIBLE);
        h.ack.setOnClickListener(v -> {
            h.ack.setEnabled(false);
            onAck.ack(d);
        });
        h.ack.setEnabled(true);

        int n = d.acks == null ? 0 : d.acks.size();
        if (mine) {
            h.acks.setText(c.getString(R.string.chat_acks_mine_format, n));
        } else if (n == 0) {
            h.acks.setText(R.string.chat_acks_none);
        } else {
            List<String> names = new ArrayList<>();
            for (String uid : d.acks) {
                Member m = members.get(uid);
                names.add(m == null || m.name == null || m.name.isEmpty() ? c.getString(R.string.account_deleted_user) : m.name);
            }
            h.acks.setText(c.getString(R.string.chat_acks_format,
                    android.text.TextUtils.join(c.getString(R.string.chat_name_joiner), names)));
        }
        if (h.acks.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) h.acks.getLayoutParams())
                    .setMarginStart(h.ack.getVisibility() == View.VISIBLE ? c.getResources().getDimensionPixelSize(R.dimen.gap_inline) : 0);
        }
    }

    /** 바뀐 날이 같은 달이면 "13일"처럼 달을 줄인다 (목업: 10월 11일 → 13일) */
    private String day(android.content.Context c, Timestamp ts, Timestamp before) {
        if (ts == null) return c.getString(R.string.chat_delay_due_unset);
        Calendar now = Calendar.getInstance();
        now.setTime(ts.toDate());
        if (before != null) {
            Calendar prev = Calendar.getInstance();
            prev.setTime(before.toDate());
            if (prev.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                    && prev.get(Calendar.MONTH) == now.get(Calendar.MONTH)) {
                return c.getString(R.string.date_day_format, now.get(Calendar.DAY_OF_MONTH));
            }
        }
        return c.getString(R.string.date_month_day_format, now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView avatar, name, body, time, system, delayTitle, reason, acks, date;
        final Button ack;
        final View dot;

        Holder(@NonNull View v) {
            super(v);
            dot = v.findViewById(R.id.vDot);
            date = v.findViewById(R.id.tvDate);
            avatar = v.findViewById(R.id.tvAvatar);
            name = v.findViewById(R.id.tvName);
            body = v.findViewById(R.id.tvBody);
            time = v.findViewById(R.id.tvTime);
            system = v.findViewById(R.id.tvSystem);
            delayTitle = v.findViewById(R.id.tvDelayTitle);
            reason = v.findViewById(R.id.tvReason);
            acks = v.findViewById(R.id.tvAcks);
            ack = v.findViewById(R.id.btnAck);
        }
    }
}
