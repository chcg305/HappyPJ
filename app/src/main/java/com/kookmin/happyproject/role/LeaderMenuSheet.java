package com.kookmin.happyproject.role;

import android.content.Context;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.TaskEdit;
import com.kookmin.happyproject.model.TaskEditLog;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 팀장 메뉴 시트 (v1.6 — 11/11 팀장 결정).  할당 탭 제목 옆 [♚ 팀장 메뉴] 로 연다. 팀장에게만 보인다.
 * 팀 진행 현황(숫자 · 막대) · 기다리는 수정 요청 [승인][거절] · 팀원이 맡은 업무 [수정][담당 풀기] · 팀장 넘기기 · 처리 기록.
 * 팀장인지는 저장소가 한 번 더 확인한다 — 여기서 숨기는 것은 화면을 위한 것이다.
 */
class LeaderMenuSheet {

    private final Fragment fragment;
    private final Context c;
    private final String teamId;
    // 시트에서 무엇이든 바뀌면 부른다. 아래 화면(세그 · 팀장 메뉴 숫자)을 다시 읽게 한다
    private final Runnable onChanged;
    private final BottomSheetDialog dialog;
    private AlertDialog confirmationDialog;

    private View body, progress;
    private boolean busy;
    private boolean changed;

    private List<Task> tasks = new ArrayList<>();
    private List<Member> members = new ArrayList<>();
    private List<TaskEdit> edits = new ArrayList<>();
    private List<TaskEditLog> logs = new ArrayList<>();
    // 기여도 양식 (v1.8). team 은 서버에서 읽은 것, formDraft 는 팀장이 칩으로 고르는 중인 것(저장 전)
    private Team team;
    private java.util.Set<String> formDraft;
    // 양식을 읽었을 때의 판 번호. team 객체에서 그때그때 읽지 않고 따로 둔다 — 메모리 저장소는 같은 객체를 돌려줘서
    // 다른 화면이 양식을 바꾸면 값이 함께 바뀌고, 낡은 고르기가 최신 번호로 저장돼 버린다
    private long formRevision;

    LeaderMenuSheet(Fragment fragment, String teamId, Runnable onChanged) {
        this.fragment = fragment;
        this.c = fragment.requireContext();
        this.teamId = teamId;
        this.onChanged = onChanged;
        this.dialog = new BottomSheetDialog(c);
    }

    void show() {
        View v = LayoutInflater.from(c).inflate(R.layout.sheet_leader_menu, null);
        dialog.setContentView(v);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);
        body = v.findViewById(R.id.llLeaderBody);
        progress = v.findViewById(R.id.progressLeader);
        // 언어·화면 모드 전환으로 뷰가 멈추면 옛 Activity의 창과 콜백을 함께 닫는다.
        androidx.lifecycle.Lifecycle lifecycle = fragment.getViewLifecycleOwner().getLifecycle();
        androidx.lifecycle.LifecycleEventObserver observer = (owner, event) -> {
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) dialog.dismiss();
        };
        lifecycle.addObserver(observer);
        dialog.setOnDismissListener(d -> {
            lifecycle.removeObserver(observer);
            if (confirmationDialog != null) confirmationDialog.dismiss();
            if (changed && fragment.isAdded()
                    && lifecycle.getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) onChanged.run();
        });
        dialog.show();
        load();
    }

    // ───────────────────────── 읽기 ─────────────────────────

    // 업무 → 팀원 → 요청 → 기록 순서로 읽는다. 업무와 팀원은 꼭 있어야 하고, 요청과 기록은 못 읽으면 빈 목록으로 본다
    private void load() {
        FirestoreRepo repo = FirestoreRepo.get();
        repo.loadTasks(teamId, new RepoCallback<List<Task>>() {
            @Override public void onResult(List<Task> t) {
                tasks = t;
                repo.loadMembers(teamId, new RepoCallback<List<Member>>() {
                    @Override public void onResult(List<Member> m) {
                        members = m;
                        repo.loadTaskEdits(teamId, new RepoCallback<List<TaskEdit>>() {
                            @Override public void onResult(List<TaskEdit> e) { edits = e; loadLogs(); }
                            @Override public void onError(Exception x)       { edits = new ArrayList<>(); loadLogs(); }
                        });
                    }
                    @Override public void onError(Exception x) { failed(x); }
                });
            }
            @Override public void onError(Exception x) { failed(x); }
        });
    }

    private void loadLogs() {
        FirestoreRepo.get().loadTaskEditLogs(teamId, new RepoCallback<List<TaskEditLog>>() {
            @Override public void onResult(List<TaskEditLog> l) { logs = l; loadForm(); }
            @Override public void onError(Exception x)          { logs = new ArrayList<>(); loadForm(); }
        });
    }

    // 양식은 팀 문서에 있다. 못 읽으면 다른 구역까지 틀린 양식으로 그리게 되므로 시트를 닫는다
    private void loadForm() {
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override public void onResult(Team t) {
                // 저장하지 않은 고르기는 같은 양식을 다시 읽은 동안에만 남긴다. 양식이 바뀌었으면 새 양식에서 다시 고른다
                if (!dialog.isShowing()) return;
                // 다른 기기에서 팀장을 넘겼으면 이 메뉴를 더 쓸 수 없다. 저장소도 거절하지만 누를 수 있게 두지 않는다
                if (!FirestoreRepo.get().currentUid().equals(t.leaderUid)) {
                    changed = true;
                    toast(c.getString(R.string.err_form_needs_leader));
                    dialog.dismiss();
                    return;
                }
                if (team == null || formRevision != t.creditFormRevision) formDraft = null;
                team = t;
                formRevision = t.creditFormRevision;
                render();
            }
            @Override public void onError(Exception x) { failed(x); }
        });
    }

    private void failed(Exception e) {
        if (!dialog.isShowing()) return;
        toast(Ui.errorText(c, e));
        dialog.dismiss();
    }

    // ───────────────────────── 그리기 ─────────────────────────

    private void render() {
        if (!dialog.isShowing()) return;
        progress.setVisibility(View.GONE);
        body.setVisibility(View.VISIBLE);
        Map<String, Member> byUid = new HashMap<>();
        for (Member m : members) byUid.put(m.uid, m);
        renderStats();
        renderRequests(byUid);
        renderTasks(byUid);
        renderForm();
        renderPass();
        renderLogs(byUid);
    }

    private <T extends View> T find(int id) {
        return dialog.findViewById(id);
    }

    private View row(LinearLayout parent) {
        View r = LayoutInflater.from(c).inflate(R.layout.item_leader_row, parent, false);
        parent.addView(r);
        return r;
    }

    private void emptyRow(LinearLayout parent, int text) {
        View r = row(parent);
        TextView title = r.findViewById(R.id.tvRowTitle);
        title.setText(text);
        title.setTextColor(ContextCompat.getColor(c, R.color.sub));
        title.setTypeface(null, android.graphics.Typeface.NORMAL);
    }

    // ① 팀 진행 현황 — 숫자 네 칸 · 팀 전체 막대 · 팀원별 막대
    private void renderStats() {
        int total = tasks.size(), done = 0, doing = 0, late = 0, free = 0;
        for (Task t : tasks) {
            if ("완료".equals(t.status)) done++;
            else if ("진행".equals(t.status)) doing++;
            if (isLate(t)) late++;
            if (owner(t).isEmpty()) free++;
        }
        int waiting = total - done - doing;
        this.<TextView>find(R.id.tvStatRate).setText(c.getString(R.string.leader_percent, total == 0 ? 0 : Math.round(done * 100f / total)));
        this.<TextView>find(R.id.tvStatTotal).setText(String.valueOf(total));
        TextView tvLate = find(R.id.tvStatLate);
        tvLate.setText(String.valueOf(late));
        tvLate.setTextColor(ContextCompat.getColor(c, late > 0 ? R.color.late : R.color.ink));
        TextView tvFree = find(R.id.tvStatFree);
        tvFree.setText(String.valueOf(free));
        tvFree.setTextColor(ContextCompat.getColor(c, free > 0 ? R.color.request : R.color.ink));

        weight(find(R.id.vAllDone), done);
        weight(find(R.id.vAllDoing), doing);
        weight(find(R.id.vAllWaiting), total == 0 ? 1 : waiting);
        this.<TextView>find(R.id.tvStatLegend).setText(c.getString(R.string.leader_stat_legend, done, doing, waiting));

        // 팀원별. 가장 많이 맡은 사람의 막대가 줄을 가득 채우고 나머지는 그에 견준 길이다
        Map<String, int[]> per = new HashMap<>();     // uid → {맡은 수, 완료, 진행, 시간, 늦어짐}
        int max = 0;
        for (Task t : tasks) {
            String uid = owner(t);
            if (uid.isEmpty()) continue;
            int[] n = per.get(uid);
            if (n == null) { n = new int[5]; per.put(uid, n); }
            n[0]++;
            if ("완료".equals(t.status)) n[1]++;
            else if ("진행".equals(t.status)) n[2]++;
            if (!"완료".equals(t.status)) n[3] += t.estHours;
            if (isLate(t)) n[4]++;
            max = Math.max(max, n[0]);
        }
        LinearLayout ll = find(R.id.llStatMembers);
        ll.removeAllViews();
        for (Member m : members) {
            int[] n = per.get(m.uid);
            if (n == null) n = new int[5];
            View r = row(ll);
            ((TextView) r.findViewById(R.id.tvRowTitle)).setText(m.name);
            TextView end = r.findViewById(R.id.tvRowEnd);
            end.setVisibility(View.VISIBLE);
            end.setText(n[4] > 0
                    ? c.getString(R.string.leader_member_count_late, n[1], n[0], n[3], n[4])
                    : c.getString(R.string.leader_member_count, n[1], n[0], n[3]));
            end.setTextColor(ContextCompat.getColor(c, n[4] > 0 ? R.color.late : R.color.sub));
            r.findViewById(R.id.llRowBar).setVisibility(View.VISIBLE);
            weight(r.findViewById(R.id.vRowDone), n[1]);
            weight(r.findViewById(R.id.vRowDoing), n[2]);
            weight(r.findViewById(R.id.vRowRest), n[0] - n[1] - n[2]);
            weight(r.findViewById(R.id.vRowPad), max == 0 ? 1 : max - n[0]);
        }
    }

    // ② 기다리는 수정 요청 — 업무 세그 맨 위의 카드와 같은 모양
    private void renderRequests(Map<String, Member> byUid) {
        LinearLayout ll = find(R.id.llLeaderRequests);
        ll.removeAllViews();
        Map<String, Task> byId = new HashMap<>();
        for (Task t : tasks) byId.put(t.taskId, t);
        int shown = 0;
        for (TaskEdit e : edits) {
            Task t = byId.get(e.taskId);
            if (t == null) continue;
            View card = LayoutInflater.from(c).inflate(R.layout.item_task_edit, ll, false);
            ((TextView) card.findViewById(R.id.tvEditTitle)).setText(
                    c.getString(e.isRelease() ? R.string.role_release_card_title : R.string.role_edit_card_title,
                            name(byUid, e.requesterUid), t.title));
            ((TextView) card.findViewById(R.id.tvEditChanges)).setText(
                    FirestoreRepo.editSummary(t.title, t.phase, t.estHours, t.priority, t.dueDate, t.detail, t.difficulty, e));
            Button approve = card.findViewById(R.id.btnApprove);
            Button reject = card.findViewById(R.id.btnReject);
            approve.setEnabled(!busy);
            reject.setEnabled(!busy);
            approve.setOnClickListener(x -> { if (begin()) FirestoreRepo.get().approveTaskEdit(teamId, e.taskId, after()); });
            reject.setOnClickListener(x -> { if (begin()) FirestoreRepo.get().rejectTaskEdit(teamId, e.taskId, after()); });
            ll.addView(card);
            shown++;
        }
        // 팀원이 적은 난이도 — 승인하면 그 값으로, 거절하면 "중"으로 확정된다 (v1.8)
        for (Task t : CreditScore.waitingDifficulty(tasks, team)) {
            int seen = CreditScore.written(t);   // 팀장이 이 카드에서 본 값. 그 사이 바뀌었으면 저장소가 거절한다
            View card = LayoutInflater.from(c).inflate(R.layout.item_task_edit, ll, false);
            ((TextView) card.findViewById(R.id.tvEditTitle)).setText(
                    c.getString(R.string.role_edit_card_title, name(byUid, t.difficultyByUid), t.title));
            ((TextView) card.findViewById(R.id.tvEditChanges)).setText(c.getString(
                    R.string.role_difficulty_card_change, CreateTaskSheet.difficultyLabel(c, t.difficulty)));
            Button approve = card.findViewById(R.id.btnApprove);
            Button reject = card.findViewById(R.id.btnReject);
            approve.setEnabled(!busy);
            reject.setEnabled(!busy);
            approve.setOnClickListener(x -> { if (begin()) FirestoreRepo.get().approveDifficulty(teamId, t.taskId, seen, after()); });
            reject.setOnClickListener(x -> { if (begin()) FirestoreRepo.get().rejectDifficulty(teamId, t.taskId, seen, after()); });
            ll.addView(card);
            shown++;
        }
        this.<TextView>find(R.id.tvSecRequests).setText(c.getString(R.string.leader_sec_requests, shown));
        if (shown == 0) emptyRow(ll, R.string.leader_requests_empty);
    }

    // ③ 팀원이 맡은 업무 — 팀장은 승인 없이 바로 고치고, 담당을 풀 수 있다. 내 업무는 업무 세그에서 다룬다
    private void renderTasks(Map<String, Member> byUid) {
        LinearLayout ll = find(R.id.llLeaderTasks);
        ll.removeAllViews();
        String me = FirestoreRepo.get().currentUid();
        int shown = 0;
        for (Task t : tasks) {
            String uid = owner(t);
            if (uid.isEmpty() || uid.equals(me)) continue;
            View r = row(ll);
            ((TextView) r.findViewById(R.id.tvRowTitle)).setText(t.title);
            TextView sub = r.findViewById(R.id.tvRowSub);
            sub.setVisibility(View.VISIBLE);
            String line = c.getString(R.string.leader_task_sub, name(byUid, uid), DisplayText.status(c, t.status), t.estHours);
            if (t.dueDate != null) {
                line = c.getString(R.string.leader_task_sub_due, line,
                        DateFormat.format(c.getString(R.string.date_format_md), t.dueDate.toDate()));
            }
            sub.setText(CreateTaskSheet.withDifficulty(c, line, t, team));
            sub.setTextColor(ContextCompat.getColor(c, isLate(t) ? R.color.late : R.color.sub));

            TextView edit = r.findViewById(R.id.tvRowAction);
            edit.setVisibility(View.VISIBLE);
            edit.setText(R.string.role_btn_edit);
            edit.setOnClickListener(x -> {
                if (busy) return;
                new CreateTaskSheet(c, teamId, t, false, R.string.role_edit_help_leader, () -> {
                    changed = true;
                    load();
                }).show();
            });
            // 업무 확정 — 확정하면 맡은 사람이 [되돌리기]를 못 하고 수정 요청으로만 바꾼다 (v1.7)
            TextView tag = r.findViewById(R.id.tvRowTag);
            tag.setVisibility(t.confirmed ? View.VISIBLE : View.GONE);
            tag.setText(R.string.leader_tag_confirmed);
            TextView confirm = r.findViewById(R.id.tvRowAction3);
            confirm.setVisibility(View.VISIBLE);
            confirm.setText(t.confirmed ? R.string.leader_btn_unconfirm : R.string.leader_btn_confirm);
            confirm.setOnClickListener(x -> {
                if (begin()) FirestoreRepo.get().confirmTask(teamId, t.taskId, !t.confirmed, after());
            });
            TextView free = r.findViewById(R.id.tvRowAction2);
            free.setVisibility(View.VISIBLE);
            free.setText(R.string.leader_btn_unassign);
            free.setOnClickListener(x -> askUnassign(t, name(byUid, uid)));
            shown++;
        }
        this.<TextView>find(R.id.tvSecTasks).setText(c.getString(R.string.leader_sec_tasks, shown));
        if (shown == 0) emptyRow(ll, R.string.leader_tasks_empty);
    }

    private void askUnassign(Task t, String ownerName) {
        if (busy) return;
        confirmationDialog = new AlertDialog.Builder(c)
                .setTitle(c.getString(R.string.leader_unassign_title, t.title))
                .setMessage(c.getString(R.string.leader_unassign_message, ownerName))
                .setPositiveButton(R.string.leader_btn_unassign, (d, w) -> {
                    if (begin()) FirestoreRepo.get().unassignTask(teamId, t.taskId, after());
                })
                .setNegativeButton(R.string.role_btn_cancel, null)
                .show();
    }

    // 기여도 양식 (v1.8) — 네 항목을 칩으로 켜고 끈다. 고를 때마다 저장하면 대화에 소식이 줄줄이 올라가므로 [양식 저장]을 눌러야 저장한다
    private static final int[] FORM_LABELS = {
            R.string.leader_form_hours, R.string.leader_form_priority, R.string.leader_form_due, R.string.leader_form_difficulty};

    private void renderForm() {
        if (formDraft == null) {
            formDraft = new java.util.HashSet<>();
            for (String f : Team.CREDIT_FIELDS) if (Team.fieldOn(team, f)) formDraft.add(f);
        }
        LinearLayout ll = find(R.id.llLeaderForm);
        ll.removeAllViews();
        boolean dirty = false;
        for (int i = 0; i < Team.CREDIT_FIELDS.length; i++) {
            String field = Team.CREDIT_FIELDS[i];
            TextView chip = new TextView(c, null, 0, R.style.Chip);
            chip.setText(FORM_LABELS[i]);
            chip.setSelected(formDraft.contains(field));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Ui.dp(c, 8));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(x -> {
                if (busy) return;
                if (!formDraft.remove(field)) formDraft.add(field);
                renderForm();
            });
            ll.addView(chip);
            if (formDraft.contains(field) != Team.fieldOn(team, field)) dirty = true;
        }
        boolean hours = formDraft.contains(Team.FIELD_HOURS), diff = formDraft.contains(Team.FIELD_DIFFICULTY);
        this.<TextView>find(R.id.tvLeaderFormNote).setText(hours && diff ? R.string.leader_form_note_both
                : hours ? R.string.leader_form_note_hours
                : diff ? R.string.leader_form_note_difficulty : R.string.leader_form_note_none);
        Button save = find(R.id.btnLeaderFormSave);
        save.setEnabled(dirty && !busy);
        save.setOnClickListener(x -> {
            if (!begin()) return;
            save.setEnabled(false);
            FirestoreRepo.get().updateCreditForm(teamId, new ArrayList<>(formDraft), formRevision, new RepoCallback<Void>() {
                @Override public void onResult(Void data) {
                    busy = false;
                    changed = true;
                    formDraft = null;   // 저장한 양식을 다시 읽어 칩을 맞춘다
                    if (!dialog.isShowing()) return;
                    toast(c.getString(R.string.leader_form_saved));
                    load();
                }
                @Override public void onError(Exception e) {
                    busy = false;
                    formDraft = null;   // 그 사이 양식이 바뀌었을 수 있다. 서버 것을 다시 보여 준다
                    if (!dialog.isShowing()) return;
                    toast(Ui.errorText(c, e));
                    load();
                }
            });
        });
    }

    // ④ 팀장 넘기기 — 넘기면 나는 팀원이 되어 이 메뉴를 더 쓸 수 없으므로 시트를 닫는다
    private void renderPass() {
        LinearLayout ll = find(R.id.llLeaderPass);
        ll.removeAllViews();
        String me = FirestoreRepo.get().currentUid();
        int shown = 0;
        for (Member m : members) {
            if (m.uid.equals(me)) continue;
            View r = row(ll);
            ((TextView) r.findViewById(R.id.tvRowTitle)).setText(m.name);
            String role = nz(m.roleName);
            if (!role.isEmpty()) {
                TextView sub = r.findViewById(R.id.tvRowSub);
                sub.setVisibility(View.VISIBLE);
                sub.setText(role);
            }
            TextView pass = r.findViewById(R.id.tvRowAction);
            pass.setVisibility(View.VISIBLE);
            pass.setText(R.string.role_btn_pass_confirm);
            pass.setOnClickListener(x -> askPass(m));
            shown++;
        }
        if (shown == 0) emptyRow(ll, R.string.leader_pass_empty);
    }

    private void askPass(Member to) {
        if (busy) return;
        String name = nz(to.name);
        confirmationDialog = new AlertDialog.Builder(c)
                .setTitle(c.getString(R.string.role_pass_title, name))
                .setMessage(c.getString(R.string.role_pass_message, name))
                .setPositiveButton(R.string.role_btn_pass_confirm, (d, w) -> {
                    if (!begin()) return;
                    FirestoreRepo.get().setLeader(teamId, to.uid, new RepoCallback<Void>() {
                        @Override public void onResult(Void data) {
                            busy = false;
                            changed = true;
                            if (dialog.isShowing()) dialog.dismiss();
                        }
                        @Override public void onError(Exception e) {
                            busy = false;
                            if (dialog.isShowing()) { toast(Ui.errorText(c, e)); render(); }
                        }
                    });
                })
                .setNegativeButton(R.string.role_btn_cancel, null)
                .show();
    }

    // ⑤ 처리 기록 — 최근 것부터
    private void renderLogs(Map<String, Member> byUid) {
        LinearLayout ll = find(R.id.llLeaderLogs);
        ll.removeAllViews();
        for (TaskEditLog l : logs) {
            View r = row(ll);
            boolean ok = "승인".equals(l.result);
            TextView tag = r.findViewById(R.id.tvRowTag);
            tag.setVisibility(View.VISIBLE);
            tag.setText(ok ? R.string.role_btn_approve : R.string.role_btn_reject);
            tag.setBackgroundResource(ok ? R.drawable.bg_tag_done : R.drawable.bg_tag_late);
            tag.setTextColor(ContextCompat.getColor(c, ok ? R.color.done : R.color.late));
            ((TextView) r.findViewById(R.id.tvRowTitle)).setText(
                    c.getString(R.string.role_edit_card_title, name(byUid, l.requesterUid), nz(l.taskTitle)));
            TextView end = r.findViewById(R.id.tvRowEnd);
            end.setVisibility(View.VISIBLE);
            end.setText(DateFormat.format(c.getString(R.string.date_format_md), l.decidedAt.toDate()));
            TextView sub = r.findViewById(R.id.tvRowSub);
            sub.setVisibility(View.VISIBLE);
            sub.setText(nz(l.changes));
        }
        this.<TextView>find(R.id.tvSecLogs).setText(c.getString(R.string.leader_sec_logs, logs.size()));
        if (logs.isEmpty()) emptyRow(ll, R.string.leader_logs_empty);
    }

    // ───────────────────────── 바꾸기 ─────────────────────────

    /** 응답이 오기 전에 또 누르지 못하게 한다. 이미 처리 중이면 false */
    private boolean begin() {
        if (busy) return false;
        busy = true;
        return true;
    }

    /** 성공이든 실패든 다시 읽는다. 실패면 저장소가 알려 준 이유를 띄운다 */
    private RepoCallback<Void> after() {
        return new RepoCallback<Void>() {
            @Override public void onResult(Void data) {
                busy = false;
                changed = true;
                if (dialog.isShowing()) load();
            }
            @Override public void onError(Exception e) {
                busy = false;
                if (!dialog.isShowing()) return;
                toast(Ui.errorText(c, e));
                load();
            }
        };
    }

    // ───────────────────────── 부품 ─────────────────────────

    // 마감이 있고 오늘이 마감 날짜보다 뒤이고 완료가 아니면 늦어짐. 당일은 늦어짐이 아니다 (역할 F-36)
    private static boolean isLate(Task t) {
        return t.dueDate != null && !"완료".equals(t.status) && Ui.daysUntil(t.dueDate.toDate()) < 0;
    }

    private static String owner(Task t) {
        return t.assigneeUid == null ? "" : t.assigneeUid;
    }

    private String name(Map<String, Member> byUid, String uid) {
        Member m = byUid.get(uid);
        return m == null || m.name == null || m.name.isEmpty() ? c.getString(R.string.account_deleted_user) : m.name;
    }

    private static void weight(View v, float w) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.weight = Math.max(0, w);
        v.setLayoutParams(lp);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private void toast(String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }
}
