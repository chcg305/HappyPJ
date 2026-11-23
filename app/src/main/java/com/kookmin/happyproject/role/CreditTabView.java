package com.kookmin.happyproject.role;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 크레딧 세그 (v1.7, 11/16). 업무량 · 진행 세그를 하나로 합쳐 대신한다.
 * 사람마다 지금까지 끝낸 업무를 건수 · 점수 · 지분으로 보여 줘, 누가 얼마나 기여했는지 한눈에 보이게 한다.
 *
 * 지분 = 끝낸("완료") 업무 점수의 비율. 점수 = 예상 시간 × 난이도 가중치이고 계산은 CreditScore 한곳에서 한다 (v1.8, 11/16).
 * 점수는 팀장이 정한 기여도 양식(Team.creditFields)을 따르므로 팀 문서도 함께 읽는다.
 * 도넛은 전체 업무 중 완료 비율이며, 팀원 카드의 지분은 완료 점수 비율이다.
 * 순위표처럼 보이되 낙인이 되지 않게, 글은 사실만 적는다. 읽기만 한다.
 *
 * 사람 카드를 누르면 그 사람이 맡은 업무가 펼쳐진다 — 무엇을 가져갔고 그중 무엇이 끝났는지.
 * 예전 업무량 세그에 있던 동작인데 합치면서 빠졌던 것을 되살렸다 (11/16).
 */
class CreditTabView extends RoleTabView {

    private static final int NARROW_DP = 360;

    private final TextView tvCenterBig, tvCenterSub, tvSummary, tvShareNote;
    private final DonutChartView donut;
    private final LinearLayout llMembers, llLegend;
    // 펼쳐 둔 사람. 다시 그려도(되돌아옴 · 새로 고침) 펼친 채로 둔다
    private final java.util.Set<String> expanded = new java.util.HashSet<>();
    private List<Row> lastRows = new ArrayList<>();
    private int lastTotal, lastMax;
    // 지금 이 팀의 기여도 양식. 읽기 전에는 null
    private Team form;

    CreditTabView(Fragment fragment, ViewGroup parent) {
        super(fragment, parent, R.layout.view_role_credit);
        tvCenterBig = root.findViewById(R.id.tvCreditCenterBig);
        tvCenterSub = root.findViewById(R.id.tvCreditCenterSub);
        tvSummary = root.findViewById(R.id.tvCreditSummary);
        tvShareNote = root.findViewById(R.id.tvCreditShareNote);
        donut = root.findViewById(R.id.donutCredit);
        llMembers = root.findViewById(R.id.llCreditMembers);
        llLegend = root.findViewById(R.id.llCreditLegend);
        // 계산 방법 ⓘ — 수식 · 지금 양식 · 예시를 시트로 보여 준다. 양식을 읽은 뒤에만 연다
        root.findViewById(R.id.tvCreditInfo).setOnClickListener(v -> {
            if (alive() && form != null) new CreditInfoSheet(ctx(), form).show();
        });
        // 좁은 화면(360dp 미만)은 도넛 옆에 이름 쓸 자리가 없어 범례를 도넛 아래로 내린다
        if (ctx().getResources().getConfiguration().screenWidthDp < NARROW_DP) {
            ((LinearLayout) root.findViewById(R.id.llCreditShare)).setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) llLegend.getLayoutParams();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.weight = 0;
            lp.setMarginStart(0);
            llLegend.setLayoutParams(lp);
        }
    }

    @Override
    protected void fetch(int gen) {
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override
            public void onResult(List<Member> members) {
                if (!alive(gen)) return;
                FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<Task>>() {
                    @Override
                    public void onResult(List<Task> tasks) {
                        if (!alive(gen)) return;
                        // 양식을 모르면 점수가 틀리게 나온다. 팀을 못 읽으면 숫자를 보이지 않고 오류로 둔다
                        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
                            @Override
                            public void onResult(Team team) {
                                if (!alive(gen)) return;
                                form = team;
                                render(members, tasks);
                                showContent();
                            }

                            @Override
                            public void onError(Exception e) {
                                if (alive(gen)) showError(R.string.credit_err_load, true);
                            }
                        });
                    }

                    @Override
                    public void onError(Exception e) {
                        if (alive(gen)) showError(R.string.credit_err_load, true);
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                if (alive(gen)) showError(R.string.credit_err_load, true);
            }
        });
    }

    /** 한 사람의 숫자 */
    private static class Row {
        final Member member;
        int score, doneCount, ownedCount;   // score: 끝낸 업무의 점수 합계 (CreditScore)
        final List<Task> tasks = new ArrayList<>();   // 이 사람이 맡은 업무 (펼쳤을 때 보인다)

        Row(Member m) { member = m; }
    }

    private void render(List<Member> members, List<Task> tasks) {
        Map<String, Row> byUid = new HashMap<>();
        List<Row> rows = new ArrayList<>();
        for (Member m : members) {
            Row r = new Row(m);
            byUid.put(m.uid, r);
            rows.add(r);
        }
        int unassigned = 0, teamDone = 0;
        for (Task t : tasks) {
            if ("완료".equals(t.status)) teamDone++;
            String owner = t.assigneeUid == null ? "" : t.assigneeUid;
            if (owner.isEmpty()) { unassigned++; continue; }
            Row r = byUid.get(owner);
            if (r == null) continue;               // 나간 사람의 업무는 센 곳이 없다
            r.ownedCount++;
            r.tasks.add(t);
            if ("완료".equals(t.status)) {
                r.doneCount++;
                r.score += CreditScore.score(t, form);
            }
        }

        int totalScore = 0, max = 0;
        for (Row r : rows) { totalScore += r.score; max = Math.max(max, r.score); }
        // 많이 기여한 사람부터. 같으면 이름순으로 늘 같은 자리에 둔다
        Collections.sort(rows, (a, b) -> a.score != b.score
                ? Integer.compare(b.score, a.score)
                : String.valueOf(a.member.name).compareTo(String.valueOf(b.member.name)));

        tvSummary.setText(ctx().getString(R.string.credit_summary, unassigned));
        // 담당자가 없어도 팀의 전체 업무와 완료 기록에 포함해야 진행률이 줄어들지 않는다.
        tvCenterBig.setText(ctx().getString(R.string.credit_progress_pct,
                tasks.isEmpty() ? 0 : 100 * teamDone / tasks.size()));
        tvCenterSub.setText(ctx().getString(R.string.credit_progress_count, teamDone, tasks.size()));
        // 펼친 목록은 끝낸 것을 위로 — 크레딧은 끝낸 일을 보는 화면이다. 같은 상태끼리는 받은 순서 그대로
        for (Row r : rows) {
            List<Task> done = new ArrayList<>(), rest = new ArrayList<>();
            for (Task t : r.tasks) ("완료".equals(t.status) ? done : rest).add(t);
            r.tasks.clear(); r.tasks.addAll(done); r.tasks.addAll(rest);
        }
        lastRows = rows; lastTotal = totalScore; lastMax = max;
        renderShare(rows, tasks.size(), teamDone);
        renderMembers(rows, totalScore, max);
    }

    // 한 바퀴는 전체 업무 수다. 완료 기록의 담당자가 없어도 완료 조각은 남긴다.
    private void renderShare(List<Row> rows, int totalTasks, int teamDone) {
        float[] values = new float[rows.size() + 2];
        int[] colors = new int[values.length];
        int assignedDone = 0;
        for (int i = 0; i < rows.size(); i++) {
            values[i] = rows.get(i).doneCount;
            assignedDone += rows.get(i).doneCount;
            colors[i] = sliceColor(i);
        }
        int withoutOwner = teamDone - assignedDone;
        values[rows.size()] = withoutOwner;
        colors[rows.size()] = ContextCompat.getColor(ctx(), R.color.done);
        values[rows.size() + 1] = totalTasks - teamDone;
        colors[rows.size() + 1] = ContextCompat.getColor(ctx(), R.color.border);
        donut.setData(values, colors);
        llLegend.removeAllViews();
        for (int i = 0; i < rows.size(); i++)
            addLegend(nameOf(rows.get(i).member), rows.get(i).doneCount, colors[i]);
        if (withoutOwner > 0) addLegend(ctx().getString(R.string.credit_unassigned_done),
                withoutOwner, colors[rows.size()]);
        tvShareNote.setText(R.string.credit_progress_empty);
        tvShareNote.setVisibility(teamDone == 0 ? View.VISIBLE : View.GONE);
    }

    private void addLegend(String name, int count, int color) {
        View v = LayoutInflater.from(ctx()).inflate(R.layout.item_credit_legend, llLegend, false);
        v.findViewById(R.id.vLegendDot).setBackground(dotOf(color));
        ((TextView) v.findViewById(R.id.tvLegendName)).setText(name);
        ((TextView) v.findViewById(R.id.tvLegendPct)).setText(ctx().getString(R.string.credit_done_count, count));
        llLegend.addView(v);
    }

    private void renderMembers(List<Row> rows, int totalHours, int max) {
        llMembers.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(ctx());
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            View v = inf.inflate(R.layout.item_credit_member, llMembers, false);
            v.findViewById(R.id.vCreditDot).setBackground(dotOf(sliceColor(i)));
            Ui.bindAvatar((TextView) v.findViewById(R.id.tvCreditAvatar), r.member);
            ((TextView) v.findViewById(R.id.tvCreditName)).setText(markMe(r.member, nameOf(r.member)));
            // 가장 많이 끝낸 사람에게만 붙인다. 아직 아무도 없으면(0) 붙이지 않는다
            v.findViewById(R.id.tvCreditTop).setVisibility(max > 0 && r.score == max ? View.VISIBLE : View.GONE);
            int pct = totalHours == 0 ? 0 : Math.round(100f * r.score / totalHours);
            ((TextView) v.findViewById(R.id.tvCreditPoint)).setText(ctx().getString(R.string.credit_share_score, pct, r.score));

            TextView sub = v.findViewById(R.id.tvCreditSub);
            sub.setText(ctx().getString(R.string.credit_member_counts, r.doneCount, r.ownedCount));
            bindTasks(v, r);
            llMembers.addView(v);
        }
    }

    // 카드를 누르면 맡은 업무가 펼쳐지고 다시 누르면 접힌다. 맡은 업무가 없는 사람은 펼칠 것이 없어 누를 수 없다
    private void bindTasks(View card, Row r) {
        TextView chevron = card.findViewById(R.id.tvCreditChevron);
        LinearLayout llTasks = card.findViewById(R.id.llCreditTasks);
        String uid = r.member.uid == null ? "" : r.member.uid;
        boolean can = !r.tasks.isEmpty();
        boolean open = can && expanded.contains(uid);
        chevron.setVisibility(can ? View.VISIBLE : View.GONE);
        chevron.setText(open ? R.string.role_chevron_up : R.string.role_chevron_down);
        // 화면 읽기 프로그램은 ▾ 를 뜻 없이 읽는다. 누르면 무슨 일이 일어나는지 말로 알려 준다
        chevron.setContentDescription(ctx().getString(open ? R.string.credit_tasks_collapse : R.string.credit_tasks_expand));
        llTasks.removeAllViews();
        llTasks.setVisibility(open ? View.VISIBLE : View.GONE);
        if (open) for (Task t : r.tasks) llTasks.addView(taskRow(llTasks, t));
        bindChart(card, r, open);
        if (!can) { card.setOnClickListener(null); card.setClickable(false); return; }
        card.setOnClickListener(x -> {
            if (!expanded.remove(uid)) expanded.add(uid);
            renderMembers(lastRows, lastTotal, lastMax);
        });
    }

    // 한 줄: 상태 태그 · 업무 이름 · 점수 식. 끝낸 업무는 초록 태그라 한눈에 갈린다
    private View taskRow(ViewGroup parent, Task t) {
        View row = LayoutInflater.from(ctx()).inflate(R.layout.item_credit_task, parent, false);
        boolean done = "완료".equals(t.status);
        boolean doing = "진행".equals(t.status);
        TextView tag = row.findViewById(R.id.tvCreditTaskStatus);
        // 상태 값("완료" · "진행" · "대기")은 계약이 정한 글자라 그대로 보인다. 비어 있는 옛 업무만 대기로 적는다
        tag.setText(t.status == null || t.status.isEmpty() ? ctx().getString(R.string.credit_status_waiting) : DisplayText.status(ctx(), t.status));
        tag.setBackgroundResource(done ? R.drawable.bg_tag_done : doing ? R.drawable.bg_tag_primary : R.drawable.bg_tag_muted);
        tag.setTextColor(ContextCompat.getColor(ctx(), done ? R.color.done : doing ? R.color.primary : R.color.sub));
        TextView title = row.findViewById(R.id.tvCreditTaskTitle);
        title.setText(t.title == null ? "" : t.title);
        title.setTextColor(ContextCompat.getColor(ctx(), done ? R.color.sub : R.color.ink));
        // 점수 식 "3시간 × 상(3) = 9점" — 실제로 계산에 쓴 시간과 난이도를 적는다 (v1.8).
        // 아직 끝내지 않은 업무는 지분에 들어가지 않으므로 "끝내면"을 앞에 붙인다
        int hours = CreditScore.hours(t, form), level = CreditScore.level(t, form);
        String formula = ctx().getString(R.string.credit_task_formula, hours,
                CreateTaskSheet.difficultyLabel(ctx(), level), CreditScore.weight(level), CreditScore.score(t, form));
        ((TextView) row.findViewById(R.id.tvCreditTaskHours)).setText(
                done ? formula : ctx().getString(R.string.credit_task_formula_todo, formula));
        // 식의 값이 업무에 적힌 값과 다른 까닭(빈 값 · 승인 대기)을 아랫줄에 적는다. 꺼진 항목은 계산 방법 시트가 설명한다
        String note = null;
        if (CreditScore.difficultyOn(form)) {
            if (CreditScore.pending(t)) {
                note = ctx().getString(R.string.credit_note_pending, CreateTaskSheet.difficultyLabel(ctx(), CreditScore.written(t)));
            } else if (CreditScore.written(t) == null) {
                note = ctx().getString(R.string.credit_note_blank_difficulty);
            }
        }
        if (CreditScore.hoursOn(form) && CreditScore.hoursBlank(t)) {
            String blank = ctx().getString(R.string.credit_note_blank_hours);
            note = note == null ? blank : ctx().getString(R.string.credit_note_join, blank, note);
        }
        TextView tvNote = row.findViewById(R.id.tvCreditTaskNote);
        tvNote.setVisibility(note == null ? View.GONE : View.VISIBLE);
        tvNote.setText(note == null ? "" : note);
        return row;
    }

    // 펼친 업무 목록 밑의 막대 — 맡은 업무가 완료 · 진행 · 대기로 얼마씩 나뉘는지 건수 비율로 보인다 (11/16 스프린트 리뷰)
    private void bindChart(View card, Row r, boolean open) {
        View box = card.findViewById(R.id.llCreditChart);
        box.setVisibility(open ? View.VISIBLE : View.GONE);
        if (!open) return;
        int done = 0, doing = 0;
        for (Task t : r.tasks) {
            if ("완료".equals(t.status)) done++;
            else if ("진행".equals(t.status)) doing++;
        }
        int waiting = r.tasks.size() - done - doing;   // 상태가 비어 있는 옛 업무도 대기로 센다
        LinearLayout bar = card.findViewById(R.id.llCreditBar);
        bar.removeAllViews();
        addSegment(bar, done, R.color.done);
        addSegment(bar, doing, R.color.primary);
        addSegment(bar, waiting, R.color.border);
        // 막대는 색으로만 말하므로 같은 숫자를 글로도 적는다 (화면 읽기 프로그램은 이 글을 읽는다)
        ((TextView) card.findViewById(R.id.tvCreditChartNote))
                .setText(ctx().getString(R.string.credit_chart_note, done, doing, waiting));
    }

    private void addSegment(LinearLayout bar, int count, int colorRes) {
        if (count <= 0) return;
        View seg = new View(ctx());
        seg.setBackgroundColor(ContextCompat.getColor(ctx(), colorRes));
        bar.addView(seg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, count));
    }

    private static android.graphics.drawable.GradientDrawable dotOf(int color) {
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(color);
        return dot;
    }

    private static String nameOf(Member m) {
        return m.name == null || m.name.isEmpty() ? "?" : m.name;
    }

    // 조각 색은 순서대로 따로 준다. 팀원 색(Member.color)은 모두 같을 수 있어서 조각을 구분하지 못한다
    private int sliceColor(int index) {
        int[] palette = {R.color.avatar_1, R.color.avatar_2, R.color.avatar_3, R.color.avatar_4, R.color.avatar_5};
        return ContextCompat.getColor(ctx(), palette[index % palette.length]);
    }
}
