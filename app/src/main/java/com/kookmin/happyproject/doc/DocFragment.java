package com.kookmin.happyproject.doc;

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
 * 칸 채우기 시트는 지금 AlertDialog 다. TODO(문서 담당) 목업 3쪽 시트 모양, 빈 단계 접기(F-12), 끌어서 옮기기(F-10),
 * S-12 공유로 받기(ShareReceiveActivity, 매니페스트는 박재현)
 */
public class DocFragment extends Fragment {

    private String teamId;
    private Team team;
    private final Map<String, Task> tasks = new HashMap<>();
    private final Map<String, Member> members = new HashMap<>();
    private List<Slot> slots = new ArrayList<>();

    private TextView tvProjectName, tvFill;
    private ProgressBar pbFill, progress;
    private View llError;
    private RecyclerView rvBoard;
    private SlotBoardAdapter adapter;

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

        tvProjectName = v.findViewById(R.id.tvProjectName);
        tvFill = v.findViewById(R.id.tvFill);
        pbFill = v.findViewById(R.id.pbFill);
        progress = v.findViewById(R.id.progressDoc);
        llError = v.findViewById(R.id.llErrorDoc);
        rvBoard = v.findViewById(R.id.rvBoard);

        adapter = new SlotBoardAdapter(new SlotBoardAdapter.Listener() {
            @Override public void onSlot(Slot s) { openSlot(s); }
            @Override public void onSlotLong(Slot s) { askPhaseToPlace(s); }
            @Override public void onNewPhase() { askNewPhase(); }
        });
        GridLayoutManager glm = new GridLayoutManager(getContext(), 3);
        glm.setSpanSizeLookup(adapter.spanLookup());
        rvBoard.setLayoutManager(glm);
        rvBoard.setAdapter(adapter);

        v.findViewById(R.id.btnRetryDoc).setOnClickListener(x -> loadAll());
        loadAll();
    }

    /** F-01: 팀 · 칸 · 업무 · 팀원을 다 읽은 뒤에 한 번 그린다 */
    private void loadAll() {
        showLoading();
        FirestoreRepo repo = FirestoreRepo.get();
        repo.loadTeam(teamId, new RepoCallback<Team>() {
            @Override public void onResult(Team t) {
                if (!isAdded()) return;
                team = t;
                repo.loadSlots(teamId, new RepoCallback<List<Slot>>() {
                    @Override public void onResult(List<Slot> s) {
                        if (!isAdded()) return;
                        slots = s;
                        repo.loadTasks(teamId, new RepoCallback<List<Task>>() {
                            @Override public void onResult(List<Task> ts) {
                                if (!isAdded()) return;
                                tasks.clear();
                                for (Task k : ts) tasks.put(k.taskId, k);
                                repo.loadMembers(teamId, new RepoCallback<List<Member>>() {
                                    @Override public void onResult(List<Member> ms) {
                                        if (!isAdded()) return;
                                        members.clear();
                                        for (Member m : ms) members.put(m.uid, m);
                                        render();
                                    }
                                    @Override public void onError(Exception e) { if (isAdded()) showError(); }
                                });
                            }
                            @Override public void onError(Exception e) { if (isAdded()) showError(); }
                        });
                    }
                    @Override public void onError(Exception e) { if (isAdded()) showError(); }
                });
            }
            @Override public void onError(Exception e) { if (isAdded()) showError(); }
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
        List<Slot> unplaced = inPhase("");
        if (!unplaced.isEmpty()) {
            items.add(SlotBoardAdapter.Item.label(getString(R.string.doc_unplaced_format, unplaced.size())));
            for (Slot s : unplaced) items.add(SlotBoardAdapter.Item.slot(s));
        }
        List<String> phases = team.phases == null ? new ArrayList<>() : team.phases;
        for (String p : phases) {
            List<Slot> list = inPhase(p);
            String label = list.isEmpty() ? p + " · " + getString(R.string.doc_empty_phase) : p;
            items.add(SlotBoardAdapter.Item.label(label));
            for (Slot s : list) items.add(SlotBoardAdapter.Item.slot(s));
        }
        items.add(SlotBoardAdapter.Item.newPhase(getString(R.string.doc_btn_new_phase)));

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

    /** F-15 · F-20: 빈 칸은 바로 링크 입력, 채운 칸은 열기 · 바꾸기 */
    private void openSlot(Slot s) {
        boolean filled = s.linkUrl != null && !s.linkUrl.isEmpty();
        if (!filled) { askLink(s, ""); return; }
        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.doc_filled_title_format, s.title))
                .setMessage(s.linkUrl)
                .setPositiveButton(R.string.doc_btn_open, (d, w) -> openLink(s.linkUrl))
                .setNeutralButton(R.string.doc_btn_change, (d, w) -> askLink(s, s.linkUrl))
                .setNegativeButton(R.string.doc_btn_cancel, null)
                .show();
    }

    /** F-17 · F-18 · F-22: http(s) 만 받는다. 바꾸기에서 비우고 저장하면 칸을 비운다 */
    private void askLink(Slot s, String current) {
        EditText et = new EditText(requireContext());
        et.setHint(R.string.doc_sheet_hint);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setText(current);
        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.doc_sheet_title_format, s.title))
                .setMessage(R.string.doc_sheet_desc)
                .setView(padded(et))
                .setPositiveButton(R.string.doc_sheet_btn_save, (d, w) -> {
                    String link = et.getText().toString().trim();
                    if (link.isEmpty() && !current.isEmpty()) {
                        FirestoreRepo.get().clearSlotLink(teamId, s.slotId, reloadAfter(R.string.doc_cleared));
                        return;
                    }
                    if (!link.startsWith("http://") && !link.startsWith("https://")) {
                        toast(getString(R.string.doc_bad_link));
                        return;
                    }
                    FirestoreRepo.get().saveSlotLink(teamId, s.slotId, link, reloadAfter(R.string.doc_saved));
                })
                .setNegativeButton(R.string.doc_btn_cancel, null)
                .show();
    }

    /** 끌기(F-10) 대신 쓰는 1차 대안: 단계를 고르면 그 단계 맨 뒤로 (F-11 의 order 규칙) */
    private void askPhaseToPlace(Slot s) {
        List<String> phases = team.phases == null ? new ArrayList<>() : team.phases;
        if (phases.isEmpty()) { askNewPhase(); return; }
        String[] names = phases.toArray(new String[0]);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.doc_place_title)
                .setItems(names, (d, which) -> {
                    String p = names[which];
                    int order = 0;
                    for (Slot x : inPhase(p)) order = Math.max(order, x.order + 1);
                    FirestoreRepo.get().placeSlot(teamId, s.slotId, p, order, reloadAfter(0));
                })
                .show();
    }

    /** F-23 ~ F-26 */
    private void askNewPhase() {
        EditText et = new EditText(requireContext());
        et.setHint(R.string.doc_new_phase_hint);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.doc_new_phase_title)
                .setView(padded(et))
                .setPositiveButton(R.string.doc_new_phase_btn, (d, w) -> {
                    String name = et.getText().toString().trim();
                    if (name.isEmpty()) { toast(getString(R.string.doc_need_phase_name)); return; }
                    if (team.phases != null && team.phases.contains(name)) { toast(getString(R.string.doc_phase_exists)); return; }
                    FirestoreRepo.get().addPhase(teamId, name, reloadAfter(0));
                })
                .setNegativeButton(R.string.doc_btn_cancel, null)
                .show();
    }

    private View padded(View child) {
        FrameLayout box = new FrameLayout(requireContext());
        int pad = Ui.dp(requireContext(), 20);
        box.setPadding(pad, Ui.dp(requireContext(), 8), pad, 0);
        box.addView(child);
        return box;
    }

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            toast(getString(R.string.doc_bad_link));
        }
    }

    /** okMsg 가 0 이면 알림 없이 다시 읽기만 한다 (F-19) */
    private RepoCallback<Void> reloadAfter(int okMsg) {
        return new RepoCallback<Void>() {
            @Override public void onResult(Void unused) {
                if (!isAdded()) return;
                if (okMsg != 0) toast(getString(okMsg));
                loadAll();
            }
            @Override public void onError(Exception e) {
                if (isAdded()) toast(Ui.errorText(requireContext(), e));
            }
        };
    }

    private void toast(String msg) {
        if (getContext() != null) Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
    }

    private void showLoading() {
        progress.setVisibility(View.VISIBLE);
        llError.setVisibility(View.GONE);
        rvBoard.setVisibility(View.GONE);
    }

    private void showContent() {
        progress.setVisibility(View.GONE);
        llError.setVisibility(View.GONE);
        rvBoard.setVisibility(View.VISIBLE);
    }

    private void showError() {
        progress.setVisibility(View.GONE);
        rvBoard.setVisibility(View.GONE);
        llError.setVisibility(View.VISIBLE);
    }
}
