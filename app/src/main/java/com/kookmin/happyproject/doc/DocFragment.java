package com.kookmin.happyproject.doc;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Slot;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 문서 탭 — S-11 단계별 제출판.  담당 : 이슬롬벡
 *
 * 뼈대(11/2): 미배치 줄 · 단계별 칸 3열 · 칸 채우기(링크) · 채운 칸 열기/바꾸기/비우기 · 미배치 칸을 단계로 옮기기 · 새 단계.
 * 11/3: 칸 채우기를 목업 3쪽 시트(SlotFillSheet)로, 빈 단계 접기 · 펴기(F-12 · F-13).
 * 11/16: 끌어서 폴더에 넣기(F-10 · F-11, SlotDragHelper). 길게 눌러 폴더 고르기는 그대로 둔다.
 * TODO(문서 담당) S-12 공유로 받기(ShareReceiveActivity, 매니페스트는 박재현)
 */
public class DocFragment extends Fragment {

    private int generation;
    // AlertDialog(새 단계 · 단계 고르기)와 칸 채우기 시트를 같은 자리에 둔다 — onStop 에서 무엇이든 닫으려고
    private Dialog activeDialog;
    // 사용자가 편 빈 단계. 화면을 나가면 잊는다 (F-13)
    private final java.util.Set<String> expanded = new java.util.HashSet<>();
    private String teamId;
    private Team team;
    private final Map<String, Task> tasks = new HashMap<>();
    private final Map<String, Member> members = new HashMap<>();
    private List<Slot> slots = new ArrayList<>();

    private TextView tvProjectName, tvFill, tvError;
    private ProgressBar pbFill, progress;
    private View llError, btnRetry;
    private RecyclerView rvBoard;
    private SlotBoardAdapter adapter;
    private SlotDragHelper dragHelper;

    // [실험] Dropbox 파일 올리기. 설정이 없으면 null 이고 [내 파일 올리기] 가 안 보인다
    /** false 면 [내 파일 올리기] 가 안 보이고 링크 붙여넣기만 된다 */
    private static final boolean UPLOAD_ENABLED = false;
    private DropboxUploader uploader;
    // 파일 고르기 화면에 다녀오는 동안 어느 칸에 넣을지 기억한다
    private Slot pendingUploadSlot;
    // 고르기 결과를 받는 창구는 화면이 시작되기 전에 등록해야 한다 (Fragment 규칙)
    private final ActivityResultLauncher<String[]> pickFile =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onFilePicked);
    private String pendingDownloadUrl;
    // 저장소 권한도 매니페스트 수정도 필요 없는 시스템 저장 창을 쓴다
    private final ActivityResultLauncher<String> saveFile = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"), this::onSaveTargetPicked);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_doc, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);
        teamId = CurrentProject.get(requireContext());
        // 파일 시스템은 "드롭박스 링크를 폴더에 정리하는 메모장"으로 간다 (11/16 박재현 결정).
        // 앱이 Dropbox API 로 직접 올리면 키가 APK 에 들어가고 10MB 제한이 있어서 끈다.
        // 코드는 남겨 두었으니 다시 켜려면 UPLOAD_ENABLED 를 true 로 하고 dropbox_config.xml 을 둔다
        uploader = UPLOAD_ENABLED ? DropboxUploader.fromResources(requireContext()) : null;

        tvProjectName = v.findViewById(R.id.tvProjectName);
        tvFill = v.findViewById(R.id.tvFill);
        pbFill = v.findViewById(R.id.pbFill);
        progress = v.findViewById(R.id.progressDoc);
        llError = v.findViewById(R.id.llErrorDoc);
        tvError = v.findViewById(R.id.tvErrorDoc);
        btnRetry = v.findViewById(R.id.btnRetryDoc);
        rvBoard = v.findViewById(R.id.rvBoard);

        adapter = new SlotBoardAdapter(new SlotBoardAdapter.Listener() {
            @Override public void onSlot(Slot s) { openSlot(s); }
            // 손을 떼면 폴더 고르기, 누른 채 움직이면 끌기 — 어느 쪽인지는 SlotDragHelper 가 가른다
            @Override public void onSlotLong(Slot s, View cell) { dragHelper.onLongPress(cell, s); }
            @Override public void onNewPhase() { askNewPhase(null); }
            @Override public void onTogglePhase(String phase) { togglePhase(phase); }
            @Override public void onAddFile(String phase) { askAddFile(phase); }
            @Override public void onFolderMenu(View anchor, String phase) { showFolderMenu(anchor, phase); }
        });
        GridLayoutManager glm = new GridLayoutManager(getContext(), 3);
        glm.setSpanSizeLookup(adapter.spanLookup());
        rvBoard.setLayoutManager(glm);
        rvBoard.setAdapter(adapter);
        dragHelper = new SlotDragHelper(rvBoard, adapter, new SlotDragHelper.Host() {
            @Override public void onPickFolder(Slot s) { if (isAdded() && team != null) askPhaseToPlace(s); }
            @Override public void onDropToFolder(Slot s, String phase) { if (isAdded()) moveToPhase(s, phase); }
        });

        btnRetry.setOnClickListener(x -> loadAll());
    }

    @Override public void onStart() {
        super.onStart();
        teamId = CurrentProject.get(requireContext());
        loadAll();
    }

    @Override public void onStop() {
        // 사라진 제출판과 입력 창에 늦은 응답이 반영되지 않게 한다 (F-01, F-19).
        generation++;
        // 끄는 중에 화면이 사라지면 끌기를 취소하고 아무것도 저장하지 않는다 (E-16)
        if (dragHelper != null) dragHelper.cancel();
        if (activeDialog != null) activeDialog.dismiss();
        activeDialog = null;
        super.onStop();
    }

    private boolean alive(int gen) {
        return isAdded() && getView() != null && gen == generation;
    }

    @Override public void onDestroyView() {
        expanded.clear();
        super.onDestroyView();
    }

    private void showDialog(Dialog dialog) {
        activeDialog = dialog;
        dialog.show();
    }

    /** F-01: 팀 · 칸 · 업무 · 팀원을 다 읽은 뒤에 한 번 그린다 */
    private void loadAll() {
        final int gen = ++generation;
        // 가입만 하고 아직 프로젝트가 없으면 팀 ID 가 비어 있다. 그대로 저장소를 부르면 실제 서버 연결에서는
        // 경로를 만들다 예외가 나 앱이 꺼졌다(11/24 화면 확인). 다른 탭처럼 안내만 보여 준다
        if (teamId == null || teamId.isEmpty()) { showNoProject(); return; }
        showLoading();
        FirestoreRepo repo = FirestoreRepo.get();
        repo.loadTeam(teamId, new RepoCallback<Team>() {
            @Override public void onResult(Team t) {
                if (!alive(gen)) return;
                team = t;
                repo.loadSlots(teamId, new RepoCallback<List<Slot>>() {
                    @Override public void onResult(List<Slot> s) {
                        if (!alive(gen)) return;
                        slots = s;
                        repo.loadTasks(teamId, new RepoCallback<List<Task>>() {
                            @Override public void onResult(List<Task> ts) {
                                if (!alive(gen)) return;
                                tasks.clear();
                                for (Task k : ts) tasks.put(k.taskId, k);
                                repo.loadMembers(teamId, new RepoCallback<List<Member>>() {
                                    @Override public void onResult(List<Member> ms) {
                                        if (!alive(gen)) return;
                                        members.clear();
                                        for (Member m : ms) members.put(m.uid, m);
                                        render();
                                    }
                                    @Override public void onError(Exception e) { if (alive(gen)) showError(); }
                                });
                            }
                            @Override public void onError(Exception e) { if (alive(gen)) showError(); }
                        });
                    }
                    @Override public void onError(Exception e) { if (alive(gen)) showError(); }
                });
            }
            @Override public void onError(Exception e) { if (alive(gen)) showError(); }
        });
    }

    /** F-02 · F-03 · F-08 · F-09: 미배치 줄(있을 때만) → 단계 순서대로 라벨과 칸 → 새 단계 버튼 */
    private void render() {
        tvProjectName.setText(team.name);

        int filled = 0;
        for (Slot s : slots) if (s.linkUrl != null && !s.linkUrl.isEmpty()) filled++;
        tvFill.setText(getString(R.string.doc_fill_format, slots.size(), filled));
        pbFill.setProgress(slots.isEmpty() ? 0 : filled * 100 / slots.size());

        List<SlotBoardAdapter.Item> items = new ArrayList<>();
        // 빈 판에서도 업무를 만들면 칸이 생긴다는 다음 행동을 안내한다 (F-01, 스펙 3.2).
        if (slots.isEmpty()) items.add(SlotBoardAdapter.Item.label(getString(R.string.doc_empty_board)));
        List<Slot> unplaced = inPhase("");
        if (!unplaced.isEmpty()) {
            items.add(SlotBoardAdapter.Item.label(getString(R.string.doc_unplaced_format, unplaced.size())));
            for (Slot s : unplaced) items.add(SlotBoardAdapter.Item.slot(s));
        }
        List<String> phases = team.phases == null ? new ArrayList<>() : team.phases;
        // 단계 목록이 비어도 저장된 칸이 사라지지 않게 조회 순서로 복구한다 (F-02, E-13).
        if (phases.isEmpty()) {
            java.util.Set<String> stored = new java.util.LinkedHashSet<>();
            for (Slot slot : slots) if (slot.phase != null && !slot.phase.isEmpty()) stored.add(slot.phase);
            phases = new ArrayList<>(stored);
        }
        for (String p : phases) {
            List<Slot> list = inPhase(p);
            int filledInPhase = 0;
            for (Slot s : list) if (SlotFillSheet.isFilled(s)) filledInPhase++;
            // F-12: 채운 칸이 0인 단계(칸이 0개인 단계 포함)는 한 줄로 접는다.
            // F-13: 누르면 펴고, 펴 둔 단계는 라벨을 눌러 다시 접는다. 채운 칸이 있는 단계는 접지 않는다
            if (filledInPhase == 0 && !expanded.contains(p)) {
                items.add(SlotBoardAdapter.Item.folded(
                        getString(R.string.doc_phase_folded_format, p, list.size()), p));
                continue;
            }
            items.add(filledInPhase == 0
                    ? SlotBoardAdapter.Item.toggleLabel(getString(R.string.doc_phase_open_format, p), p)
                    : SlotBoardAdapter.Item.folder(p));
            for (Slot s : list) items.add(SlotBoardAdapter.Item.slot(s));
            // 펴 둔 폴더 맨 끝에서 바로 파일 링크를 넣는다 (v1.6)
            items.add(SlotBoardAdapter.Item.addFile(p));
        }
        items.add(SlotBoardAdapter.Item.newPhase(getString(R.string.doc_plus)));

        dragHelper.onItemsChanged();
        adapter.setFolderMenu(isLeader());
        adapter.setItems(items, tasks, members);
        showContent();
    }

    private List<Slot> inPhase(String phase) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : slots) {
            String p = s.phase == null ? "" : s.phase;
            if (p.equals(phase)) out.add(s);
        }
        Collections.sort(out, (a, b) -> Integer.compare(a.order, b.order));
        return out;
    }

    /** F-15 · F-20: 빈 칸 · 미배치 칸 · 채운 칸 모두 칸 채우기 시트. 무엇을 보일지는 시트가 칸 상태로 정한다 */
    private void openSlot(Slot s) {
        final int gen = generation;
        SlotFillSheet sheet = new SlotFillSheet(requireContext(), teamId, s, new SlotFillSheet.Listener() {
            @Override public void onDone(boolean cleared) {
                // F-19: 저장이 끝나면 제출판을 다시 읽어 그린다. 화면이 이미 없으면 하지 않는다
                if (!alive(gen)) return;
                toast(getString(!cleared ? R.string.doc_saved
                        : SlotFillSheet.isFileOnly(s) ? R.string.doc_file_deleted : R.string.doc_cleared));
                loadAll();
            }
            @Override public String errorText(Exception e) { return Ui.errorText(requireContext(), e); }
            @Override public void onOpen(String url) { openFile(s.title, url); }
            @Override public boolean canChange(Slot slot) { return mayChange(slot); }
            @Override public boolean canUploadFile() { return uploader != null; }
            @Override public boolean isUploadedFile(String url) { return uploader != null && uploader.isUploaded(url); }
            @Override public void onDeleteFile(Slot slot) { askDeleteFile(slot); }
            @Override public void onPickFile(Slot slot) {
                pendingUploadSlot = slot;
                pickFile.launch(new String[]{"*/*"});
            }
        });
        showDialog(sheet.dialog());
    }

    private boolean isLeader() {
        String me = FirestoreRepo.get().currentUid();
        return me != null && !me.isEmpty() && team != null && me.equals(team.leaderUid);
    }

    /** 팀장과 그 칸을 채운 사람. 채운 사람은 saveSlotLink 가 Slot.assigneeUid 에 남긴다. 링크와 올린 파일 모두 이 규칙 */
    private boolean mayChange(Slot s) {
        String me = FirestoreRepo.get().currentUid();
        if (me == null || me.isEmpty()) return false;
        return me.equals(s.assigneeUid) || (team != null && me.equals(team.leaderUid));
    }

    /** [실험] 고른 파일을 Dropbox 에 올리고, 공유 링크를 기존 saveSlotLink 로 칸에 넣는다 */
    private void onFilePicked(@Nullable Uri uri) {
        Slot slot = pendingUploadSlot;
        pendingUploadSlot = null;
        if (uri == null || slot == null || uploader == null || getContext() == null) return;
        final String team = teamId;
        // [바꾸기] 로 온 경우 새 파일이 칸에 들어간 뒤에 옛 파일을 지운다
        final String oldUrl = slot.linkUrl;
        final DropboxUploader up = uploader;
        toast(getString(R.string.doc_uploading));
        uploader.upload(requireContext(), uri, team, slot.slotId, new DropboxUploader.Callback() {
            @Override public void onUploaded(String sharedUrl) {
                // 화면이 사라져도 칸에는 넣는다 — 이미 올린 파일이 어느 칸에도 안 붙는 일을 막으려고
                FirestoreRepo.get().saveSlotLink(team, slot.slotId, sharedUrl, new RepoCallback<Void>() {
                    @Override public void onResult(Void unused) {
                        up.delete(oldUrl);
                        if (!isAdded() || getView() == null) return;
                        toast(getString(R.string.doc_saved));
                        loadAll();
                    }
                    @Override public void onError(Exception e) {
                        if (isAdded()) toast(Ui.errorText(requireContext(), e));
                    }
                });
            }
            @Override public void onFailed(String reason) {
                android.util.Log.w("DocUpload", "upload failed: " + reason);
                if (!isAdded()) return;
                toast(getString("too_big".equals(reason)
                        ? R.string.doc_upload_too_big : R.string.doc_upload_fail));
            }
        });
    }

    /** F-13: 접힌 줄을 누르면 펴고, 펴 둔 단계의 라벨을 누르면 다시 접는다. 다시 읽지 않고 그리기만 한다 */
    private void togglePhase(String phase) {
        if (!expanded.remove(phase)) expanded.add(phase);
        if (team != null) render();
    }

    /** 길게 눌러 손을 떼면 뜨는 폴더 고르기. 끌기(F-10)를 쓰기 어려운 사용자도 이 길로 옮긴다 */
    private void askPhaseToPlace(Slot s) {
        // 지금 있는 폴더는 빼고, 옮기면서 바로 새 폴더를 만들 수 있게 맨 끝에 한 줄 더한다
        List<String> phases = new ArrayList<>();
        if (team.phases != null) phases.addAll(team.phases);
        phases.remove(s.phase);
        String newFolder = getString(R.string.doc_place_new);
        phases.add(newFolder);
        String[] names = phases.toArray(new String[0]);
        showDialog(new AlertDialog.Builder(requireContext())
                .setTitle(R.string.doc_place_title)
                .setItems(names, (d, which) -> {
                    if (which == names.length - 1) { askNewPhase(s); return; }
                    moveToPhase(s, names[which]);
                })
                .create());
    }

    /**
     * 폴더 고르기와 끌어 놓기가 같이 쓰는 저장 — 그 폴더 맨 뒤로 (F-11 의 order 규칙).
     * 화면의 칸은 다시 읽을 때까지 제자리에 있으므로, 실패하면 오류 안내만 뜨고 칸은 그대로다 (E-10)
     */
    private void moveToPhase(Slot s, String phase) {
        int order = 0;
        for (Slot x : inPhase(phase)) order = Math.max(order, x.order + 1);
        FirestoreRepo.get().placeSlot(teamId, s.slotId, phase, order, reloadAfter(R.string.doc_moved));
    }

    /** 폴더에 파일 넣기 — 이름과 드롭박스 공유 링크를 받아 채운 칸을 하나 만든다 (v1.6) */
    private void askAddFile(String phase) {
        android.widget.LinearLayout box = new android.widget.LinearLayout(requireContext());
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Ui.dp(requireContext(), 20);
        box.setPadding(pad, Ui.dp(requireContext(), 8), pad, 0);
        EditText etName = new EditText(requireContext());
        etName.setHint(R.string.doc_add_file_name_hint);
        etName.setInputType(InputType.TYPE_CLASS_TEXT);
        etName.setTextAppearance(R.style.Text_Body);
        // 서버 규칙이 칸 제목을 100자까지만 받는다. 넘기면 이유를 알 수 없는 권한 오류가 뜬다
        etName.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        EditText etLink = new EditText(requireContext());
        etLink.setHint(R.string.doc_add_file_link_hint);
        etLink.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        etLink.setTextAppearance(R.style.Text_Body);
        TextView note = new TextView(requireContext());
        note.setText(R.string.doc_add_file_note);
        note.setTextAppearance(R.style.Text_Label);
        box.addView(etName);
        box.addView(etLink);
        box.addView(note);
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.doc_add_file_title_format, phase))
                .setView(box)
                .setPositiveButton(R.string.doc_add_file_btn, null)
                .setNegativeButton(R.string.doc_btn_cancel, null)
                .create();
        showDialog(dialog);
        // 빈 이름 · 틀린 주소 · 저장 실패일 때 입력을 잃지 않게 창을 닫지 않는다
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            // 칸 채우기 시트 · [열기] 와 같은 주소 기준 (F-18)
            String link = SharedLink.validated(etLink.getText().toString().trim());
            if (name.isEmpty()) { toast(getString(R.string.doc_need_file_name)); return; }
            if (link == null) {
                toast(getString(R.string.doc_bad_link));
                return;
            }
            int order = 0;
            for (Slot x : inPhase(phase)) order = Math.max(order, x.order + 1);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            // 방금 넣은 파일이 보이도록 그 폴더를 펴 둔다
            expanded.add(phase);
            FirestoreRepo.get().addFileLink(teamId, phase, name, link, order,
                    dialogAfter(dialog, R.string.doc_file_added));
        });
    }

    /** F-23 ~ F-26. moveAfter 가 있으면 만든 폴더로 그 칸을 바로 옮긴다 */
    private void askNewPhase(@Nullable Slot moveAfter) {
        EditText et = new EditText(requireContext());
        et.setHint(R.string.doc_new_phase_hint);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setTextAppearance(R.style.Text_Body);
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.doc_new_phase_title)
                .setView(padded(et))
                .setPositiveButton(R.string.doc_new_phase_btn, null)
                .setNegativeButton(R.string.doc_btn_cancel, null)
                .create();
        showDialog(dialog);
        // 빈 이름·중복·저장 실패일 때 입력을 잃지 않게 한다 (F-24~F-26).
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = et.getText().toString().trim();
            if (name.isEmpty()) { toast(getString(R.string.doc_need_phase_name)); return; }
            if (team.phases != null && team.phases.contains(name)) { toast(getString(R.string.doc_phase_exists)); return; }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            RepoCallback<Void> created = dialogAfter(dialog, 0);
            if (moveAfter != null) {
                RepoCallback<Void> failed = created;
                created = new RepoCallback<Void>() {
                    @Override public void onResult(Void unused) {
                        FirestoreRepo.get().placeSlot(teamId, moveAfter.slotId, name, 0,
                                dialogAfter(dialog, R.string.doc_moved));
                    }
                    @Override public void onError(Exception e) { failed.onError(e); }
                };
            }
            FirestoreRepo.get().addPhase(teamId, name, created);
        });
    }

    private void showFolderMenu(View anchor, String phase) {
        androidx.appcompat.widget.PopupMenu menu = new androidx.appcompat.widget.PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, R.string.doc_folder_edit, 0, R.string.doc_folder_edit);
        menu.getMenu().add(0, R.string.doc_folder_delete, 1, R.string.doc_folder_delete);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.string.doc_folder_edit) askRenameFolder(phase);
            else confirmDeleteFolder(phase);
            return true;
        });
        menu.show();
    }

    private void askRenameFolder(String phase) {
        EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setTextAppearance(R.style.Text_Body);
        input.setHint(R.string.doc_new_phase_hint);
        input.setText(phase);
        input.selectAll();
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.doc_folder_edit_title)
                .setView(padded(input))
                .setNegativeButton(R.string.doc_btn_cancel, null)
                .setPositiveButton(R.string.doc_folder_save, null)
                .create();
        showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                input.setError(getString(R.string.doc_need_phase_name));
                return;
            }
            v.setEnabled(false);
            FirestoreRepo.get().renamePhase(teamId, phase, name, dialogAfter(dialog, 0));
        });
    }

    private void confirmDeleteFolder(String phase) {
        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.doc_folder_delete_title)
                .setMessage(getString(R.string.doc_folder_delete_message, phase))
                .setNegativeButton(R.string.doc_btn_cancel, null)
                .setPositiveButton(R.string.doc_folder_delete, null)
                .create();
        showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            v.setEnabled(false);
            FirestoreRepo.get().deletePhase(teamId, phase, dialogAfter(dialog, 0));
        });
    }

    private RepoCallback<Void> dialogAfter(AlertDialog dialog, int okMsg) {
        final int gen = generation;
        return new RepoCallback<Void>() {
            @Override public void onResult(Void unused) {
                if (!alive(gen)) return;
                dialog.dismiss();
                if (okMsg != 0) toast(getString(okMsg));
                loadAll();
            }
            @Override public void onError(Exception e) {
                if (!alive(gen) || !dialog.isShowing()) return;
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                toast(Ui.errorText(requireContext(), e));
            }
        };
    }

    private View padded(View child) {
        FrameLayout box = new FrameLayout(requireContext());
        int pad = Ui.dp(requireContext(), 20);
        box.setPadding(pad, Ui.dp(requireContext(), 8), pad, 0);
        box.addView(child);
        return box;
    }

    /** [실험] 앱으로 올린 파일은 앱 안에서 보고, 노션 · 구글 같은 바깥 링크는 하던 대로 브라우저로 연다 */
    private void openFile(String title, String url) {
        if (uploader == null || !uploader.isUploaded(url)) { openLink(url); return; }
        // 시트를 닫아 두어야 뒤로 가기 한 번에 제출판으로 돌아오고, onStop 에서 창 하나만 닫으면 된다
        if (activeDialog != null) activeDialog.dismiss();
        showDialog(new FileViewerDialog(requireContext(), title, url, this::askDownload).dialog());
    }

    /** [실험] 칸부터 비운다 — 파일을 먼저 지웠다가 칸 비우기가 실패하면 열리지 않는 칸이 남기 때문 */
    private void askDeleteFile(Slot s) {
        final int gen = generation;
        showDialog(new AlertDialog.Builder(requireContext())
                .setTitle(R.string.doc_delete_title)
                .setMessage(R.string.doc_delete_desc)
                .setPositiveButton(R.string.doc_btn_delete, (d, w) ->
                        FirestoreRepo.get().clearSlotLink(teamId, s.slotId, new RepoCallback<Void>() {
                            @Override public void onResult(Void unused) {
                                if (uploader != null) uploader.delete(s.linkUrl);
                                if (!alive(gen)) return;
                                toast(getString(R.string.doc_file_deleted));
                                loadAll();
                            }
                            @Override public void onError(Exception e) {
                                if (alive(gen)) toast(Ui.errorText(requireContext(), e));
                            }
                        }))
                .setNegativeButton(R.string.doc_btn_cancel, null)
                .create());
    }

    /** [실험] 저장 창으로 가면 onStop 이 보기 창을 닫는다. 그래서 받는 일은 창이 아니라 Fragment 가 맡는다 */
    private void askDownload(String fileName, String url) {
        pendingDownloadUrl = url;
        saveFile.launch(fileName);
    }

    private void onSaveTargetPicked(@Nullable Uri target) {
        String url = pendingDownloadUrl;
        pendingDownloadUrl = null;
        if (target == null || url == null || uploader == null || getContext() == null) return;
        toast(getString(R.string.doc_downloading));
        uploader.download(requireContext(), url, target, ok -> {
            if (isAdded()) toast(getString(ok ? R.string.doc_downloaded : R.string.doc_download_fail));
        });
    }

    private void openLink(String url) {
        // 저장된 값도 외부 입력이므로 다른 앱을 열기 직전에 웹 주소인지 다시 검사한다.
        String link = SharedLink.validated(url);
        if (link == null) {
            toast(getString(R.string.doc_open_fail));
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (ActivityNotFoundException | SecurityException e) {
            // 주소가 틀린 게 아니라 열 앱이 없는 것이다 (AOSP 에뮬레이터에는 브라우저가 없을 수 있다)
            toast(getString(R.string.doc_open_fail));
        }
    }

    /** okMsg 가 0 이면 알림 없이 다시 읽기만 한다 (F-19) */
    private RepoCallback<Void> reloadAfter(int okMsg) {
        final int gen = generation;
        return new RepoCallback<Void>() {
            @Override public void onResult(Void unused) {
                if (!alive(gen)) return;
                if (okMsg != 0) toast(getString(okMsg));
                loadAll();
            }
            @Override public void onError(Exception e) {
                if (alive(gen)) toast(Ui.errorText(requireContext(), e));
            }
        };
    }

    private void toast(String msg) {
        if (getContext() != null) Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
    }

    private void showLoading() {
        // 처음 읽는 중에는 채움 줄에 보여 줄 숫자가 없다. 빈 막대만 뜨지 않게, 한 번 그린 뒤에만 남겨 둔다 (스펙 3.2 불러오는 중)
        showFill(tvFill.getText().length() > 0);
        progress.setVisibility(View.VISIBLE);
        llError.setVisibility(View.GONE);
        rvBoard.setVisibility(View.GONE);
    }

    /** 고른 프로젝트가 없을 때. 다시 시도해도 달라질 것이 없으니 버튼은 숨기고, 채움 줄도 0칸으로 보이지 않게 뺀다 */
    private void showNoProject() {
        showFill(false);
        progress.setVisibility(View.GONE);
        rvBoard.setVisibility(View.GONE);
        tvError.setText(R.string.doc_no_project);
        btnRetry.setVisibility(View.GONE);
        llError.setVisibility(View.VISIBLE);
    }

    private void showFill(boolean show) {
        tvFill.setVisibility(show ? View.VISIBLE : View.GONE);
        pbFill.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void showContent() {
        showFill(true);
        progress.setVisibility(View.GONE);
        llError.setVisibility(View.GONE);
        rvBoard.setVisibility(View.VISIBLE);
    }

    private void showError() {
        // 못 읽었으면 채움 숫자도 믿을 수 없다. 옛 숫자나 빈 막대를 남기지 않는다 (스펙 3.2 오류)
        showFill(false);
        progress.setVisibility(View.GONE);
        rvBoard.setVisibility(View.GONE);
        tvError.setText(R.string.doc_error);
        btnRetry.setVisibility(View.VISIBLE);
        llError.setVisibility(View.VISIBLE);
    }
}
