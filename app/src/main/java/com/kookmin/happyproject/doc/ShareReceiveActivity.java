package com.kookmin.happyproject.doc;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.MainActivity;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.auth.LoginActivity;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Slot;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.List;

/**
 * S-12 칸 추천 — 다른 앱에서 [공유] 로 받은 링크를 넣을 칸을 고른다 (F-30 ~ F-37).  담당 : 이슬롬벡
 *
 * 1차는 링크(text/plain)만 받는다. 매니페스트의 intent-filter 도 text/plain 하나뿐이다 (스펙 7.4).
 */
public class ShareReceiveActivity extends AppCompatActivity {

    /**
     * 저장 뒤 MainActivity 에 "문서 탭을 열어 달라" 고 넘기는 값 (F-35).
     * TODO(몸통 박재현) MainActivity 가 이 값을 읽어 nav_doc 을 고르게 해 주세요.
     *  그 전까지는 저장 뒤 홈이 열린다.
     */
    public static final String EXTRA_OPEN_TAB = "openTab";
    public static final String TAB_DOC = "doc";

    private String teamId = "";
    private String sharedText = "";
    private int generation;
    private Team team;

    private View progress, error, content;
    private TextView btnSave, tvSaveError;
    private ShareSlotAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 로그인하지 않았으면 받은 링크는 버리고 로그인으로 보낸다 (E-4)
        if (FirestoreRepo.get().currentUid().isEmpty()) {
            leaveTo(LoginActivity.class);
            return;
        }
        // 지금 보는 프로젝트가 없으면 홈으로 보낸다. 홈이 빈 상태를 보여 준다 (E-5, F-37)
        teamId = CurrentProject.get(this);
        if (teamId.isEmpty()) {
            leaveTo(MainActivity.class);
            return;
        }
        sharedText = readSharedText(getIntent());
        if (sharedText == null) {
            // 파일이 오면 빈 칸이 저장될 수 있어 막는다 (F-36, E-3)
            Toast.makeText(this, R.string.doc_share_link_only, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setContentView(R.layout.activity_share_receive);
        progress = findViewById(R.id.progressShare);
        error = findViewById(R.id.llShareError);
        content = findViewById(R.id.llShareContent);
        btnSave = findViewById(R.id.btnShareSave);
        tvSaveError = findViewById(R.id.tvShareSaveError);
        ((TextView) findViewById(R.id.tvShareLink)).setText(sharedText);

        adapter = new ShareSlotAdapter(this::canPick, getString(R.string.doc_share_unplaced));
        adapter.setOnPickChanged(this::refreshSaveButton);
        RecyclerView rv = findViewById(R.id.rvShareSlots);
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(adapter);

        findViewById(R.id.btnShareClose).setOnClickListener(v -> finish());
        findViewById(R.id.btnShareRetry).setOnClickListener(v -> load());
        btnSave.setOnClickListener(v -> save());
        load();
    }

    @Override
    protected void onDestroy() {
        generation++;   // 화면이 닫힌 뒤에 오는 응답은 버린다
        super.onDestroy();
    }

    /** 글자 공유면 그 글자, 파일이거나 비어 있으면 null */
    private static String readSharedText(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return null;
        if (intent.hasExtra(Intent.EXTRA_STREAM)) return null;
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text == null) return null;
        // 글자 전체를 그대로 쓴다. 주소만 골라내지 않는다 (E-2)
        String s = text.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private void load() {
        int gen = ++generation;
        showState(true, false);
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override public void onResult(Team t) {
                if (!alive(gen)) return;
                team = t;
                FirestoreRepo.get().loadSlots(teamId, new RepoCallback<List<Slot>>() {
                    @Override public void onResult(List<Slot> slots) {
                        if (alive(gen)) render(slots);
                    }
                    @Override public void onError(Exception e) { if (alive(gen)) showState(false, true); }
                });
            }
            @Override public void onError(Exception e) { if (alive(gen)) showState(false, true); }
        });
    }

    private void render(List<Slot> slots) {
        if (slots == null || slots.isEmpty()) {
            // 칸이 없으면 넣을 곳이 없다. 문서 탭과 같은 안내를 띄우고 닫는다 (3.2 빈 상태)
            Toast.makeText(this, R.string.doc_empty_board, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        List<Slot> sorted = SlotSuggest.sorted(slots, team == null ? null : team.phases);
        adapter.setItems(sorted, SlotSuggest.recommend(sharedText, sorted));
        showState(false, false);
    }

    private boolean canPick(Slot slot) {
        if (!SlotFillSheet.isFilled(slot)) return true;
        String me = FirestoreRepo.get().currentUid();
        return me.equals(slot.assigneeUid) || (team != null && me.equals(team.leaderUid));
    }

    private void save() {
        Slot slot = adapter.picked();
        if (slot == null) return;
        // 문서 탭 칸 채우기와 같은 검사 — http(s) 로 시작하지 않으면 저장하지 않는다 (F-34, F-18)
        if (!sharedText.startsWith("http://") && !sharedText.startsWith("https://")) {
            showSaveError(getString(R.string.doc_bad_link));
            return;
        }
        int gen = generation;
        setBusy(true);
        FirestoreRepo.get().saveSlotLink(teamId, slot.slotId, sharedText, new RepoCallback<Void>() {
            @Override public void onResult(Void unused) {
                if (!alive(gen)) return;
                Toast.makeText(ShareReceiveActivity.this, R.string.doc_saved, Toast.LENGTH_SHORT).show();
                // 대화 탭 소식은 saveSlotLink 가 남긴다 (스펙 1.1)
                Intent i = new Intent(ShareReceiveActivity.this, MainActivity.class);
                i.putExtra(EXTRA_OPEN_TAB, TAB_DOC);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
                finish();
            }
            @Override public void onError(Exception e) {
                // 화면을 닫지 않고 다시 누를 수 있게 둔다 (E-9 와 같은 규칙)
                if (!alive(gen)) return;
                setBusy(false);
                showSaveError(Ui.errorText(ShareReceiveActivity.this, e));
            }
        });
    }

    private boolean alive(int gen) {
        return !isFinishing() && !isDestroyed() && gen == generation;
    }

    private void showState(boolean loading, boolean failed) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        error.setVisibility(failed ? View.VISIBLE : View.GONE);
        content.setVisibility(!loading && !failed ? View.VISIBLE : View.GONE);
        btnSave.setVisibility(!loading && !failed ? View.VISIBLE : View.GONE);
    }

    private void refreshSaveButton() {
        boolean ok = adapter.picked() != null;
        btnSave.setEnabled(ok);
        btnSave.setAlpha(ok ? 1f : 0.5f);
        tvSaveError.setVisibility(View.GONE);
    }

    private void setBusy(boolean busy) {
        btnSave.setEnabled(!busy);
        btnSave.setAlpha(busy ? 0.5f : 1f);
        if (busy) tvSaveError.setVisibility(View.GONE);
    }

    private void showSaveError(String text) {
        tvSaveError.setText(text);
        tvSaveError.setVisibility(View.VISIBLE);
    }

    private void leaveTo(Class<?> screen) {
        Intent i = new Intent(this, screen);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }
}
