package com.kookmin.happyproject.role;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.WorkNote;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * 나의 업무노트 (v1.7). 할당 탭 아래 [나의 업무노트]를 누르면 열리는 새 화면.
 * 체크리스트와 메모를 내 것만 적어 둔다. [저장]을 누르거나 화면을 나갈 때 서버에 저장한다.
 */
public class WorkNoteActivity extends AppCompatActivity {

    private String teamId = "";
    private View progress, content, error;
    private TextView tvError, tvCheckHeader;
    private LinearLayout llItems;
    private EditText etNewItem;
    private LinearLayout llMemos;

    // 화면에 그린 줄(체크 · 글). 저장할 때 여기서 읽는다
    private final List<WorkNote.Item> items = new ArrayList<>();
    private final List<WorkNote.Memo> memos = new ArrayList<>();
    private boolean loaded;     // 읽기 전에 빈 노트로 덮어쓰지 않게
    private boolean saving;
    private boolean dirty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_work_note);
        progress = findViewById(R.id.progressNote);
        content = findViewById(R.id.svNote);
        error = findViewById(R.id.llNoteError);
        tvError = findViewById(R.id.tvNoteError);
        tvCheckHeader = findViewById(R.id.tvNoteCheckHeader);
        llItems = findViewById(R.id.llNoteItems);
        etNewItem = findViewById(R.id.etNoteNewItem);
        llMemos = findViewById(R.id.llNoteMemos);

        findViewById(R.id.btnNoteBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnNoteSave).setOnClickListener(v -> save(true));
        findViewById(R.id.btnNoteRetry).setOnClickListener(v -> load());
        findViewById(R.id.btnNoteAddItem).setOnClickListener(v -> addItem());
        etNewItem.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { addItem(); return true; }
            return false;
        });
        findViewById(R.id.btnNoteAddMemo).setOnClickListener(v -> editMemo(null));

        teamId = CurrentProject.get(this);
        load();
    }

    /** 화면을 떠날 때 바뀐 것이 있으면 저장한다. 읽기에 실패했으면 빈 노트로 덮어쓰지 않는다 */
    @Override
    protected void onPause() {
        super.onPause();
        if (loaded && dirty) save(false);
    }

    private void load() {
        if (teamId.isEmpty()) { showError(getString(R.string.role_no_project)); return; }
        progress.setVisibility(View.VISIBLE);
        content.setVisibility(View.GONE);
        error.setVisibility(View.GONE);
        FirestoreRepo.get().loadMyNote(teamId, new RepoCallback<WorkNote>() {
            @Override
            public void onResult(WorkNote note) {
                if (isFinishing() || isDestroyed()) return;
                loaded = true;
                dirty = false;
                items.clear();
                items.addAll(note.normalized().items);
                memos.clear();
                memos.addAll(note.memos);
                render();
                progress.setVisibility(View.GONE);
                content.setVisibility(View.VISIBLE);
            }

            @Override
            public void onError(Exception e) {
                if (isFinishing() || isDestroyed()) return;
                showError(Ui.errorText(WorkNoteActivity.this, e));
            }
        });
    }

    private void showError(String message) {
        progress.setVisibility(View.GONE);
        content.setVisibility(View.GONE);
        error.setVisibility(View.VISIBLE);
        tvError.setText(message);
    }

    private void addItem() {
        String text = etNewItem.getText().toString().trim();
        if (text.isEmpty()) return;
        items.add(new WorkNote.Item(text, false));
        etNewItem.setText("");
        dirty = true;
        render();
    }

    private void render() {
        llItems.removeAllViews();
        int done = 0;
        for (int i = 0; i < items.size(); i++) {
            final WorkNote.Item it = items.get(i);
            if (it.done) done++;
            View row = LayoutInflater.from(this).inflate(R.layout.item_note_check, llItems, false);
            CheckBox cb = row.findViewById(R.id.cbNoteDone);
            EditText et = row.findViewById(R.id.etNoteText);
            et.setText(it.text);
            cb.setChecked(it.done);
            applyDone(et, it.done);
            cb.setOnCheckedChangeListener((b, checked) -> {
                it.done = checked;
                dirty = true;
                applyDone(et, checked);
                updateHeader();
            });
            et.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void afterTextChanged(android.text.Editable s) {
                    String now = s.toString();
                    if (!now.equals(it.text)) { it.text = now; dirty = true; }
                }
            });
            row.findViewById(R.id.btnNoteDelete).setOnClickListener(v -> {
                items.remove(it);
                dirty = true;
                render();
            });
            llItems.addView(row);
        }
        updateHeader();
        renderMemos();
    }

    // ───────────────────────── 메모장 (제목 → 내용) ─────────────────────────

    private void renderMemos() {
        llMemos.removeAllViews();
        if (memos.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.note_memo_empty);
            empty.setTextColor(getColor(R.color.sub));
            llMemos.addView(empty);
            return;
        }
        for (WorkNote.Memo m : memos) {
            View row = LayoutInflater.from(this).inflate(R.layout.item_note_memo, llMemos, false);
            String title = m.title == null || m.title.trim().isEmpty() ? getString(R.string.note_memo_untitled) : m.title.trim();
            ((TextView) row.findViewById(R.id.tvMemoTitle)).setText(title);
            TextView body = row.findViewById(R.id.tvMemoBody);
            String text = m.body == null ? "" : m.body.trim();
            body.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
            body.setText(text);
            row.setOnClickListener(v -> editMemo(m));
            llMemos.addView(row);
        }
    }

    /** 메모를 쓰거나(null) 고친다. 저장하면 바로 서버에도 저장한다 */
    private void editMemo(WorkNote.Memo existing) {
        View form = LayoutInflater.from(this).inflate(R.layout.dialog_note_memo, null);
        EditText etTitle = form.findViewById(R.id.etMemoTitle);
        EditText etBody = form.findViewById(R.id.etMemoBody);
        if (existing != null) {
            etTitle.setText(existing.title);
            etBody.setText(existing.body);
        }
        androidx.appcompat.app.AlertDialog.Builder b = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(existing == null ? R.string.note_memo_new : R.string.note_memo_untitled)
                .setView(form)
                .setPositiveButton(R.string.note_memo_ok, (d, w) -> {
                    String title = etTitle.getText().toString().trim();
                    String body = etBody.getText().toString().trim();
                    if (title.isEmpty() && body.isEmpty()) return;   // 빈 메모는 만들지 않는다
                    if (existing == null) memos.add(0, new WorkNote.Memo(title, body));   // 새 메모를 맨 위에
                    else { existing.title = title; existing.body = body; }
                    dirty = true;
                    renderMemos();
                    save(false);
                })
                .setNegativeButton(R.string.note_memo_cancel, null);
        if (existing != null) {
            b.setNeutralButton(R.string.note_memo_delete, (d, w) -> {
                memos.remove(existing);
                dirty = true;
                renderMemos();
                save(false);
            });
        }
        b.show();
    }

    private void updateHeader() {
        int done = 0;
        for (WorkNote.Item it : items) if (it.done) done++;
        tvCheckHeader.setText(getString(R.string.note_check_header, done, items.size()));
    }

    private static void applyDone(EditText et, boolean done) {
        if (done) et.setPaintFlags(et.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        else et.setPaintFlags(et.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
    }

    private void save(boolean announce) {
        if (!loaded || saving) return;
        saving = true;
        // 글을 지워 빈 줄이 된 항목은 저장하지 않는다
        WorkNote note = new WorkNote();
        note.memo = "";
        note.memos = new ArrayList<>(memos);
        note.items = new ArrayList<>();
        for (WorkNote.Item it : items) {
            if (it.text != null && !it.text.trim().isEmpty()) note.items.add(new WorkNote.Item(it.text.trim(), it.done));
        }
        FirestoreRepo.get().saveMyNote(teamId, note, new RepoCallback<Void>() {
            @Override
            public void onResult(Void data) {
                saving = false;
                dirty = false;
                if (announce && !isFinishing()) Toast.makeText(WorkNoteActivity.this, R.string.note_saved, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(Exception e) {
                saving = false;
                Toast.makeText(WorkNoteActivity.this, Ui.errorText(WorkNoteActivity.this, e), Toast.LENGTH_SHORT).show();
            }
        });
    }
}
