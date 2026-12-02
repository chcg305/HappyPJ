package com.kookmin.happyproject.home;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.Limits;
import com.kookmin.happyproject.data.QuotaReset;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Slot;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;

final class ProjectCardAdapter extends RecyclerView.Adapter<ProjectCardAdapter.Holder> {
    static final class Card {
        final Team team;
        List<Member> members = new ArrayList<>();
        List<Task> tasks = new ArrayList<>();
        List<Slot> slots = new ArrayList<>();
        final List<Task> myTasks = new ArrayList<>();
        int done, doing, filled;
        Member me;   // 이 프로젝트의 내 팀원 줄 — 닉네임 칸에 쓴다

        Card(Team team) { this.team = team; }

        void summarize(String uid) {
            for (Member m : members) if (uid.equals(m.uid)) me = m;
            for (Task task : tasks) {
                if ("완료".equals(task.status)) done++;
                else if (uid.equals(task.assigneeUid)) myTasks.add(task);
                if ("진행".equals(task.status)) doing++;
            }
            for (Slot slot : slots) {
                if (!slot.linkUrl.isEmpty() || !slot.fileId.isEmpty()) filled++;
            }
            myTasks.sort((a, b) -> ProjectDisplay.compareDates(a.dueDate, b.dueDate));
        }
    }

    interface Actions {
        void select(Card card);
        void openTasks(Card card);
        void invite(Card card);
        void nickname(Card card);
        void more(Card card, View anchor);
    }

    private final List<Card> cards;
    private final Actions actions;
    private String current;

    ProjectCardAdapter(List<Card> cards, String current, Actions actions) {
        this.cards = cards;
        this.current = current;
        this.actions = actions;
    }

    void select(String teamId) {
        String previous = current;
        current = teamId;
        for (int i = 0; i < cards.size(); i++) {
            String id = cards.get(i).team.teamId;
            if (id.equals(previous) || id.equals(current)) notifyItemChanged(i);
        }
    }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_project_card, parent, false));
    }

    @Override public void onBindViewHolder(@NonNull Holder h, int position) {
        Card card = cards.get(position);
        Context context = h.itemView.getContext();
        h.name.setText(card.team.name);
        boolean selected = card.team.teamId.equals(current);
        h.itemView.setSelected(selected);
        h.current.setVisibility(selected ? View.VISIBLE : View.GONE);
        h.dday.setText(ProjectDisplay.dday(context, card.team.dueDate));
        h.dday.setTextColor(ContextCompat.getColor(context, ProjectDisplay.dueColor(card.team.dueDate)));
        h.meta.setText(context.getString(R.string.home_project_meta, DisplayText.template(context, card.team.template),
                ProjectDisplay.date(context, card.team.dueDate, R.string.home_due_unset)));
        h.members.setText(context.getString(R.string.home_member_count, card.members.size()));
        for (int i = 0; i < h.avatars.length; i++) {
            h.avatars[i].setVisibility(i < card.members.size() ? View.VISIBLE : View.GONE);
            if (i < card.members.size()) {
                Member member = card.members.get(i);
                Ui.bindAvatar(h.avatars[i], member);   // 팀장이면 👑 (v1.5)
            }
        }
        // 수를 weight로 써서 반올림 손실과 0건 나눗셈을 피한다 (F-06, F-07).
        weight(h.done, card.done);
        weight(h.doing, card.doing);
        weight(h.remaining, card.tasks.isEmpty() ? 1 : card.tasks.size() - card.done - card.doing);
        h.summary.setText(context.getString(R.string.home_project_summary,
                card.done, card.tasks.size(), card.filled, card.slots.size()));
        h.myTasks.setText(context.getString(R.string.home_my_tasks, card.myTasks.size()));
        h.myTasks.setEnabled(!card.myTasks.isEmpty());
        // 기한 조정 요청(S-14)으로 가는 길이 여기뿐이라, 누를 수 있을 때는 primary 로 보이게 한다 (F-14)
        h.myTasks.setTextColor(ContextCompat.getColor(context,
                card.myTasks.isEmpty() ? R.color.muted : R.color.primary));
        h.myTasks.setOnClickListener(v -> actions.openTasks(card));
        h.invite.setText(context.getString(R.string.home_invite_code, card.team.inviteCode));
        h.invite.setOnClickListener(v -> actions.invite(card));
        h.nick.setVisibility(card.me == null ? View.GONE : View.VISIBLE);
        if (card.me != null) {
            h.nick.setText(context.getString(R.string.home_nickname, card.me.name == null ? "" : card.me.name));
            h.nick.setOnClickListener(v -> actions.nickname(card));
        }
        bindUsage(h, card.team.teamId);
        h.more.setContentDescription(context.getString(R.string.home_card_more_desc, card.team.name));
        h.more.setOnClickListener(v -> actions.more(card, v));
        h.itemView.setOnClickListener(v -> actions.select(card));
    }

    /** 오늘 서버 사용량 추정치. 값은 data/Usage 가 몇 분씩 모아 두므로 다시 그릴 때마다 서버를 읽지 않는다 */
    private static void bindUsage(Holder h, String teamId) {
        h.usageRow.setTag(teamId);
        FirestoreRepo.get().loadTeamUsage(teamId, new RepoCallback<Integer>() {
            @Override public void onResult(Integer ops) {
                if (!teamId.equals(h.usageRow.getTag())) return;   // 그사이 다른 카드로 재활용됐다
                Context c = h.itemView.getContext();
                int budget = Limits.of(null).teamDailyOps;
                int percent = (int) Math.round(100.0 * (ops == null ? 0 : ops) / budget);
                String at = QuotaReset.resetAtText(c);
                h.usageRing.setPercent(percent);
                h.usageText.setText(percent >= 100 ? c.getString(R.string.home_usage_full_format, at)
                        : c.getString(R.string.home_usage_format, percent, at));
                h.usageRow.setContentDescription(c.getString(R.string.home_usage_desc, percent, at));
                h.usageRow.setVisibility(View.VISIBLE);
            }
            @Override public void onError(Exception e) { h.usageRow.setVisibility(View.GONE); }
        });
    }

    private static void weight(View view, int count) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) view.getLayoutParams();
        params.weight = count;
        view.setLayoutParams(params);
        view.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
    }

    @Override public int getItemCount() { return cards.size(); }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView name, current, dday, meta, members, summary, myTasks, invite, nick, usageText;
        final View usageRow;
        final UsageRingView usageRing;
        final View more;
        final TextView[] avatars;
        final View done, doing, remaining;

        Holder(View view) {
            super(view);
            name = view.findViewById(R.id.tvCardProjectName);
            current = view.findViewById(R.id.tvCurrentProject);
            dday = view.findViewById(R.id.tvProjectDday);
            meta = view.findViewById(R.id.tvProjectMeta);
            members = view.findViewById(R.id.tvProjectMembers);
            summary = view.findViewById(R.id.tvProjectSummary);
            myTasks = view.findViewById(R.id.tvProjectMyTasks);
            invite = view.findViewById(R.id.tvProjectInvite);
            nick = view.findViewById(R.id.tvProjectNick);
            more = view.findViewById(R.id.tvProjectMore);
            usageRow = view.findViewById(R.id.llProjectUsage);
            usageRing = view.findViewById(R.id.vProjectUsageRing);
            usageText = view.findViewById(R.id.tvProjectUsage);
            avatars = new TextView[]{view.findViewById(R.id.tvProjectAvatar1),
                    view.findViewById(R.id.tvProjectAvatar2), view.findViewById(R.id.tvProjectAvatar3)};
            done = view.findViewById(R.id.viewProjectDone);
            doing = view.findViewById(R.id.viewProjectDoing);
            remaining = view.findViewById(R.id.viewProjectRemaining);
        }
    }
}
