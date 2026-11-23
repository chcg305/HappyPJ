package com.kookmin.happyproject.role;

import android.os.Bundle;
import android.content.SharedPreferences;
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

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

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
    private EditText etDraftTitle, etDraftBody;
    private WorkNote.Memo editingMemo;
    private androidx.appcompat.app.AlertDialog memoDialog;

    // 화면에 그린 줄(체크 · 글). 저장할 때 여기서 읽는다
    private final List<WorkNote.Item> items = new ArrayList<>();
    private final List<WorkNote.Memo> memos = new ArrayList<>();
    private boolean loaded;     // 읽기 전에 빈 노트로 덮어쓰지 않게
    private boolean saving;
    private long revision;
    private long savedRevision;
    private boolean announceSave;
    private boolean paused;
    private String ownerUid;
    private SharedPreferences drafts;
    private String draftKey;
    private final String draftSession = java.util.UUID.randomUUID().toString();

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
        ownerUid = FirestoreRepo.get().currentUid();
        drafts = getSharedPreferences("work_note_drafts", MODE_PRIVATE);
        // 계정이나 프로젝트가 달라지면 다른 사람의 초안을 읽지 않는다.
        draftKey = ownerUid.length() + ":" + ownerUid + ":" + teamId;
        etNewItem.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (loaded) changed();
            }
        });
        load();
    }

    /** 화면을 떠날 때 바뀐 것이 있으면 저장한다. 읽기에 실패했으면 빈 노트로 덮어쓰지 않는다 */
    @Override
    protected void onPause() {
        paused = true;
        // 서버 응답을 기다리지 않고 나가도 초안은 기기에 기록을 마친다.
        if (loaded && (dirty() || etNewItem.length() > 0 || etDraftTitle != null)) {
            persistDraft(true);
            save(false);
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        boolean returning = paused;
        paused = false;
        if (returning && loaded && dirty()) save(false);
    }

    @Override protected void onDestroy() {
        // 입력창 내용은 onPause에서 기록했다. 화면을 없애며 초안까지 지우지 않는다.
        if (memoDialog != null) memoDialog.dismiss();
        super.onDestroy();
    }

    private boolean alive() {
        return !isFinishing() && !isDestroyed() && ownerUid.equals(FirestoreRepo.get().currentUid());
    }

    private boolean dirty() { return revision != savedRevision; }

    private void changed() {
        revision++;
        persistDraft(false);
    }

    private void load() {
        if (teamId.isEmpty()) { showError(getString(R.string.role_no_project)); return; }
        // 미전송 초안은 서버의 옛 내용보다 먼저 복구한다. 읽기 실패도 초안을 지우지 않는다.
        if (restoreDraft()) return;
        progress.setVisibility(View.VISIBLE);
        content.setVisibility(View.GONE);
        error.setVisibility(View.GONE);
        FirestoreRepo.get().loadMyNote(teamId, new RepoCallback<WorkNote>() {
            @Override
            public void onResult(WorkNote note) {
                if (!alive()) return;
                WorkNote safe = (note == null ? new WorkNote() : note).normalized();
                loaded = true;
                revision = savedRevision = 0;
                items.clear();
                for (WorkNote.Item item : safe.items) items.add(new WorkNote.Item(item.text, item.done));
                memos.clear();
                for (WorkNote.Memo memo : safe.memos) memos.add(new WorkNote.Memo(memo.title, memo.body));
                render();
                progress.setVisibility(View.GONE);
                content.setVisibility(View.VISIBLE);
            }

            @Override
            public void onError(Exception e) {
                if (!alive()) return;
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
        changed();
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
                changed();
                applyDone(et, checked);
                updateHeader();
            });
            et.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void afterTextChanged(android.text.Editable s) {
                    String now = s.toString();
                    if (!now.equals(it.text)) { it.text = now; changed(); }
                }
            });
            row.findViewById(R.id.btnNoteDelete).setOnClickListener(v -> {
                items.remove(it);
                changed();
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
        editingMemo = existing;
        etDraftTitle = etTitle;
        etDraftBody = etBody;
        android.text.TextWatcher watcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) { changed(); }
        };
        etTitle.addTextChangedListener(watcher);
        etBody.addTextChangedListener(watcher);
        androidx.appcompat.app.AlertDialog.Builder b = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(existing == null ? R.string.note_memo_new : R.string.note_memo_untitled)
                .setView(form)
                .setPositiveButton(R.string.note_memo_ok, (d, w) -> {
                    String title = etTitle.getText().toString().trim();
                    String body = etBody.getText().toString().trim();
                    clearMemoEditor();
                    if (title.isEmpty() && body.isEmpty()) { changed(); return; }   // 빈 메모는 만들지 않는다
                    if (existing == null) memos.add(0, new WorkNote.Memo(title, body));   // 새 메모를 맨 위에
                    else { existing.title = title; existing.body = body; }
                    changed();
                    renderMemos();
                    save(false);
                })
                .setNegativeButton(R.string.note_memo_cancel, (d, w) -> discardMemoEditor());
        if (existing != null) {
            b.setNeutralButton(R.string.note_memo_delete, (d, w) -> {
                memos.remove(existing);
                clearMemoEditor();
                changed();
                renderMemos();
                save(false);
            });
        }
        memoDialog = b.create();
        memoDialog.setOnCancelListener(d -> discardMemoEditor());
        memoDialog.setOnDismissListener(d -> { clearMemoEditor(); memoDialog = null; });
        memoDialog.show();
    }

    private void clearMemoEditor() {
        etDraftTitle = null;
        etDraftBody = null;
        editingMemo = null;
    }

    private void discardMemoEditor() {
        clearMemoEditor();
        changed();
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

    private WorkNote snapshot(boolean trim) {
        WorkNote note = new WorkNote();
        note.memo = "";
        note.memos = new ArrayList<>();
        // 저장 중 편집해도 전송 중인 메모 객체가 바뀌지 않도록 깊은 복사한다.
        for (WorkNote.Memo memo : memos) note.memos.add(new WorkNote.Memo(memo.title, memo.body));
        note.items = new ArrayList<>();
        for (WorkNote.Item item : items) {
            String text = item.text == null ? "" : item.text;
            if (!trim || !text.trim().isEmpty()) note.items.add(new WorkNote.Item(trim ? text.trim() : text, item.done));
        }
        return note;
    }

    private String draftToken() { return draftSession + ":" + revision; }

    private void persistDraft(boolean durable) {
        if (!loaded || ownerUid.isEmpty() || teamId.isEmpty()) return;
        try {
            WorkNote note = snapshot(false);
            JSONObject json = new JSONObject().put("token", draftToken())
                    .put("newItem", etNewItem.getText().toString());
            if (etDraftTitle != null) {
                // 메모창에서 아직 [저장]을 누르지 않은 글은 서버 노트에 섞지 않고 초안에만 둔다.
                json.put("editor", new JSONObject().put("index", memos.indexOf(editingMemo))
                        .put("title", etDraftTitle.getText().toString())
                        .put("body", etDraftBody.getText().toString()));
            }
            JSONArray checks = new JSONArray(), notes = new JSONArray();
            for (WorkNote.Item item : note.items)
                checks.put(new JSONObject().put("text", item.text).put("done", item.done));
            for (WorkNote.Memo memo : note.memos)
                notes.put(new JSONObject().put("title", memo.title).put("body", memo.body));
            json.put("items", checks).put("memos", notes);
            SharedPreferences.Editor edit = drafts.edit().putString(draftKey, json.toString());
            if (durable) {
                if (!edit.commit()) Toast.makeText(getApplicationContext(), R.string.note_draft_failed, Toast.LENGTH_LONG).show();
            } else edit.apply();
        } catch (JSONException e) {
            Toast.makeText(getApplicationContext(), R.string.note_draft_failed, Toast.LENGTH_LONG).show();
        }
    }

    private boolean restoreDraft() {
        String raw = drafts.getString(draftKey, null);
        if (raw == null) return false;
        try {
            JSONObject json = new JSONObject(raw);
            List<WorkNote.Item> checks = new ArrayList<>();
            List<WorkNote.Memo> notes = new ArrayList<>();
            JSONArray a = json.getJSONArray("items"), b = json.getJSONArray("memos");
            for (int i = 0; i < a.length(); i++) {
                JSONObject item = a.getJSONObject(i);
                checks.add(new WorkNote.Item(item.optString("text"), item.optBoolean("done")));
            }
            for (int i = 0; i < b.length(); i++) {
                JSONObject memo = b.getJSONObject(i);
                notes.add(new WorkNote.Memo(memo.optString("title"), memo.optString("body")));
            }
            items.clear(); items.addAll(checks);
            memos.clear(); memos.addAll(notes);
            etNewItem.setText(json.optString("newItem"));
            loaded = true;
            revision = 1; savedRevision = 0;
            render();
            progress.setVisibility(View.GONE);
            error.setVisibility(View.GONE);
            content.setVisibility(View.VISIBLE);
            JSONObject editor = json.optJSONObject("editor");
            if (editor != null) {
                int index = editor.optInt("index", -1);
                editMemo(index >= 0 && index < memos.size() ? memos.get(index) : null);
                etDraftTitle.setText(editor.optString("title"));
                etDraftBody.setText(editor.optString("body"));
            }
            // 앞 화면의 저장 콜백이 새 화면에서 복구한 초안을 지우지 못하도록 소유 표식을 바꾼다.
            persistDraft(false);
            Toast.makeText(this, R.string.note_draft_restored, Toast.LENGTH_LONG).show();
        } catch (JSONException e) {
            showError(getString(R.string.note_draft_read_failed));
        }
        return true;
    }

    private void clearSavedDraft(String token) {
        try {
            String raw = drafts.getString(draftKey, null);
            if (raw == null) return;
            JSONObject json = new JSONObject(raw);
            if (token.equals(json.optString("token")) && json.optString("newItem").isEmpty() && !json.has("editor"))
                drafts.edit().remove(draftKey).apply();
        } catch (JSONException ignored) {
            // 손상되었더라도 복구할 여지가 있는 초안을 성공 콜백에서 지우지 않는다.
        }
    }

    private void save(boolean announce) {
        if (!loaded || !ownerUid.equals(FirestoreRepo.get().currentUid())) return;
        announceSave |= announce;
        if (saving) return;
        if (!dirty()) {
            if (announceSave && alive()) announceSaved();
            announceSave = false;
            return;
        }
        persistDraft(false);
        final long savingRevision = revision;
        final String token = draftToken();
        WorkNote note = snapshot(true);
        saving = true;
        FirestoreRepo.get().saveMyNote(teamId, note, new RepoCallback<Void>() {
            @Override public void onResult(Void data) {
                saving = false;
                savedRevision = savingRevision;
                clearSavedDraft(token);
                if (!alive()) return;
                if (dirty()) {
                    // A를 저장하는 동안 B를 썼다면 B도 이어서 보낸다. 떠났다면 초안으로 복구한다.
                    if (!paused) save(false);
                    return;
                }
                if (announceSave && !paused) announceSaved();
                announceSave = false;
            }

            @Override public void onError(Exception e) {
                saving = false;
                announceSave = false;
                // 저장 실패 후에도 dirty와 초안을 유지한다. 닫힌 화면의 뷰는 만지지 않는다.
                if (ownerUid.equals(FirestoreRepo.get().currentUid()))
                    Toast.makeText(getApplicationContext(), R.string.note_save_failed, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void announceSaved() {
        Toast.makeText(this, etNewItem.length() > 0 || etDraftTitle != null
                ? R.string.note_saved_with_draft : R.string.note_saved, Toast.LENGTH_SHORT).show();
    }
}
