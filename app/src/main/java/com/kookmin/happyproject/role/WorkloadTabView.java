package com.kookmin.happyproject.role;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * S-09 업무량 세그.  담당 : 아이게림
 * 사람마다 맡은 시간 합계를 막대로 보여 주고, 팀 평균보다 많은 사람을 빨갛게 알린다.
 * 순위표가 되지 않도록 줄을 값 순서로 세우지 않는다 (F-21). 읽기만 한다.
 */
class WorkloadTabView extends RoleTabView {

    private final TextView tvWarn, tvEmpty, tvFoot;
    private final LinearLayout llMembers;

    private List<Member> members = new ArrayList<>();
    private List<Task> tasks = new ArrayList<>();
    // 펼친 카드. 몰린 사람은 처음 몰렸을 때 펼쳐 두고, 그 뒤로는 사용자가 누른 대로 둔다 (F-17, F-19)
    private final Set<String> expanded = new HashSet<>();
    private Set<String> lastOver = new HashSet<>();
    private final Map<String, View> cardByUid = new HashMap<>();

    WorkloadTabView(Fragment fragment, ViewGroup parent) {
        super(fragment, parent, R.layout.view_role_workload);
        tvWarn = root.findViewById(R.id.tvWorkloadWarn);
        tvEmpty = root.findViewById(R.id.tvWorkloadEmpty);
        tvFoot = root.findViewById(R.id.tvWorkloadFoot);
        llMembers = root.findViewById(R.id.llWorkloadMembers);
    }

    @Override
    protected void fetch(int gen) {
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override
            public void onResult(List<Member> ms) {
                if (!alive(gen)) return;
                FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<Task>>() {
                    @Override
                    public void onResult(List<Task> ts) {
                        if (!alive(gen)) return;
                        members = ms;
                        tasks = ts;
                        render();
                        showContent();
                    }

                    @Override
                    public void onError(Exception e) {
                        if (alive(gen)) showError(R.string.role_err_load_workload, true);
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                if (alive(gen)) showError(R.string.role_err_load_workload, true);
            }
        });
    }

    private void render() {
        // F-15 — 그 사람이 맡은 업무의 estHours 합. 완료한 업무도 더한다 (Q-14)
        Map<String, List<Task>> byUid = new HashMap<>();
        for (Member m : members) byUid.put(m.uid, new ArrayList<>());
        for (Task t : tasks) {
            List<Task> list = byUid.get(t.assigneeUid == null ? "" : t.assigneeUid);
            if (list != null) list.add(t);
        }
        Map<String, Integer> sum = new HashMap<>();
        int max = 0;
        long total = 0;
        for (Member m : members) {
            int s = 0;
            for (Task t : byUid.get(m.uid)) s += t.estHours;
            sum.put(m.uid, s);
            max = Math.max(max, s);
            total += s;
        }
        // F-17 — 평균은 업무가 없는 사람도 센다. 판정은 반올림 전 값으로
        double avg = members.isEmpty() ? 0 : (double) total / members.size();
        Set<String> over = new HashSet<>();
        for (Member m : members) if (sum.get(m.uid) > avg) over.add(m.uid);
        for (String uid : over) if (!lastOver.contains(uid)) expanded.add(uid);
        lastOver = over;

        // F-18 — 차이가 가장 큰 한 사람, 같으면 목록에서 앞선 사람
        Member warn = null;
        double warnDiff = 0;
        for (Member m : members) {
            double d = sum.get(m.uid) - avg;
            if (over.contains(m.uid) && (warn == null || d > warnDiff)) { warn = m; warnDiff = d; }
        }
        if (warn != null) {
            final String warnUid = warn.uid;
            tvWarn.setText(ctx().getString(R.string.role_workload_warn,
                    warn.name, (int) Math.round(avg), (int) Math.round(warnDiff)));
            tvWarn.setVisibility(View.VISIBLE);
            tvWarn.setOnClickListener(v -> scrollTo(warnUid));
        } else {
            tvWarn.setVisibility(View.GONE);
        }

        // 빈 상태 — 아무도 업무를 안 가져갔을 때. 카드는 0시간 빈 막대로 그대로 그린다 (3.2)
        tvEmpty.setVisibility(total == 0 ? View.VISIBLE : View.GONE);
        if (max > 0) {
            tvFoot.setText(ctx().getString(R.string.role_workload_foot, max));
            tvFoot.setVisibility(View.VISIBLE);
        } else {
            tvFoot.setVisibility(View.GONE);
        }

        // F-21 — loadMembers 순서 그대로. 몰린 사람도 위로 올리지 않는다
        llMembers.removeAllViews();
        cardByUid.clear();
        LayoutInflater inf = LayoutInflater.from(ctx());
        for (Member m : members) {
            View card = inf.inflate(R.layout.item_workload_member, llMembers, false);
            bindCard(card, m, byUid.get(m.uid), sum.get(m.uid), max, avg, over.contains(m.uid));
            llMembers.addView(card);
            cardByUid.put(m.uid, card);
        }
    }

    private void bindCard(View card, Member m, List<Task> mine, int s, int max, double avg, boolean isOver) {
        TextView tvAvatar = card.findViewById(R.id.tvAvatar);
        TextView tvName = card.findViewById(R.id.tvName);
        TextView tvCount = card.findViewById(R.id.tvCount);
        TextView tvHours = card.findViewById(R.id.tvHours);
        TextView tvOverAvg = card.findViewById(R.id.tvOverAvg);
        TextView tvChevron = card.findViewById(R.id.tvChevron);
        View vFill = card.findViewById(R.id.vBarFill);
        View vRest = card.findViewById(R.id.vBarRest);
        LinearLayout llTasks = card.findViewById(R.id.llTasks);

        Ui.bindAvatar(tvAvatar, m);   // 팀장이면 👑
        // 역할은 역할 섹션에만 보인다 (v1.5) — 여기서는 이름만
        tvName.setText(m.name == null ? "" : m.name);
        tvCount.setText(ctx().getString(R.string.role_task_count, mine.size()));
        tvHours.setText(ctx().getString(R.string.role_hours, s));

        // F-16 — 막대 전체 = 팀에서 가장 큰 합계. 가장 큰 합계가 0이면 나누지 않고 비운다
        weight(vFill, max == 0 ? 0 : s);
        weight(vRest, max == 0 ? 1 : max - s);

        // F-17 · F-20 — 막대는 primary 하나. 몰린 사람만 테두리 · 막대 · 시간을 late 로 (빨강은 도움 신호지 벌점이 아니다)
        int barColor = ContextCompat.getColor(ctx(), isOver ? R.color.late : R.color.primary);
        vFill.setBackgroundColor(barColor);
        tvHours.setTextColor(ContextCompat.getColor(ctx(), isOver ? R.color.late : R.color.ink));
        card.setBackgroundResource(isOver ? R.drawable.bg_card_late : R.drawable.bg_card);
        if (isOver) {
            tvOverAvg.setText(ctx().getString(R.string.role_over_avg, (int) Math.round(s - avg)));
            tvOverAvg.setVisibility(View.VISIBLE);
        } else {
            tvOverAvg.setVisibility(View.GONE);
        }

        // F-19 — 누르면 업무가 펼쳐지고 다시 누르면 접힌다
        boolean open = expanded.contains(m.uid);
        tvChevron.setText(open ? R.string.role_chevron_up : R.string.role_chevron_down);
        llTasks.removeAllViews();
        llTasks.setVisibility(open && !mine.isEmpty() ? View.VISIBLE : View.GONE);
        if (open) {
            for (Task t : mine) llTasks.addView(taskRow(t));
        }
        card.setOnClickListener(v -> {
            if (expanded.contains(m.uid)) expanded.remove(m.uid);
            else expanded.add(m.uid);
            render();
        });
    }

    private View taskRow(Task t) {
        LinearLayout row = new LinearLayout(ctx());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(ctx(), 6), 0, 0);

        TextView title = new TextView(ctx(), null, 0, R.style.Text_Body);
        title.setText(t.title);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView hours = new TextView(ctx(), null, 0, R.style.Text_Caption);
        hours.setText(ctx().getString(R.string.role_hours, t.estHours));
        row.addView(hours);
        return row;
    }

    // 경고 줄을 누르면 그 사람 카드가 보이도록 (Q-13 의 "그때까지는")
    private void scrollTo(String uid) {
        View card = cardByUid.get(uid);
        if (card == null) return;
        svTab.post(() -> svTab.smoothScrollTo(0, llMembers.getTop() + card.getTop()));
    }
}
