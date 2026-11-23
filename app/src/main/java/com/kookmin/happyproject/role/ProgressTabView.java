package com.kookmin.happyproject.role;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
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
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * S-09b 진행 세그.  담당 : 아이게림
 * 전체 "n개 중 n개 끝남 · n%", 팀원별 끝남·진행·대기 막대, 늦어지는 업무.
 * 아무것도 쓰지 않는다 — 상태는 나누기의 가져가기 · 놓기 · 체크로만 바뀐다 (F-40). 순위를 매기지 않는다 (F-39).
 */
class ProgressTabView extends RoleTabView {

    private static final String DONE = "완료";
    private static final String DOING = "진행";
    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private final TextView tvSummary, tvLegend, tvEmpty;
    private final View vAllDone, vAllDoing, vAllWaiting;
    private final LinearLayout llMembers, llLate;

    ProgressTabView(Fragment fragment, ViewGroup parent) {
        super(fragment, parent, R.layout.view_role_progress);
        tvSummary = root.findViewById(R.id.tvProgressSummary);
        tvLegend = root.findViewById(R.id.tvProgressLegend);
        tvEmpty = root.findViewById(R.id.tvProgressEmpty);
        vAllDone = root.findViewById(R.id.vAllDone);
        vAllDoing = root.findViewById(R.id.vAllDoing);
        vAllWaiting = root.findViewById(R.id.vAllWaiting);
        llMembers = root.findViewById(R.id.llProgressMembers);
        llLate = root.findViewById(R.id.llLateTasks);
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
                        render(ms, ts);
                        showContent();
                    }

                    @Override
                    public void onError(Exception e) {
                        if (alive(gen)) showError(R.string.role_err_load_progress, true);
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                if (alive(gen)) showError(R.string.role_err_load_progress, true);
            }
        });
    }

    private void render(List<Member> members, List<Task> tasks) {
        // F-32 — 팀의 모든 업무(주인 없는 업무 포함). % 는 홈과 같은 내림 계산 (계약 5절)
        int total = tasks.size(), done = 0, doing = 0;
        for (Task t : tasks) {
            if (DONE.equals(t.status)) done++;
            else if (DOING.equals(t.status)) doing++;
        }
        int waiting = total - done - doing;
        int pct = total == 0 ? 0 : done * 100 / total;
        tvSummary.setText(ctx().getString(R.string.role_progress_summary, total, done, pct));

        // F-33 — 끝남(done) · 진행(primary) · 대기(border) 순, 개수에 비례
        weight(vAllDone, done);
        weight(vAllDoing, doing);
        weight(vAllWaiting, total == 0 ? 1 : waiting);
        tvLegend.setText(legend(ctx().getString(R.string.role_progress_legend, done, doing, waiting)));
        tvEmpty.setVisibility(total == 0 ? View.VISIBLE : View.GONE);

        Map<String, String> names = new HashMap<>();
        for (Member m : members) names.put(m.uid, m.name);

        // F-36 — 늦어지는 업무
        List<Task> late = new ArrayList<>();
        for (Task t : tasks) if (lateDays(t) > 0) late.add(t);

        // F-34 · F-39 — 팀원별 카드, loadMembers 순서 그대로
        llMembers.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(ctx());
        for (Member m : members) {
            List<Task> mine = new ArrayList<>();
            for (Task t : tasks) if (m.uid.equals(t.assigneeUid)) mine.add(t);
            View card = inf.inflate(R.layout.item_progress_member, llMembers, false);
            bindMember(card, m, mine, late);
            llMembers.addView(card);
        }

        // F-38 — 마감이 이른 것부터
        late.sort((a, b) -> a.dueDate.compareTo(b.dueDate));
        llLate.removeAllViews();
        for (Task t : late) {
            View row = inf.inflate(R.layout.item_late_task, llLate, false);
            String owner = names.get(t.assigneeUid == null ? "" : t.assigneeUid);
            if (owner == null) owner = ctx().getString(R.string.role_no_owner);   // 주인 없음 · 나간 사람
            int days = lateDays(t);
            String dayText = days == 1 ? ctx().getString(R.string.role_late_one_day)
                    : ctx().getString(R.string.role_late_days, days);
            ((TextView) row.findViewById(R.id.tvLateLine)).setText(ctx().getString(
                    R.string.role_late_line, t.title, josa(t.title), dayText, owner));
            ((TextView) row.findViewById(R.id.tvLateSub)).setText(ctx().getString(R.string.role_late_sub,
                    DateFormat.format(ctx().getString(R.string.date_format_md), t.dueDate.toDate())));
            llLate.addView(row);
        }
    }

    private void bindMember(View card, Member m, List<Task> mine, List<Task> late) {
        int n = mine.size(), d = 0, g = 0;
        boolean hasLate = false;
        for (Task t : mine) {
            if (DONE.equals(t.status)) d++;
            else if (DOING.equals(t.status)) g++;
            if (late.contains(t)) hasLate = true;
        }

        Ui.bindAvatar((TextView) card.findViewById(R.id.tvAvatar), m);   // 팀장이면 👑
        ((TextView) card.findViewById(R.id.tvName)).setText(markMe(m, m.name == null ? "" : m.name));
        card.findViewById(R.id.tvLateTag).setVisibility(hasLate ? View.VISIBLE : View.GONE);   // F-37

        TextView tvDone = card.findViewById(R.id.tvDoneCount);
        tvDone.setText(ctx().getString(R.string.role_progress_member_done, d, n));
        // F-35 — 하나 이상 맡았고 모두 끝냈으면 done 색
        tvDone.setTextColor(ContextCompat.getColor(ctx(), n > 0 && d == n ? R.color.done : R.color.sub));

        // 맡은 업무가 0개면 막대를 비운다
        weight(card.findViewById(R.id.vDone), d);
        weight(card.findViewById(R.id.vDoing), g);
        weight(card.findViewById(R.id.vRest), n == 0 ? 1 : n - d - g);
    }

    /** F-36 — 마감이 있고, 오늘(기기 날짜)이 마감 날짜보다 뒤이고, 완료가 아니면 늦어진 날 수. 아니면 0. 시각은 보지 않는다 */
    private static int lateDays(Task t) {
        if (t.dueDate == null || DONE.equals(t.status)) return 0;
        long due = startOfDay(t.dueDate.toDate().getTime());
        long today = startOfDay(System.currentTimeMillis());
        return (int) Math.max(0, Math.round((today - due) / (double) DAY_MS));
    }

    private static long startOfDay(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** 이/가 를 받침에 맞춘다 (F-38). 한글이 아니면 "가" */
    private String josa(String word) {
        if (word != null && !word.isEmpty()) {
            char c = word.charAt(word.length() - 1);
            if (c >= 0xAC00 && c <= 0xD7A3 && (c - 0xAC00) % 28 != 0) return ctx().getString(R.string.role_josa_i);
        }
        return ctx().getString(R.string.role_josa_ga);
    }

    /** 범례 점 세 개를 끝남 · 진행 · 대기(muted) 색으로 (F-33) */
    private CharSequence legend(String text) {
        int[] colors = {R.color.done, R.color.primary, R.color.muted};
        SpannableString s = new SpannableString(text);
        int from = 0;
        for (int color : colors) {
            int i = text.indexOf('●', from);
            if (i < 0) break;
            s.setSpan(new ForegroundColorSpan(ContextCompat.getColor(ctx(), color)), i, i + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            from = i + 1;
        }
        return s;
    }
}
