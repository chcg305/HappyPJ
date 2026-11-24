package com.kookmin.happyproject.doc;

import android.content.Intent;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.MainActivity;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.auth.AccountEntry;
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

    /** 저장 뒤 MainActivity 에 문서 탭을 열도록 넘기는 값 (F-35). */
    public static final String EXTRA_OPEN_TAB = "openTab";
    public static final String TAB_DOC = "doc";

    private String teamId = "";
    private String sharedText = "";
    private int generation;
    private Team team;
    private final AccountEntry accountEntry = new AccountEntry(this);

    private View progress, error, content;
    private TextView btnSave, tvSaveError;
    private ShareSlotAdapter adapter;

    @Override protected void onStart() {
        super.onStart();
        // 밖에서 들어오는 입구라 항상 확인을 기다린다 (false)
        accountEntry.check(false, teams -> {
            if (adapter == null) openShare();
            else load();
        });
    }

    @Override protected void onStop() {
        generation++;
        accountEntry.stop();
        super.onStop();
    }

    private void openShare() {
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
        // 계정 확인이 끝난 뒤에야 화면을 붙이므로, 창이 처음 그려질 때 나눠 준 시스템 바 여백을 이 화면은 받지 못한다.
        // 다시 요청하지 않으면 제목과 [닫기]가 상태 표시줄 밑에, [여기에 넣기]가 아래 막대 밑에 겹친다 (11/24 화면 확인)
        getWindow().getDecorView().requestApplyInsets();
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

    /** 다른 앱의 extras는 타입이나 직렬화 상태가 틀릴 수 있어 검증 실패로 처리한다. */
    private static String readSharedText(Intent intent) {
        try {
            if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())
                    || !"text/plain".equalsIgnoreCase(intent.getType())
                    || intent.hasExtra(Intent.EXTRA_STREAM)) return null;
            CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (text == null || text.length() > SharedLink.MAX_LENGTH) return null;
            return SharedLink.validated(text.toString());
        } catch (RuntimeException e) {
            return null;
        }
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
        if (SharedLink.validated(sharedText) == null) {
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
                i.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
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
