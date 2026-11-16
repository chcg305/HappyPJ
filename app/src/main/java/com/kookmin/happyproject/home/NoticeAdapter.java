package com.kookmin.happyproject.home;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Notice;
import com.kookmin.happyproject.ui.Ui;

import java.util.List;

/** S-16 알림함 목록. "오늘" · "이전" 제목 줄과 알림 카드가 한 목록에 섞여 있다 (F-32). */
class NoticeAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    static class Row {
        final String header;       // 제목 줄이면 글, 카드면 null
        final Notice notice;
        String teamName = "";
        Member sender;             // 없으면 소식 종류 점 (F-33a)
        boolean acked;
        Row(String header, Notice notice) { this.header = header; this.notice = notice; }

        /** 같은 소식인가. 범위를 바꾸면 줄을 새로 만들기 때문에, 늦게 온 응답은 줄 객체가 아니라 이것으로 지금 줄을 찾는다 */
        boolean is(String teamId, String noticeId) {
            return notice != null && notice.teamId.equals(teamId) && notice.noticeId.equals(noticeId);
        }
    }

    interface Actions {
        void open(Row row);
        void ack(Row row);
        void toChat(Row row);
    }

    private static final int HEADER = 0, CARD = 1;
    private final List<Row> rows;
    private final String uid;
    private final Actions actions;

    NoticeAdapter(List<Row> rows, String uid, Actions actions) {
        this.rows = rows;
        this.uid = uid;
        this.actions = actions;
    }

    @Override public int getItemViewType(int position) {
        return rows.get(position).header != null ? HEADER : CARD;
    }

    @Override public int getItemCount() { return rows.size(); }

    @NonNull @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater in = LayoutInflater.from(parent.getContext());
        if (viewType == HEADER) {
            return new RecyclerView.ViewHolder(in.inflate(R.layout.item_notice_section, parent, false)) {};
        }
        return new CardHolder(in.inflate(R.layout.item_notice, parent, false));
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = rows.get(position);
        if (row.header != null) { ((TextView) holder.itemView).setText(row.header); return; }
        ((CardHolder) holder).bind(row);
    }

    private class CardHolder extends RecyclerView.ViewHolder {
        final View card, unread, typeDot, buttons;
        final TextView avatar, body, team, ago, ack, toChat;

        CardHolder(View v) {
            super(v);
            card = v.findViewById(R.id.llNoticeCard);
            unread = v.findViewById(R.id.vUnread);
            typeDot = v.findViewById(R.id.vTypeDot);
            buttons = v.findViewById(R.id.llNoticeButtons);
            avatar = v.findViewById(R.id.tvAvatar);
            body = v.findViewById(R.id.tvBody);
            team = v.findViewById(R.id.tvTeam);
            ago = v.findViewById(R.id.tvAgo);
            ack = v.findViewById(R.id.btnAck);
            toChat = v.findViewById(R.id.btnToChat);
        }

        void bind(Row row) {
            Context c = itemView.getContext();
            Notice n = row.notice;
            boolean isUnread = !n.readBy.contains(uid);
            // 읽음은 사람마다 따로다. 안 읽은 카드만 점과 primary 테두리를 갖는다 (F-35)
            card.setSelected(isUnread);
            unread.setVisibility(isUnread ? View.VISIBLE : View.INVISIBLE);
            body.setText(com.kookmin.happyproject.ui.NoticeText.body(c, n));
            team.setText(row.teamName);
            ago.setText(agoText(c, n));
            if (row.sender != null) {
                avatar.setVisibility(View.VISIBLE);
                typeDot.setVisibility(View.GONE);
                Ui.bindAvatar(avatar, row.sender);   // 팀장이면 👑 (v1.5)
            } else {
                avatar.setVisibility(View.GONE);
                typeDot.setVisibility(View.VISIBLE);
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(ContextCompat.getColor(c, typeColor(n.type)));
                typeDot.setBackground(dot);
            }
            boolean delay = "지연요청".equals(n.type);
            buttons.setVisibility(delay ? View.VISIBLE : View.GONE);
            // 내가 보낸 요청에는 [괜찮아요] 가 없고 [대화로] 만 있다 (F-36)
            boolean mine = uid.equals(n.senderUid);
            ack.setVisibility(mine ? View.GONE : View.VISIBLE);
            ack.setText(row.acked ? R.string.notice_acked : R.string.notice_ack);
            ack.setEnabled(!row.acked);
            ack.setOnClickListener(v -> actions.ack(row));
            toChat.setOnClickListener(v -> actions.toChat(row));
            itemView.setOnClickListener(v -> actions.open(row));
        }
    }

    private static int typeColor(String type) {
        if ("지연요청".equals(type)) return R.color.request;
        if ("문서등록".equals(type)) return R.color.done;
        return R.color.primary;     // 회의확정 · 팀장확정
    }

    /** F-33: 1시간 안이면 분, 오늘이면 시간, 하루 전이면 어제, 그 전이면 일 */
    static String agoText(Context c, Notice n) {
        if (n.createdAt == null) return "";
        long minutes = Math.max(1, (System.currentTimeMillis() - n.createdAt.toDate().getTime()) / 60000);
        long days = -Ui.daysUntil(n.createdAt.toDate());
        if (days <= 0) {
            return minutes < 60
                    ? c.getString(R.string.notice_ago_minutes, (int) minutes)
                    : c.getString(R.string.notice_ago_hours, (int) (minutes / 60));
        }
        if (days == 1) return c.getString(R.string.notice_ago_yesterday);
        return c.getString(R.string.notice_ago_days, (int) days);
    }
}
