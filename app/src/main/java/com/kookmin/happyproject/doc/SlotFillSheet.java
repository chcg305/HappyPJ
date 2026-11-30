package com.kookmin.happyproject.doc;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Slot;

/**
 * 칸 채우기 시트 (S-11, v2 목업 3쪽).  담당 : 이슬롬벡
 *
 * 빈 칸 · 미배치 칸 → [링크 붙여넣기] → 입력 → [이 칸에 올리기] (F-15 ~ F-19)
 * 채운 칸 → 저장된 링크와 [열기] [바꾸기] (F-20 ~ F-22)
 * 대화 탭 소식은 saveSlotLink 가 남기므로 여기서 부르지 않는다 (스펙 1.1)
 *
 * 저장 뒤 다시 읽기 · 알림 · 화면이 살아 있는지 확인은 DocFragment 가 한다.
 * 시트는 입력과 시트 안의 오류만 맡는다 — 다른 창(새 단계 등)과 같은 규칙을 한곳에 두려고.
 */
public class SlotFillSheet {

    public interface Listener {
        /** 저장 · 비우기가 끝났다. cleared 면 칸을 비운 것 */
        void onDone(boolean cleared);
        /** 저장이 실패했다. 시트에 띄울 글을 돌려준다 (E-9) */
        String errorText(Exception e);
        /** [열기] — 브라우저로 연다 */
        void onOpen(String url);
        /** 채운 칸을 바꾸고 비울 수 있는 사람인가 — 팀장과 그 칸을 채운 사람. 올린 파일의 [지우기] 도 같다 */
        boolean canChange(Slot slot);
        /** [실험] Dropbox 설정이 있을 때만 true — [내 파일 올리기] 를 보인다 */
        default boolean canUploadFile() { return false; }
        /** [실험] [내 파일 올리기] — 파일 고르기는 화면(Fragment)이 연다 */
        default void onPickFile(Slot slot) { }
        /** [실험] 앱으로 올린 파일의 주소면 true — 시트에 주소를 보이지 않는다 */
        default boolean isUploadedFile(String url) { return false; }
        /** [실험] [지우기] — 확인 창과 지우는 일은 화면(Fragment)이 맡는다 */
        default void onDeleteFile(Slot slot) { }
    }

    private final Context context;
    private final String teamId;
    private final Slot slot;
    private final Listener listener;
    private final BottomSheetDialog dialog;

    private View llInput, llLinkOption;
    private TextView tvError, tvInputNote, btnSave;
    private EditText etLink;

    public SlotFillSheet(Context context, String teamId, Slot slot, Listener listener) {
        this.context = context;
        this.teamId = teamId;
        this.slot = slot;
        this.listener = listener;
        this.dialog = new BottomSheetDialog(context);
        build();
    }

    /** DocFragment 가 onStop 에서 닫을 수 있게 창을 내준다 */
    public BottomSheetDialog dialog() { return dialog; }

    static boolean isFilled(Slot s) {
        // linkUrl 이 빈 문자열이면 빈 칸이다 — 이 모듈의 핵심 판정 (스펙 7.2)
        return s.linkUrl != null && !s.linkUrl.isEmpty();
    }

    /** 업무 없이 폴더에 바로 넣은 파일 칸인가. 이런 칸은 비우면 빈 칸으로 남지 않고 사라진다 (v1.6) */
    static boolean isFileOnly(Slot s) {
        return s.taskId == null || s.taskId.isEmpty();
    }

    private void build() {
        View v = LayoutInflater.from(context).inflate(R.layout.sheet_slot_fill, null, false);
        dialog.setContentView(v);

        // 화면 키보드가 올라오면 [이 칸에 올리기] 를 덮는다. 시트를 다 펴고 키보드 위로 밀어 올려
        // 링크를 붙여 넣은 채로 버튼을 누를 수 있게 한다 (에뮬레이터 화면 키보드에서 확인)
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        ((TextView) v.findViewById(R.id.tvSheetTitle))
                .setText(context.getString(R.string.doc_sheet_title_format, slot.title));

        llLinkOption = v.findViewById(R.id.llLinkOption);
        llInput = v.findViewById(R.id.llInput);
        tvError = v.findViewById(R.id.tvSheetError);
        tvInputNote = v.findViewById(R.id.tvInputNote);
        etLink = v.findViewById(R.id.etLink);
        btnSave = v.findViewById(R.id.btnSave);

        if (isFilled(slot)) {
            // 채운 칸 — 고르기 줄 대신 저장된 링크와 [열기] [바꾸기] (F-20)
            v.findViewById(R.id.tvSheetDesc).setVisibility(View.GONE);
            llLinkOption.setVisibility(View.GONE);
            v.findViewById(R.id.llSaved).setVisibility(View.VISIBLE);
            // 올린 파일의 주소는 로그인 없이 열리는 공개 주소라, 앱 밖으로 새지 않게 화면에 보이지 않는다
            boolean uploaded = listener.isUploadedFile(slot.linkUrl);
            TextView tvSavedLink = v.findViewById(R.id.tvSavedLink);
            if (uploaded) {
                ((TextView) v.findViewById(R.id.tvSavedLabel)).setText(R.string.doc_sheet_saved_file);
                tvSavedLink.setText(R.string.doc_sheet_saved_file_sub);
            } else {
                tvSavedLink.setText(slot.linkUrl);
            }
            v.findViewById(R.id.btnOpen).setOnClickListener(x -> listener.onOpen(slot.linkUrl));
            View btnChange = v.findViewById(R.id.btnChange);
            // 남이 올린 제출물을 다른 팀원이 실수로 바꾸거나 비우지 않게 한다.
            // Dropbox 에는 팀 계정 하나로 올려서 누가 올렸는지 모르므로, 올린 파일도 이 판단은 앱에서 한다
            boolean canManage = listener.canChange(slot);
            if (uploaded) {
                View btnDelete = v.findViewById(R.id.btnDelete);
                btnChange.setVisibility(canManage ? View.VISIBLE : View.GONE);
                btnDelete.setVisibility(canManage ? View.VISIBLE : View.GONE);
                // 파일 고르기 화면으로 가면 Fragment 의 onStop 이 시트를 닫으므로 먼저 닫고 넘긴다
                btnChange.setOnClickListener(x -> {
                    dialog.dismiss();
                    listener.onPickFile(slot);
                });
                btnDelete.setOnClickListener(x -> {
                    dialog.dismiss();
                    listener.onDeleteFile(slot);
                });
            } else {
                btnChange.setVisibility(canManage ? View.VISIBLE : View.GONE);
                btnChange.setOnClickListener(x -> {
                    // 지금 링크를 넣어 둔 채로 연다. 다 지우고 올리면 칸을 비운다 (F-21, F-22)
                    if (isFileOnly(slot)) tvInputNote.setText(R.string.doc_sheet_delete_note);
                    tvInputNote.setVisibility(View.VISIBLE);
                    openInput(slot.linkUrl);
                });
            }
        } else {
            llLinkOption.setOnClickListener(x -> openInput(""));
            if (listener.canUploadFile()) {
                View llFile = v.findViewById(R.id.llFileOption);
                llFile.setVisibility(View.VISIBLE);
                // 파일 고르기 화면으로 가면 Fragment 의 onStop 이 시트를 닫으므로 먼저 닫고 넘긴다
                llFile.setOnClickListener(x -> {
                    dialog.dismiss();
                    listener.onPickFile(slot);
                });
            }
        }
        btnSave.setOnClickListener(x -> submit());
        // 키보드의 ✓(완료) 로도 올린다 — 키보드를 닫지 않고 바로 저장할 수 있게
        etLink.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            submit();
            return true;
        });
    }

    private void openInput(String prefill) {
        llInput.setVisibility(View.VISIBLE);
        etLink.setText(prefill);
        etLink.setSelection(etLink.getText().length());
        etLink.requestFocus();
    }

    private void submit() {
        String typed = etLink.getText().toString().trim();
        boolean clear = typed.isEmpty() && isFilled(slot);

        // F-18: 웹 주소(http · https + 호스트, 공백 없음)만 저장한다. [열기] 와 서버 규칙이 같은 기준이라
        // 여기서 앞부분만 보면 "https://" 처럼 저장은 되는데 열리지 않거나 서버가 권한 오류로 거절하는 칸이 생겼다 (S4 통합 점검)
        String link = clear ? "" : SharedLink.validated(typed);
        if (link == null) {
            showError(context.getString(R.string.doc_bad_link));
            return;
        }
        // 두 번 눌러 두 번 저장되지 않게 막는다
        setBusy(true);
        RepoCallback<Void> cb = new RepoCallback<Void>() {
            @Override public void onResult(Void unused) {
                if (dialog.isShowing()) dialog.dismiss();
                listener.onDone(clear);
            }
            @Override public void onError(Exception e) {
                // 칸은 그대로, 시트도 열어 둔 채 다시 쓸 수 있게 한다 (E-9)
                if (!dialog.isShowing()) return;
                setBusy(false);
                showError(listener.errorText(e));
            }
        };
        if (clear && isFileOnly(slot)) FirestoreRepo.get().deleteFileSlot(teamId, slot.slotId, cb);
        else if (clear) FirestoreRepo.get().clearSlotLink(teamId, slot.slotId, cb);
        else FirestoreRepo.get().saveSlotLink(teamId, slot.slotId, link, cb);
    }

    private void setBusy(boolean busy) {
        btnSave.setEnabled(!busy);
        btnSave.setAlpha(busy ? 0.5f : 1f);
        if (busy) tvError.setVisibility(View.GONE);
    }

    private void showError(String text) {
        tvError.setText(text);
        tvError.setVisibility(View.VISIBLE);
    }
}
