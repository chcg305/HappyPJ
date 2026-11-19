package com.kookmin.happyproject.role;

import android.app.DatePickerDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.Timestamp;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.TaskEdit;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * S-08b 업무 만들기 시트 (목업 PDF 6쪽).  담당 : 아이게림
 * 아래에서 올라오는 BottomSheetDialog. 새 라이브러리 없이 이미 쓰는 Material Components 안의 것을 쓴다 (스펙 9절).
 * 같은 시트를 업무 고치기에도 쓴다 (v1.6) — 입력 칸이 같아서 화면을 하나 더 만들지 않았다.
 */
class CreateTaskSheet {

    interface Listener {
        void onCreated(Task task);
    }

    // 예상 시간 1~20시간, 1시간 단위, 처음 1시간 (F-26, Q-12)
    private static final int MIN_HOURS = 1;
    private static final int MAX_HOURS = 20;

    // Task.priority 에 저장하는 값. 화면 글자와 따로 둔다 — 글자를 고쳐도 데이터가 바뀌지 않게 (마스터 8.3)
    private static final String[] PRIORITY_VALUES = {"높음", "보통", "낮음"};
    private static final int[] PRIORITY_LABELS = {
            R.string.role_priority_high, R.string.role_priority_normal, R.string.role_priority_low};
    private static final int[] PRIORITY_DOTS = {R.color.request, R.color.sub, R.color.muted};   // F-27

    // Task.difficulty 에 저장하는 값과 화면 글자 (v1.8)
    private static final int[] DIFFICULTY_VALUES = {Task.DIFFICULTY_LOW, Task.DIFFICULTY_MID, Task.DIFFICULTY_HIGH};
    private static final int[] DIFFICULTY_LABELS = {
            R.string.role_difficulty_low, R.string.role_difficulty_mid, R.string.role_difficulty_high};

    /** 난이도 값의 화면 글자. 빈 값이면 "없음" */
    static String difficultyLabel(Context c, Integer value) {
        for (int i = 0; i < DIFFICULTY_VALUES.length; i++) {
            if (value != null && value == DIFFICULTY_VALUES[i]) return c.getString(DIFFICULTY_LABELS[i]);
        }
        return c.getString(R.string.role_difficulty_none);
    }

    /** 업무 줄의 아랫글 뒤에 난이도를 붙인다. 난이도 항목이 꺼졌거나 적지 않은 업무는 그대로 둔다 (v1.8) */
    static String withDifficulty(Context c, String base, Task t, Team form) {
        Integer d = CreditScore.written(t);
        if (d == null || !CreditScore.difficultyOn(form)) return base;
        return c.getString(CreditScore.pending(t) ? R.string.role_task_meta_pending : R.string.role_task_meta_difficulty,
                base, difficultyLabel(c, d));
    }

    private final Context c;
    private final String teamId;
    private final Listener listener;
    private final BottomSheetDialog dialog;

    // 고치기 모드 (v1.6). editing 이 null 이면 만들기
    private final Task editing;
    // true 면 바로 고치지 않고 팀장에게 수정 요청을 보낸다 (가져간 업무를 팀원이 고칠 때)
    private final boolean needsApproval;
    private final int editHelp;
    private final Runnable onSaved;

    private EditText etTaskTitle;
    private EditText etTaskDetail;   // 업무 내용 (v1.7)
    private LinearLayout llPhases, llPriority, llAssignee, llDifficulty;
    private TextView tvHours, tvDue, tvDifficultyHelp;
    private View sheet;
    private Button btnCreate;

    // 저장소가 돌려준 Team.phases 를 그대로 고치면 저장소 안의 목록이 바뀐다. 복사본을 쓴다
    private final List<String> phases = new ArrayList<>();
    private String selectedPhase = "";
    private int hours = MIN_HOURS;
    private String priority = "보통";
    private Timestamp dueDate = null;
    private String assigneeUid = "";                    // "" = [미정] (F-28)
    private boolean creating;
    private boolean changingPhase;
    private android.app.Dialog childDialog;
    // 난이도 (v1.8). null = 고르지 않음(빈 값). 고른 칩을 다시 누르면 빈 값으로 돌아간다
    private Integer difficulty = null;
    // 팀장이 정한 기여도 양식. 팀을 읽은 뒤에 채워지고, 그 전에는 네 항목 칸을 숨겨 둔다 (v1.8)
    private Team form;
    private final List<TextView> difficultyChips = new ArrayList<>();

    private final List<TextView> priorityChips = new ArrayList<>();
    private TextView chipUnassigned;
    private final Map<String, FrameLayout> avatarRings = new HashMap<>();

    CreateTaskSheet(Context c, String teamId, Listener listener, Runnable onPhasesChanged) {
        this.c = c;
        this.teamId = teamId;
        this.listener = listener;
        this.dialog = new BottomSheetDialog(c);
        this.editing = null;
        this.needsApproval = false;
        this.editHelp = 0;
        this.onSaved = onPhasesChanged;
    }

    /** 고치기 모드. 담당자는 여기서 바꾸지 않는다 — [가져가기] · [되돌리기] 로 바꾼다 */
    CreateTaskSheet(Context c, String teamId, Task editing, boolean needsApproval, int editHelp, Runnable onSaved) {
        this.c = c;
        this.teamId = teamId;
        this.listener = null;
        this.dialog = new BottomSheetDialog(c);
        this.editing = editing;
        this.needsApproval = needsApproval;
        this.editHelp = editHelp;
        this.onSaved = onSaved;
    }

    void show() {
        View v = LayoutInflater.from(c).inflate(R.layout.sheet_create_task, null);
        dialog.setContentView(v);
        sheet = v;
        // 입력 칸이 많아 처음부터 다 펼친다. 반만 올라오면 [만들기] 가 안 보인다
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);

        etTaskTitle = v.findViewById(R.id.etTaskTitle);
        etTaskDetail = v.findViewById(R.id.etTaskDetail);
        llPhases = v.findViewById(R.id.llPhases);
        llPriority = v.findViewById(R.id.llPriority);
        llAssignee = v.findViewById(R.id.llAssignee);
        tvHours = v.findViewById(R.id.tvHours);
        tvDue = v.findViewById(R.id.tvDue);
        llDifficulty = v.findViewById(R.id.llDifficulty);
        tvDifficultyHelp = v.findViewById(R.id.tvDifficultyHelp);
        btnCreate = v.findViewById(R.id.btnCreate);

        etTaskTitle.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable s) { updateCreateEnabled(); }
        });

        v.findViewById(R.id.btnHoursMinus).setOnClickListener(x -> setHours(hours - 1));
        v.findViewById(R.id.btnHoursPlus).setOnClickListener(x -> setHours(hours + 1));
        setHours(MIN_HOURS);

        if (editing != null) {
            // 지금 값을 채워 넣는다. 템플릿 업무는 시간이 범위 밖일 수 있어 1~20 안으로 맞춘다
            ((TextView) v.findViewById(R.id.tvSheetTitle)).setText(
                    needsApproval ? R.string.role_edit_request_title : R.string.role_edit_sheet_title);
            ((TextView) v.findViewById(R.id.tvCreateHelp)).setText(editHelp);
            etTaskTitle.setText(editing.title);
            if (editing.detail != null) etTaskDetail.setText(editing.detail);
            setHours(Math.max(MIN_HOURS, Math.min(MAX_HOURS, editing.estHours)));
            if (editing.priority != null) priority = editing.priority;
            difficulty = CreditScore.written(editing);
            dueDate = editing.dueDate;
            if (dueDate != null) tvDue.setText(DateFormat.format(c.getString(R.string.date_format_md), dueDate.toDate()));
            v.findViewById(R.id.tvAssigneeLabel).setVisibility(View.GONE);
            v.findViewById(R.id.hsvAssignee).setVisibility(View.GONE);
            btnCreate.setText(saveLabel());
        }

        buildPriorityChips();
        buildDifficultyChips();
        tvDue.setOnClickListener(x -> pickDueDate());
        btnCreate.setOnClickListener(x -> { if (editing != null) save(); else create(); });
        updateCreateEnabled();

        loadPhases();
        if (editing == null) loadMembers();
        // 화면 재생성 뒤 옛 창이 남거나 늦은 저장 응답이 옛 화면을 갱신하지 않게 한다.
        if (c instanceof androidx.lifecycle.LifecycleOwner) {
            androidx.lifecycle.Lifecycle lifecycle = ((androidx.lifecycle.LifecycleOwner) c).getLifecycle();
            androidx.lifecycle.LifecycleEventObserver observer = (owner, event) -> {
                if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) dialog.dismiss();
            };
            lifecycle.addObserver(observer);
            dialog.setOnDismissListener(d -> {
                lifecycle.removeObserver(observer);
                if (childDialog != null) childDialog.dismiss();
            });
        }
        dialog.show();
    }

    // ───────────────────────── 단계 (F-22, F-24, F-25) ─────────────────────────

    private void loadPhases() {
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override
            public void onResult(Team team) {
                if (!dialog.isShowing()) return;
                form = team;
                applyForm();
                phases.clear();
                if (team.phases != null) phases.addAll(team.phases);
                selectedPhase = phases.isEmpty() ? "" : phases.get(0);   // 처음 값 = 첫째 단계
                if (editing != null && editing.phase != null && !editing.phase.isEmpty()) {
                    // 업무의 단계가 팀 목록에서 빠졌어도 고르던 값을 잃지 않게 칩으로 보여 준다
                    if (!phases.contains(editing.phase)) phases.add(editing.phase);
                    selectedPhase = editing.phase;
                }
                renderPhases();
                updateCreateEnabled();
            }

            @Override
            public void onError(Exception e) {
                if (dialog.isShowing()) toast(Ui.errorText(c, e));
            }
        });
    }

    private void renderPhases() {
        llPhases.removeAllViews();
        if (phases.isEmpty()) llPhases.addView(chip(c.getString(R.string.role_phase_none)));
        boolean leader = form != null && !FirestoreRepo.get().currentUid().isEmpty()
                && FirestoreRepo.get().currentUid().equals(form.leaderUid);
        for (String p : phases) {
            View.OnClickListener select = x -> { selectedPhase = p; renderPhases(); updateCreateEnabled(); };
            // 팀장에게도 ✎ · × 는 고른 단계 하나에만 보인다. 모든 칩에 두면 줄이 복잡해서 (11/19)
            if (leader && p.equals(selectedPhase)) {
                llPhases.addView(editablePhaseChip(p, select));
            } else {
                TextView chip = chip(p);
                chip.setSelected(p.equals(selectedPhase));
                chip.setOnClickListener(select);
                chip.setEnabled(!changingPhase);
                llPhases.addView(chip);
            }
        }
        // [＋ 새 단계] — Chip 모양에 배경만 점선 (스펙 9절)
        TextView add = chip(c.getString(R.string.role_btn_new_phase));
        add.setBackgroundResource(R.drawable.bg_dashed);
        add.setTextColor(ContextCompat.getColor(c, R.color.primary));
        add.setEnabled(!changingPhase);
        add.setOnClickListener(x -> askNewPhase());
        llPhases.addView(add);
    }

    /**
     * 팀장이 고른 단계 칩 — 이름 옆에 ✎(이름 바꾸기) · ×(삭제)를 같은 칩 안에 넣는다.
     * ✎ · × 를 따로 칩으로 두면 그것도 단계처럼 보여서 하나로 묶었다. 이름을 누르면 그 단계를 고른다
     */
    private View editablePhaseChip(String p, View.OnClickListener select) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackgroundResource(R.drawable.bg_chip_select);
        box.setPadding(Ui.dp(c, 14), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Ui.dp(c, 8));
        box.setLayoutParams(lp);
        box.setSelected(p.equals(selectedPhase));
        box.setEnabled(!changingPhase);
        box.setOnClickListener(select);

        TextView label = new TextView(c, null, 0, R.style.Chip);
        label.setBackground(null);
        label.setPadding(0, Ui.dp(c, 4), Ui.dp(c, 2), Ui.dp(c, 4));
        label.setText(p);
        box.addView(label);   // 글자는 눌러도 칩(box)이 받는다 — 고르기

        box.addView(chipIcon(R.string.role_phase_edit_icon,
                c.getString(R.string.role_phase_rename, p), x -> askRenamePhase(p)));
        box.addView(chipIcon(R.string.role_phase_delete_icon,
                c.getString(R.string.role_phase_delete, p), x -> askDeletePhase(p)));
        return box;
    }

    private TextView chipIcon(int icon, String description, View.OnClickListener onClick) {
        TextView t = new TextView(c, null, 0, R.style.Chip);
        t.setBackground(null);
        t.setText(icon);
        t.setTextColor(ContextCompat.getColor(c, R.color.sub));
        int h = Ui.dp(c, 8);
        t.setPadding(h, Ui.dp(c, 4), h, Ui.dp(c, 4));   // 손가락으로 누르기 쉽게 여백을 둔다
        t.setContentDescription(description);
        t.setEnabled(!changingPhase);
        t.setOnClickListener(onClick);
        return t;
    }

    private void setChangingPhase(boolean busy) {
        changingPhase = busy;
        renderPhases();
        updateCreateEnabled();
    }

    private void askRenamePhase(String phase) {
        EditText input = new EditText(c);
        input.setSingleLine(true);
        input.setText(phase);
        AlertDialog prompt = new AlertDialog.Builder(c)
                .setTitle(c.getString(R.string.role_phase_rename, phase)).setView(input)
                .setNegativeButton(R.string.role_btn_cancel, null)
                .setPositiveButton(R.string.role_btn_save, null).create();
        childDialog = prompt;
        prompt.setOnShowListener(d -> prompt.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty() || phases.contains(name)) {
                input.setError(c.getString(R.string.role_phase_invalid)); return;
            }
            prompt.dismiss();
            setChangingPhase(true);
            FirestoreRepo.get().renamePhase(teamId, phase, name, phaseCallback(phase, name, false));
        }));
        prompt.show();
    }

    private void askDeletePhase(String phase) {
        setChangingPhase(true);
        FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<Task>>() {
            @Override public void onResult(List<Task> tasks) {
                if (!dialog.isShowing()) return;
                java.util.Set<String> ids = new java.util.HashSet<>();
                for (Task task : tasks) if (phase.equals(task.phase)) ids.add(task.taskId);
                FirestoreRepo.get().loadSlots(teamId, new RepoCallback<List<com.kookmin.happyproject.model.Slot>>() {
                    @Override public void onResult(List<com.kookmin.happyproject.model.Slot> slots) {
                        if (!dialog.isShowing()) return;
                        int count = 0;
                        for (com.kookmin.happyproject.model.Slot slot : slots)
                            if (phase.equals(slot.phase) || ids.contains(slot.taskId)) count++;
                        AlertDialog prompt = new AlertDialog.Builder(c)
                                .setTitle(c.getString(R.string.role_phase_delete, phase))
                                .setMessage(c.getString(R.string.role_phase_delete_confirm, phase, ids.size(), count))
                                .setNegativeButton(R.string.role_btn_cancel, (d, w) -> setChangingPhase(false))
                                .setPositiveButton(R.string.role_phase_delete_action, (d, w) ->
                                        FirestoreRepo.get().deletePhase(teamId, phase,
                                                phaseCallback(phase, null, editing != null && ids.contains(editing.taskId))))
                                .create();
                        prompt.setOnCancelListener(d -> setChangingPhase(false));
                        childDialog = prompt;
                        prompt.show();
                    }
                    @Override public void onError(Exception e) { phaseError(e); }
                });
            }
            @Override public void onError(Exception e) { phaseError(e); }
        });
    }

    private void phaseError(Exception e) {
        if (!dialog.isShowing()) return;
        setChangingPhase(false);
        toast(Ui.errorText(c, e));
    }

    private RepoCallback<Void> phaseCallback(String oldName, String newName, boolean deletedEditing) {
        return new RepoCallback<Void>() {
            @Override public void onResult(Void ignored) {
                if (!dialog.isShowing()) return;
                // 고치던 업무까지 삭제됐으면 저장 버튼으로 되살릴 수 없도록 시트를 닫는다.
                if (deletedEditing) {
                    dialog.dismiss();
                    if (onSaved != null) onSaved.run();
                    return;
                }
                int index = phases.indexOf(oldName);
                if (index >= 0) {
                    if (newName == null) phases.remove(index); else phases.set(index, newName);
                }
                if (oldName.equals(selectedPhase))
                    selectedPhase = newName != null ? newName : phases.isEmpty() ? "" : phases.get(0);
                if (editing != null && oldName.equals(editing.phase) && newName != null) editing.phase = newName;
                setChangingPhase(false);
                if (onSaved != null) onSaved.run();
            }
            @Override public void onError(Exception e) { phaseError(e); }
        };
    }

    private void askNewPhase() {
        EditText et = new EditText(c);
        et.setHint(R.string.role_new_phase_hint);
        et.setSingleLine(true);
        FrameLayout box = new FrameLayout(c);
        int pad = Ui.dp(c, 20);
        box.setPadding(pad, Ui.dp(c, 8), pad, 0);
        box.addView(et);

        childDialog = new AlertDialog.Builder(c)
                .setTitle(R.string.role_new_phase_title)
                .setView(box)
                .setPositiveButton(R.string.role_btn_add, (d, w) -> addPhase(et.getText().toString().trim()))
                .setNegativeButton(R.string.role_btn_cancel, null)
                .show();
    }

    private void addPhase(String name) {
        if (name.isEmpty()) return;                  // F-25 빈 이름은 무시
        if (phases.contains(name)) {                 // F-25 · E-16 이미 있으면 부르지 않고 고른다
            selectedPhase = name;
            renderPhases();
            return;
        }
        FirestoreRepo.get().addPhase(teamId, name, new RepoCallback<Void>() {
            @Override
            public void onResult(Void data) {
                if (!dialog.isShowing()) return;
                phases.add(name);
                selectedPhase = name;
                renderPhases();
                updateCreateEnabled();
            }

            @Override
            public void onError(Exception e) {
                if (dialog.isShowing()) toast(c.getString(R.string.role_err_add_phase));
            }
        });
    }

    // ───────────────────────── 기여도 양식 (v1.8) ─────────────────────────

    private boolean on(String field) {
        return Team.fieldOn(form, field);
    }

    // 팀장이 켠 항목의 칸만 보인다. 꺼진 항목은 만들 때 빈 값으로, 고칠 때는 업무에 있던 값 그대로 보낸다
    private void applyForm() {
        show(on(Team.FIELD_HOURS), R.id.tvHoursLabel, R.id.llHoursRow);
        show(on(Team.FIELD_PRIORITY), R.id.tvPriorityLabel, R.id.llPriority);
        show(on(Team.FIELD_DUE), R.id.tvDueLabel, R.id.tvDue);
        show(on(Team.FIELD_DIFFICULTY), R.id.tvDifficultyLabel, R.id.llDifficulty, R.id.tvDifficultyHelp);
        refreshDifficulty();
    }

    private void show(boolean visible, int... ids) {
        for (int id : ids) sheet.findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    // ───────────────────────── 난이도 (v1.8) ─────────────────────────

    private void buildDifficultyChips() {
        llDifficulty.removeAllViews();
        difficultyChips.clear();
        for (int i = 0; i < DIFFICULTY_VALUES.length; i++) {
            int value = DIFFICULTY_VALUES[i];
            TextView chip = chip(c.getString(DIFFICULTY_LABELS[i]));
            chip.setOnClickListener(x -> {
                // 고른 칩을 다시 누르면 빈 값으로 돌아간다. 다만 이미 난이도가 적힌 업무를 고칠 때는 막는다 —
                // 저장소는 빈 값(null)을 "난이도는 그대로"로 읽어서, 풀린 것처럼 보이고 실제로는 안 바뀌기 때문이다
                boolean canClear = editing == null || CreditScore.written(editing) == null;
                if (difficulty != null && difficulty == value) {
                    if (canClear) difficulty = null;
                } else {
                    difficulty = value;
                }
                refreshDifficulty();
            });
            difficultyChips.add(chip);
            llDifficulty.addView(chip);
        }
        refreshDifficulty();
    }

    private void refreshDifficulty() {
        for (int i = 0; i < difficultyChips.size(); i++) {
            difficultyChips.get(i).setSelected(difficulty != null && difficulty == DIFFICULTY_VALUES[i]);
        }
        // 누가 저장하느냐에 따라 바로 확정되는지 승인을 기다리는지가 달라서, 저장하기 전에 알려 준다
        boolean leader = form != null && FirestoreRepo.get().currentUid().equals(form.leaderUid);
        Integer was = editing == null ? null : CreditScore.written(editing);
        if (!leader && editing != null && CreditScore.pending(editing) && was.equals(difficulty)) {
            tvDifficultyHelp.setText(c.getString(R.string.role_difficulty_help_pending, difficultyLabel(c, was)));
        } else {
            tvDifficultyHelp.setText(leader ? R.string.role_difficulty_help_leader : R.string.role_difficulty_help_member);
        }
    }

    // ───────────────────────── 예상 시간 (F-26) ─────────────────────────

    private void setHours(int value) {
        if (value < MIN_HOURS || value > MAX_HOURS) return;   // 넘어가면 값을 바꾸지 않는다 (A-15)
        hours = value;
        tvHours.setText(c.getString(R.string.role_hours_value, hours));
    }

    // ───────────────────────── 우선순위 (F-27) ─────────────────────────

    private void buildPriorityChips() {
        llPriority.removeAllViews();
        priorityChips.clear();
        for (int i = 0; i < PRIORITY_VALUES.length; i++) {
            String value = PRIORITY_VALUES[i];
            String label = "● " + c.getString(PRIORITY_LABELS[i]);
            SpannableString s = new SpannableString(label);
            s.setSpan(new ForegroundColorSpan(ContextCompat.getColor(c, PRIORITY_DOTS[i])),
                    0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView chip = chip(s);
            chip.setOnClickListener(x -> { priority = value; refreshPriority(); });
            priorityChips.add(chip);
            llPriority.addView(chip);
        }
        refreshPriority();
    }

    private void refreshPriority() {
        for (int i = 0; i < priorityChips.size(); i++) {
            priorityChips.get(i).setSelected(PRIORITY_VALUES[i].equals(priority));
        }
    }

    // ───────────────────────── 마감 (F-28, 선택) ─────────────────────────

    private void pickDueDate() {
        Calendar now = Calendar.getInstance();
        DatePickerDialog picker = new DatePickerDialog(c, (view, y, m, d) -> {
            Calendar cal = Calendar.getInstance();
            cal.clear();
            cal.set(y, m, d);   // 늦어짐은 날짜만 비교하므로 시각은 0시로 둔다 (F-29, F-36)
            dueDate = new Timestamp(cal.getTime());
            tvDue.setText(DateFormat.format(c.getString(R.string.date_format_md), cal.getTime()));
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));

        // 오늘보다 이른 날은 못 고른다 (A-34). 지금 시각을 그대로 넣으면 오늘도 막히는 기기가 있어 오늘 0시로
        Calendar today = Calendar.getInstance();
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        picker.getDatePicker().setMinDate(today.getTimeInMillis());
        childDialog = picker;
        picker.show();
    }

    // ───────────────────────── 담당자 (F-28) ─────────────────────────

    private void loadMembers() {
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override
            public void onResult(List<Member> members) {
                if (dialog.isShowing()) renderAssignees(members);
            }

            @Override
            public void onError(Exception e) {
                if (dialog.isShowing()) renderAssignees(new ArrayList<>());
            }
        });
    }

    private void renderAssignees(List<Member> members) {
        llAssignee.removeAllViews();
        avatarRings.clear();

        chipUnassigned = chip(c.getString(R.string.role_assignee_none));
        chipUnassigned.setOnClickListener(x -> { assigneeUid = ""; refreshAssignee(); });
        llAssignee.addView(chipUnassigned);

        int size = Ui.dp(c, 36);
        int ringPad = Ui.dp(c, 3);
        for (Member m : members) {     // 나 포함, loadMembers 순서 그대로
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            colLp.setMarginStart(Ui.dp(c, 8));
            col.setLayoutParams(colLp);

            FrameLayout ring = new FrameLayout(c);
            ring.setPadding(ringPad, ringPad, ringPad, ringPad);
            TextView avatar = Ui.avatar(c, m, 36);   // 팀장이면 👑
            ring.addView(avatar, new FrameLayout.LayoutParams(size, size));
            col.addView(ring);

            TextView name = new TextView(c, null, 0, R.style.Text_Caption);
            name.setText(m.name);
            col.addView(name);

            col.setOnClickListener(x -> { assigneeUid = m.uid; refreshAssignee(); });
            avatarRings.put(m.uid, ring);
            llAssignee.addView(col);
        }
        refreshAssignee();
    }

    // 고른 아바타 둘레에 primary 테두리 (Q-20 ②, 모듈 안에서 그린다)
    private void refreshAssignee() {
        if (chipUnassigned != null) chipUnassigned.setSelected(assigneeUid.isEmpty());
        for (Map.Entry<String, FrameLayout> e : avatarRings.entrySet()) {
            if (e.getKey().equals(assigneeUid)) {
                GradientDrawable ring = new GradientDrawable();
                ring.setShape(GradientDrawable.OVAL);
                ring.setStroke(Ui.dp(c, 2), ContextCompat.getColor(c, R.color.primary));
                e.getValue().setBackground(ring);
            } else {
                e.getValue().setBackground(null);
            }
        }
    }

    // ───────────────────────── 만들기 (F-23, F-29 ~ F-31) ─────────────────────────

    /** 업무 내용. 비었으면 null — 안 적은 업무와 같게 저장한다 */
    private String detailText() {
        String d = etTaskDetail.getText().toString().trim();
        return d.isEmpty() ? null : d;
    }

    private void updateCreateEnabled() {
        boolean hasTitle = !etTaskTitle.getText().toString().trim().isEmpty();   // F-23 공백만은 안 된다
        btnCreate.setEnabled(!creating && !changingPhase && form != null && hasTitle);
    }

    private void create() {
        Task t = new Task();
        t.title = etTaskTitle.getText().toString().trim();
        t.phase = selectedPhase;
        // 양식에서 꺼진 항목은 빈 값으로 만든다 — 나중에 항목이 켜지면 맡은 사람이 값을 채운다 (v1.8).
        // 우선순위만은 null 을 주면 저장소가 "보통"으로 채운다 (다른 화면이 값이 있다고 보고 쓴다)
        t.estHours = on(Team.FIELD_HOURS) ? hours : 0;
        t.priority = on(Team.FIELD_PRIORITY) ? priority : null;
        t.assigneeUid = assigneeUid;
        t.dueDate = on(Team.FIELD_DUE) ? dueDate : null;   // 안 골랐으면 null (F-29)
        t.difficulty = on(Team.FIELD_DIFFICULTY) ? difficulty : null;
        t.detail = detailText();
        t.dependsOn = new ArrayList<>();     // 연결(S-10)을 안 만들어서 늘 빈 목록
        // taskId · status 는 저장소가 채운다. 담당이 있어도 "대기" 로 생긴다 (Q-8)

        creating = true;
        btnCreate.setText(R.string.role_btn_creating);
        updateCreateEnabled();

        // 미배치 제출 칸은 createTask 가 함께 만든다. 여기서 칸 메서드를 부르지 않는다 (F-30)
        FirestoreRepo.get().createTask(teamId, t, new RepoCallback<Task>() {
            @Override
            public void onResult(Task created) {
                if (!dialog.isShowing()) return;
                dialog.dismiss();
                listener.onCreated(created);
            }

            @Override
            public void onError(Exception e) {
                if (!dialog.isShowing()) return;
                // 입력은 그대로 둔다 (F-31)
                creating = false;
                btnCreate.setText(R.string.role_btn_create);
                updateCreateEnabled();
                toast(c.getString(R.string.role_err_create));
            }
        });
    }

    // ───────────────────────── 고치기 (v1.6) ─────────────────────────

    private int saveLabel() {
        return needsApproval ? R.string.role_btn_edit_request : R.string.role_btn_edit_save;
    }

    private void save() {
        String title = etTaskTitle.getText().toString().trim();
        creating = true;
        btnCreate.setText(R.string.role_btn_edit_saving);
        updateCreateEnabled();

        RepoCallback<Void> done = new RepoCallback<Void>() {
            @Override
            public void onResult(Void data) {
                if (!dialog.isShowing()) return;
                dialog.dismiss();
                toast(c.getString(needsApproval ? R.string.role_edit_requested : R.string.role_edit_saved));
                onSaved.run();
            }

            @Override
            public void onError(Exception e) {
                if (!dialog.isShowing()) return;
                // 입력은 그대로 둔다
                creating = false;
                btnCreate.setText(saveLabel());
                updateCreateEnabled();
                toast(Ui.errorText(c, e));
            }
        };

        // 양식에서 꺼져 칸이 안 보이는 항목은 업무에 있던 값을 그대로 보낸다. 안 그러면 보이지도 않는 값이 바뀐다 (v1.8)
        int newHours = on(Team.FIELD_HOURS) ? hours : editing.estHours;
        String newPriority = on(Team.FIELD_PRIORITY) ? priority : editing.priority;
        Timestamp newDue = on(Team.FIELD_DUE) ? dueDate : editing.dueDate;
        // 난이도는 null 이면 저장소가 건드리지 않는다
        Integer newDifficulty = on(Team.FIELD_DIFFICULTY) ? difficulty : null;

        if (needsApproval) {
            TaskEdit e = new TaskEdit();
            e.taskId = editing.taskId;
            e.title = title;
            e.phase = selectedPhase;
            e.estHours = newHours;
            e.priority = newPriority;
            e.dueDate = newDue;
            e.difficulty = newDifficulty;
            e.detail = detailText();
            e.kind = TaskEdit.KIND_EDIT;
            // requesterUid · createdAt 은 저장소가 채운다
            FirestoreRepo.get().requestTaskEdit(teamId, e, done);
        } else {
            Task t = new Task();
            t.taskId = editing.taskId;
            t.title = title;
            t.phase = selectedPhase;
            t.estHours = newHours;
            t.priority = newPriority;
            t.dueDate = newDue;
            t.difficulty = newDifficulty;
            t.detail = detailText();
            // 담당 · 상태 · 연결은 저장소가 건드리지 않는다
            FirestoreRepo.get().updateTask(teamId, t, done);
        }
    }

    // ───────────────────────── 부품 ─────────────────────────

    private TextView chip(CharSequence text) {
        TextView chip = new TextView(c, null, 0, R.style.Chip);
        chip.setText(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Ui.dp(c, 8));
        chip.setLayoutParams(lp);
        return chip;
    }

    private void toast(String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }
}
