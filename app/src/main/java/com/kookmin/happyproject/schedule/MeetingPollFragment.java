package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.ui.DisplayText;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.Subscription;
import com.kookmin.happyproject.model.MeetingPoll;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Notice;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * S-07 회의 시간 맞추기.  담당 : 망다흐바야르
 * 스펙: docs/02_담당/망다흐바야르/일정.md
 *
 * 11/03 팀장 대행 결정에 따라 일정 탭(ScheduleFragment)의 자식 Fragment로 띄운다 (F-11).
 * 칸을 누르면 화면의 내 선택만 바뀌고, [저장하기] 를 눌러야 saveMySlots 로 한 번에 저장된다 (v1.3).
 * 겹침 진하기 · "가장 많이 겹쳐요" · 확정은 모두 저장된 투표만으로 계산한다 (F-17, F-29).
 */
public class MeetingPollFragment extends Fragment {

    private static final String ARG_TEAM_ID = "teamId";
    private static final String ARG_DECIDE = "decide";
    private static final String STATE_MINE = "pollMine";
    private static final String STATE_MINE_LOADED = "pollMineLoaded";
    private static final String STATE_CHOSEN = "pollChosen";
    private static final String STATE_FOCUS = "pollFocus";
    // 후보가 많으면 고르기만 어려워져서 가장 많이 겹친 세 개까지만 보여 준다
    private static final int MAX_CANDIDATES = 3;

    private TextView tvProjectName, tvLeaderBadge, tvHint, tvPainted, tvBestLabel, tvBest,
            tvConfirmedSub, tvFooter, tvConfirmedBand;
    private ImageView ivConfirmed;
    private View boxGrid, boxError, boxButtons;
    private ProgressBar progress;
    private Button btnSave, btnConfirm;
    private TimeGridAdapter adapter;
    private final TextView[] tvDays = new TextView[TimeGridAdapter.DAYS.length];

    private String teamId = "";
    // 팀장이 [회의 확정하기] 로 들어왔을 때. 칠하기와 섞이지 않게 겹침만 보고 확정만 한다
    private boolean decideMode;
    private String chosenSlot;
    private LinearLayout llCandidates;
    private View boxMemberFocus;
    private TextView btnPainted;
    private ImageView btnMembers;
    // 얼굴 줄에서 고른 사람. null 이면 팀 전체의 겹침을 본다
    private String focusUid;
    private View boxBest;
    private Team team;
    private List<Member> members = new ArrayList<>();
    private MeetingPoll poll;
    private Map<String, List<String>> votes = new LinkedHashMap<>();
    // 화면에서만 바뀌는 내 선택. 저장하지 않고 나가면 버린다 (E-13, Q-9)
    private final Set<String> mine = new HashSet<>();
    // 내 선택은 처음 한 번만 저장된 값으로 채운다. 다른 사람의 저장이 들어와도 내 테두리를 덮지 않게 (F-26)
    private boolean mineLoaded;
    private boolean ready, saving, confirming;
    private Subscription subVotes, subNotices;
    private final Set<String> seenMeetingNotices = new HashSet<>();
    private int pollRequest;
    // 이전 시작의 늦은 콜백이 onStop 뒤에 구독을 다시 붙이지 않게 한다 (대화 탭과 같은 방식)
    private int generation;

    /** teamId 하나만 넘긴다. pollId 는 loadPoll 로 다시 읽는다 (마스터 8.6, 스펙 7.2) */
    public static MeetingPollFragment newInstance(String teamId, boolean decide) {
        MeetingPollFragment f = new MeetingPollFragment();
        Bundle b = new Bundle();
        b.putString(ARG_TEAM_ID, teamId);
        b.putBoolean(ARG_DECIDE, decide);
        f.setArguments(b);
        return f;
    }

    /** "화-15" → "화요일 15시". 일정 탭과 같은 글을 쓰려고 밖에서도 부른다 */
    static String slotLabel(Context c, String slotKey) {
        String[] p = slotKey.split("-");
        if (p.length != 2) return slotKey;
        return c.getString(R.string.schedule_slot_format, DisplayText.weekday(c, p[0]), p[1]);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 회전 전 빈 선택도 복원하여 저장소의 옛 선택으로 덮지 않는다 (F-14~F-16, F-26).
        if (savedInstanceState != null) {
            ArrayList<String> restored = savedInstanceState.getStringArrayList(STATE_MINE);
            if (restored != null) mine.addAll(restored);
            mineLoaded = savedInstanceState.getBoolean(STATE_MINE_LOADED, false);
            chosenSlot = savedInstanceState.getString(STATE_CHOSEN);
            focusUid = savedInstanceState.getString(STATE_FOCUS);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putStringArrayList(STATE_MINE, new ArrayList<>(mine));
        outState.putBoolean(STATE_MINE_LOADED, mineLoaded);
        outState.putString(STATE_CHOSEN, chosenSlot);
        outState.putString(STATE_FOCUS, focusUid);
        super.onSaveInstanceState(outState);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_meeting_poll, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        String arg = getArguments() == null ? null : getArguments().getString(ARG_TEAM_ID);
        teamId = arg == null ? "" : arg;
        decideMode = getArguments() != null && getArguments().getBoolean(ARG_DECIDE, false);

        tvProjectName = view.findViewById(R.id.tvProjectName);
        tvLeaderBadge = view.findViewById(R.id.tvLeaderBadge);
        tvHint = view.findViewById(R.id.tvHint);
        tvPainted = view.findViewById(R.id.tvPainted);
        tvBestLabel = view.findViewById(R.id.tvBestLabel);
        tvBest = view.findViewById(R.id.tvBest);
        tvConfirmedSub = view.findViewById(R.id.tvConfirmedSub);
        tvFooter = view.findViewById(R.id.tvFooter);
        tvConfirmedBand = view.findViewById(R.id.tvConfirmedBand);
        ivConfirmed = view.findViewById(R.id.ivConfirmed);
        boxGrid = view.findViewById(R.id.boxGrid);
        boxError = view.findViewById(R.id.boxError);
        boxButtons = view.findViewById(R.id.boxButtons);
        llCandidates = view.findViewById(R.id.llCandidates);
        btnMembers = view.findViewById(R.id.btnMembers);
        btnMembers.setOnClickListener(this::showMemberMenu);
        boxMemberFocus = view.findViewById(R.id.boxMemberFocus);
        btnPainted = view.findViewById(R.id.btnPainted);
        btnPainted.setOnClickListener(v -> showPaintedSheet());
        boxBest = view.findViewById(R.id.boxBest);
        progress = view.findViewById(R.id.progressPoll);
        btnSave = view.findViewById(R.id.btnSave);
        btnConfirm = view.findViewById(R.id.btnConfirm);

        RecyclerView rvGrid = view.findViewById(R.id.rvGrid);
        rvGrid.setLayoutManager(new GridLayoutManager(getContext(), TimeGridAdapter.DAYS.length));
        adapter = new TimeGridAdapter(this::toggle, this::paint);
        rvGrid.setAdapter(adapter);
        rvGrid.addOnItemTouchListener(adapter.dragPainter());
        buildHeaders(view);
        buildLegend(view);

        view.findViewById(R.id.btnBack).setOnClickListener(v -> close());
        view.findViewById(R.id.btnRetry).setOnClickListener(v -> start());
        btnSave.setOnClickListener(v -> save());
        btnConfirm.setOnClickListener(v -> confirm());

        // 시스템 뒤로 가기도 앱을 닫지 않고 일정 화면으로 돌아가게 한다
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override public void handleOnBackPressed() { close(); }
                });
    }

    private void close() {
        if (isAdded()) getParentFragmentManager().popBackStack();
    }

    @Override
    public void onStart() {
        super.onStart();
        start();
    }

    // 리스너를 떼지 않으면 화면이 사라진 뒤에도 콜백이 와서 앱이 죽는다 (F-27)
    @Override
    public void onStop() {
        super.onStop();
        generation++;
        saving = false;
        confirming = false;
        stopListening();
    }

    private void stopListening() {
        if (subVotes != null) subVotes.remove();
        if (subNotices != null) subNotices.remove();
        subVotes = null;
        subNotices = null;
    }

    private boolean alive(int gen) {
        return isAdded() && getView() != null && gen == generation;
    }

    // ── 읽기 ──

    private void start() {
        stopListening();
        final int gen = ++generation;
        seenMeetingNotices.clear();
        updateDayHeaders();
        showLoading();
        FirestoreRepo repo = FirestoreRepo.get();
        repo.loadTeam(teamId, new RepoCallback<Team>() {
            @Override
            public void onResult(Team t) {
                if (!alive(gen)) return;
                team = t;
                tvProjectName.setText(t.name);
                repo.loadMembers(teamId, new RepoCallback<List<Member>>() {
                    @Override
                    public void onResult(List<Member> ms) {
                        if (!alive(gen)) return;
                        members = ms;
                        loadPollThenListen(gen);
                    }

                    @Override
                    public void onError(Exception e) {
                        if (alive(gen)) showError();
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                if (alive(gen)) showError();
            }
        });
    }

    private void loadPollThenListen(int gen) {
        final int request = ++pollRequest;
        FirestoreRepo.get().loadPoll(teamId, new RepoCallback<MeetingPoll>() {
            @Override
            public void onResult(MeetingPoll p) {
                if (!alive(gen)) return;
                if (request != pollRequest) return;
                // 일정 탭이 먼저 createPoll 을 부르므로 정상 흐름에선 null 이 오지 않는다 (E-6)
                if (p == null) { showError(); return; }
                poll = p;
                subVotes = FirestoreRepo.get().listenVotes(teamId, poll.pollId, new RepoCallback<Map<String, List<String>>>() {
                    @Override
                    public void onResult(Map<String, List<String>> v) {
                        if (!alive(gen)) return;
                        votes = v;
                        if (!mineLoaded) {
                            List<String> saved = v.get(FirestoreRepo.get().currentUid());
                            if (saved != null) mine.addAll(saved);
                            mineLoaded = true;   // F-14
                        }
                        ready = true;
                        render();
                    }

                    @Override
                    public void onError(Exception e) {
                        if (alive(gen)) showError();
                    }
                });
                // 다른 기기의 확정은 투표 목록을 바꾸지 않으므로 소식으로 회의를 다시 읽는다 (F-32~F-35).
                subNotices = FirestoreRepo.get().listenNotices(teamId, new RepoCallback<List<Notice>>() {
                    @Override public void onResult(List<Notice> notices) {
                        if (!alive(gen)) return;
                        boolean changed = false;
                        for (Notice notice : notices) {
                            if ("회의확정".equals(notice.type) && seenMeetingNotices.add(notice.noticeId)) changed = true;
                        }
                        if (changed) reloadPoll(gen);
                    }
                    @Override public void onError(Exception e) {
                        if (alive(gen)) showError();
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                if (alive(gen) && request == pollRequest) showError();
            }
        });
    }

    private void reloadPoll(int gen) {
        final int request = ++pollRequest;
        FirestoreRepo.get().loadPoll(teamId, new RepoCallback<MeetingPoll>() {
            @Override public void onResult(MeetingPoll p) {
                if (!alive(gen) || request != pollRequest) return;
                if (p == null) { showError(); return; }
                poll = p;
                if (ready) render();
            }
            @Override public void onError(Exception e) {
                if (alive(gen) && request == pollRequest) showError();
            }
        });
    }

    // ── 칠하기 · 저장 · 확정 ──

    /** 화면의 내 선택만 뒤집는다. 저장소에는 쓰지 않는다 (F-15) */
    private void toggle(String slotKey) {
        if (!ready || (isConfirmed() && !isLeader())) return;
        if (!mine.remove(slotKey)) mine.add(slotKey);
        render();
    }

    /** 손가락으로 민 칸들을 한꺼번에 바꾼다. toggle 과 같이 화면의 내 선택만 바뀐다 (F-15) */
    private void paint(Set<String> slotKeys, boolean select) {
        if (!ready || (isConfirmed() && !isLeader())) return;
        if (select) mine.addAll(slotKeys);
        else mine.removeAll(slotKeys);
        render();
    }

    private void save() {
        if (!ready || saving || confirming) return;
        final int gen = generation;
        saving = true;
        updateButtons();
        FirestoreRepo.get().saveMySlots(teamId, poll.pollId, mineInGridOrder(), new RepoCallback<Void>() {
            @Override
            public void onResult(Void v) {
                if (!alive(gen)) return;
                saving = false;
                Toast.makeText(getContext(), R.string.schedule_saved, Toast.LENGTH_SHORT).show();
                // 격자 · 카드는 listenVotes 가 저장된 투표로 다시 그린다 (F-20)
                updateButtons();
            }

            @Override
            public void onError(Exception e) {
                if (!alive(gen)) return;
                saving = false;
                // 내 선택은 그대로 둔다. 다시 누르기만 하면 되도록 (E-4)
                Toast.makeText(getContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_SHORT).show();
                updateButtons();
            }
        });
    }

    private void confirm() {
        if (!ready || saving || confirming) return;
        // 확정은 저장된 투표만 본다. 저장 안 한 내 칸은 들어가지 않는다 (E-10)
        List<String> candidates = topSlots(countsOf(votes));
        String best = candidates.contains(chosenSlot) ? chosenSlot
                : candidates.isEmpty() ? null : candidates.get(0);
        if (best == null) {
            Toast.makeText(getContext(), R.string.schedule_need_votes, Toast.LENGTH_SHORT).show();   // F-30
            return;
        }
        final int gen = generation;
        confirming = true;
        updateButtons();
        FirestoreRepo.get().confirmMeeting(teamId, poll.pollId, best, new RepoCallback<Void>() {
            @Override
            public void onResult(Void v) {
                if (!alive(gen)) return;
                confirming = false;
                // 확정 표시 카드는 격자 아래에 있어 바로 보이지 않는다. 눌러도 달라진 것이 없어 보여 다시 누르게 되고,
                // 누를 때마다 대화에 소식이 또 올라갔다 (11/24 화면 확인). 무엇으로 정해졌는지 알리고 일정 화면으로 돌아간다 —
                // 그 화면의 "다음 회의"가 확정된 시간을 보여 준다. 소식은 저장소가 남긴다 (F-32)
                Toast.makeText(getContext(), getString(R.string.schedule_confirmed_title,
                        slotLabel(requireContext(), best)), Toast.LENGTH_SHORT).show();
                close();
            }

            @Override
            public void onError(Exception e) {
                if (!alive(gen)) return;
                confirming = false;
                Toast.makeText(getContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_SHORT).show();   // F-31
                updateButtons();
            }
        });
    }

    // ── 계산 ──

    private static Map<String, Integer> countsOf(Map<String, List<String>> votes) {
        Map<String, Integer> counts = new HashMap<>();
        for (List<String> slots : votes.values()) {
            for (String k : slots) {
                Integer n = counts.get(k);
                counts.put(k, n == null ? 1 : n + 1);
            }
        }
        return counts;
    }

    /** 사람 수가 많은 칸부터 세 개까지. 같으면 요일이 빠른 것, 그래도 같으면 이른 시각 (F-23, F-24). 아무도 없으면 빈 목록 */
    private static List<String> topSlots(Map<String, Integer> counts) {
        List<String> slots = new ArrayList<>();
        for (String day : TimeGridAdapter.DAYS) {
            for (int h = TimeGridAdapter.FIRST_HOUR; h <= TimeGridAdapter.LAST_HOUR; h++) {
                String key = day + "-" + h;
                if (counts.containsKey(key)) slots.add(key);
            }
        }
        // List.sort 는 같은 값의 순서를 유지하므로 위에서 넣은 요일 · 시각 순서가 남는다. minSdk 24 에서 쓸 수 있다
        slots.sort((a, b) -> counts.get(b) - counts.get(a));
        return new ArrayList<>(slots.subList(0, Math.min(MAX_CANDIDATES, slots.size())));
    }

    private static String bestSlot(Map<String, Integer> counts) {
        List<String> top = topSlots(counts);
        return top.isEmpty() ? null : top.get(0);
    }

    private List<String> mineInGridOrder() {
        List<String> out = new ArrayList<>();
        for (int p = 0; p < adapter.getItemCount(); p++) {
            String key = TimeGridAdapter.keyAt(p);
            if (mine.contains(key)) out.add(key);
        }
        return out;
    }

    /** 한 칸 이상 저장한 사람 수 (스펙 7.2 "칠한 사람") */
    private int paintedCount() {
        int n = 0;
        for (List<String> slots : votes.values()) if (!slots.isEmpty()) n++;
        return n;
    }

    private boolean isLeader() {
        return team != null && !team.leaderUid.isEmpty()
                && team.leaderUid.equals(FirestoreRepo.get().currentUid());
    }

    private boolean isConfirmed() {
        return poll != null && poll.confirmedSlot != null && !poll.confirmedSlot.isEmpty();
    }

    // ── 그리기 ──

    private void render() {
        Context c = requireContext();
        Map<String, Integer> counts = countsOf(votes);
        int memberCount = members.size();
        int painted = paintedCount();
        boolean leader = isLeader();
        boolean confirmed = isConfirmed();
        // 확정 뒤 팀원은 칸을 읽기만 한다 (Q-8 결정 전까지의 임시 규칙)
        boolean deciding = decideMode && leader;
        boolean editable = !deciding && !(confirmed && !leader);

        progress.setVisibility(View.GONE);
        boxError.setVisibility(View.GONE);
        boxGrid.setVisibility(View.VISIBLE);
        List<String> saved = votes.get(FirestoreRepo.get().currentUid());
        Set<String> savedMine = saved == null || deciding ? new HashSet<>() : new HashSet<>(saved);
        // 확정 화면은 팀 전체의 겹침만 본다. 내 테두리를 그리면 어느 칸이 많이 겹치는지 가린다
        List<String> candidates = deciding ? topSlots(counts) : new ArrayList<>();
        // 고른 칸이 다른 사람의 저장으로 후보에서 빠지면, 모르는 시간으로 확정되지 않게 추천으로 되돌린다
        if (!candidates.contains(chosenSlot)) chosenSlot = candidates.isEmpty() ? null : candidates.get(0);
        renderCandidates(candidates, counts);
        renderMembers();
        // 한 사람을 보는 동안에는 팀 후보를 숨긴다. 격자가 그 사람 시간이라 후보와 맞지 않는다
        if (focusUid != null) llCandidates.setVisibility(View.GONE);
        boxBest.setVisibility(deciding && !confirmed && !candidates.isEmpty() ? View.GONE : View.VISIBLE);
        btnConfirm.setText(chosenSlot == null ? getString(R.string.schedule_btn_confirm)
                : getString(R.string.schedule_btn_confirm_slot, slotLabel(c, chosenSlot)));
        // 한 사람을 볼 때는 그 사람의 칸만 1/1 진하기로 칠한다. 남의 칸은 누를 수 없다.
        // 나를 고르면 내 선택(저장 전 포함)을 칠하고, 여기서 바로 칠해 [저장하기] 할 수 있다
        boolean focusing = focusUid != null;
        boolean focusMe = focusing && focusUid.equals(FirestoreRepo.get().currentUid());
        Map<String, Integer> shown = counts;
        Set<String> border = deciding ? new HashSet<>() : mine;
        Set<String> dashed = savedMine;
        boolean cellsEditable = editable;
        int shownMembers = focusing ? 1 : memberCount;
        if (focusMe) {
            // 저장한 칸은 진하게(2/2), 저장 전에 새로 칠한 칸은 연하게(1/2) 칠해 [저장하기] 할 것이 보이게 한다.
            // 저장했지만 지우려는 칸은 바탕 없이 점선 테두리만 남는다
            Set<String> savedSet = saved == null ? new HashSet<>() : new HashSet<>(saved);
            shown = new HashMap<>();
            for (String k : mine) shown.put(k, savedSet.contains(k) ? 2 : 1);
            shownMembers = 2;
            border = mine;
            dashed = savedSet;
            cellsEditable = !(confirmed && !leader);
        } else if (focusing) {
            shown = new HashMap<>();
            List<String> slots = votes.get(focusUid);
            if (slots != null) for (String k : slots) shown.put(k, 1);
            border = new HashSet<>();
            dashed = new HashSet<>();
            cellsEditable = false;
        }
        adapter.setHighlight(focusing ? null : chosenSlot);
        adapter.setShowCounts(!focusing);
        adapter.setData(shown, border, dashed, shownMembers,
                confirmed ? poll.confirmedSlot : "", cellsEditable);
        ((TextView) requireView().findViewById(R.id.tvPollTitle))
                .setText(deciding ? R.string.schedule_btn_decide : R.string.schedule_card_title);

        // F-21 안내 줄
        // 확정 화면에서는 칸이 눌리지 않으므로 칠하라는 말을 하지 않는다
        // 확정된 뒤 팀원은 칸을 읽기만 한다. 눌러도 칠해지지 않는데 칠하라고 하면 고장으로 보인다 (11/24 화면 확인)
        String hint = deciding ? getString(R.string.schedule_hint_decide, painted)
                : confirmed && !leader ? getString(R.string.schedule_hint_closed, painted)
                : painted >= memberCount && memberCount > 0
                ? getString(R.string.schedule_hint_all, painted)
                : getString(R.string.schedule_hint_some, painted);
        if (focusMe && !(confirmed && !leader)) hint = getString(R.string.schedule_hint_mine);
        tvHint.setText(hint);

        tvPainted.setText(paintedText(painted, memberCount));
        tvLeaderBadge.setVisibility(leader ? View.VISIBLE : View.GONE);   // F-28

        // F-23 ~ F-25 · F-34 카드
        if (confirmed) {
            ivConfirmed.setVisibility(View.VISIBLE);
            tvBestLabel.setVisibility(View.GONE);
            tvBest.setText(getString(R.string.schedule_confirmed_title, slotLabel(c, poll.confirmedSlot)));
            tvBest.setTextAppearance(R.style.Text_CardTitle);
            String sub = ScheduleFragment.nextDateOf(c, poll.confirmedSlot) + "\n" + getString(R.string.schedule_confirmed_sub);
            if (leader) sub += "\n" + getString(R.string.schedule_confirmed_redo);
            tvConfirmedSub.setText(sub);
            tvConfirmedSub.setVisibility(View.VISIBLE);
        } else {
            ivConfirmed.setVisibility(View.GONE);
            tvBestLabel.setVisibility(View.VISIBLE);
            tvConfirmedSub.setVisibility(View.GONE);
            String best = bestSlot(counts);
            if (best == null) {
                tvBest.setText(R.string.schedule_best_none);
                tvBest.setTextAppearance(R.style.Text_Body);
            } else {
                tvBest.setText(getString(R.string.schedule_best_format, slotLabel(c, best), counts.get(best)));
                tvBest.setTextAppearance(R.style.Text_ScreenTitle);
                // 제목이 두 줄로 밀리지 않게 날짜는 아래 줄에 둔다
                tvConfirmedSub.setText(ScheduleFragment.nextDateOf(c, best));
                tvConfirmedSub.setVisibility(View.VISIBLE);
            }
        }

        // F-28 · F-35 · F-37 맨 아래
        boolean noLeader = team == null || team.leaderUid.isEmpty();
        if (confirmed && !leader) {
            tvFooter.setVisibility(View.GONE);
            boxButtons.setVisibility(View.GONE);
            tvConfirmedBand.setVisibility(View.VISIBLE);
            tvConfirmedBand.setText(getString(R.string.schedule_confirmed_band, slotLabel(c, poll.confirmedSlot)));
        } else {
            tvConfirmedBand.setVisibility(View.GONE);
            boxButtons.setVisibility(View.VISIBLE);
            tvFooter.setVisibility(View.VISIBLE);
            tvFooter.setText(noLeader ? R.string.schedule_footer_no_leader
                    : deciding ? R.string.schedule_footer_leader : R.string.schedule_footer_member);
            // 확정 화면에서도 나를 고르면 내 시간을 고치는 화면이 된다
            boolean confirmMode = deciding && !focusMe;
            if (deciding && focusMe) tvFooter.setText(R.string.schedule_footer_member);
            btnConfirm.setVisibility(confirmMode ? View.VISIBLE : View.GONE);
            btnSave.setVisibility(confirmMode ? View.GONE : View.VISIBLE);
        }
        updateButtons();
    }

    /** 첫 줄이 추천이고, 팀장은 셋 중 어느 시간이든 고를 수 있다 */
    private void renderCandidates(List<String> candidates, Map<String, Integer> counts) {
        Context c = requireContext();
        llCandidates.removeAllViews();
        llCandidates.setVisibility(candidates.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < candidates.size(); i++) {
            String slot = candidates.get(i);
            boolean chosen = slot.equals(chosenSlot);
            View row = getLayoutInflater().inflate(R.layout.item_poll_candidate, llCandidates, false);
            row.setSelected(chosen);
            ((ImageView) row.findViewById(R.id.ivRadio))
                    .setImageResource(chosen ? R.drawable.ic_radio_on : R.drawable.ic_radio_off);
            ((TextView) row.findViewById(R.id.tvSlot)).setText(
                    getString(R.string.schedule_best_format, slotLabel(c, slot), counts.get(slot)));
            ((TextView) row.findViewById(R.id.tvDate)).setText(ScheduleFragment.nextDateOf(c, slot));
            row.findViewById(R.id.tvRecommend).setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            row.setOnClickListener(v -> {
                chosenSlot = slot;
                render();
            });
            llCandidates.addView(row);
        }
    }

    /** 고른 사람 카드와 ☰ 색. 한 사람을 보는 중이면 ☰ 을 primary 로 칠해 알려 준다 */
    private void renderMembers() {
        Member focused = null;
        for (Member m : members) if (m.uid.equals(focusUid)) focused = m;
        // 고른 사람이 팀을 나가면 전체로 되돌린다
        if (focused == null) focusUid = null;
        btnMembers.setColorFilter(ContextCompat.getColor(requireContext(),
                focused == null ? R.color.ink : R.color.primary));

        boxMemberFocus.setVisibility(focused == null ? View.GONE : View.VISIBLE);
        // 전체 보기에서만 "n / m명 입력했어요" 버튼을 보여 준다. 한 사람을 볼 때는 그 사람 카드가 대신한다
        btnPainted.setVisibility(focused == null ? View.VISIBLE : View.GONE);
        btnPainted.setText(getString(R.string.schedule_painted_button, paintedCount(), members.size()));
        if (focused == null) return;
        bindMemberRow(boxMemberFocus, focused, true);
        if (focused.uid.equals(FirestoreRepo.get().currentUid())) {
            // 나는 저장 전 선택까지 센다. 저장한 것과 다르면 알려 준다
            List<String> saved = votes.get(focused.uid);
            boolean dirty = !new HashSet<>(saved == null ? new ArrayList<>() : saved).equals(mine);
            String sub = mine.isEmpty() ? getString(R.string.schedule_member_none)
                    : getString(R.string.schedule_member_slots, mine.size());
            if (dirty) sub += getString(R.string.schedule_member_sep) + getString(R.string.schedule_member_unsaved);
            ((TextView) boxMemberFocus.findViewById(R.id.tvSub)).setText(sub);
        }
        boxMemberFocus.findViewById(R.id.ivRadio).setVisibility(View.GONE);
        View close = boxMemberFocus.findViewById(R.id.btnClose);
        close.setVisibility(View.VISIBLE);
        close.setOnClickListener(v -> {
            focusUid = null;
            render();
        });
        // 카드 자체를 눌러도 목록을 다시 연다
        boxMemberFocus.setOnClickListener(this::showMemberMenu);
    }

    /** 아래에서 올라오는 팀원 목록. 맨 위 [전체 보기], 그 아래 팀원. 안 칠한 사람도 고를 수 있다 */
    private void showMemberMenu(View anchor) {
        if (!ready || !isAdded()) return;
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View v = getLayoutInflater().inflate(R.layout.sheet_schedule_members, null);
        LinearLayout rows = v.findViewById(R.id.llMemberRows);

        View all = getLayoutInflater().inflate(R.layout.item_schedule_member, rows, false);
        bindMemberRow(all, null, focusUid == null);
        all.setOnClickListener(x -> {
            focusUid = null;
            sheet.dismiss();
            render();
        });
        rows.addView(all);

        for (Member m : members) {
            View row = getLayoutInflater().inflate(R.layout.item_schedule_member, rows, false);
            bindMemberRow(row, m, m.uid.equals(focusUid));
            row.setOnClickListener(x -> {
                focusUid = m.uid;
                sheet.dismiss();
                render();
            });
            rows.addView(row);
        }
        sheet.setContentView(v);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.show();
    }

    /** [n / m명 입력했어요] 를 누르면: 시간을 저장한 사람, 그 아래 아직 안 한 사람. 보기만 한다 */
    private void showPaintedSheet() {
        if (!ready || !isAdded()) return;
        Context c = requireContext();
        BottomSheetDialog sheet = new BottomSheetDialog(c);
        View v = getLayoutInflater().inflate(R.layout.sheet_schedule_members, null);
        LinearLayout rows = v.findViewById(R.id.llMemberRows);

        List<Member> painted = new ArrayList<>(), notYet = new ArrayList<>();
        for (Member m : members) {
            List<String> slots = votes.get(m.uid);
            if (slots == null || slots.isEmpty()) notYet.add(m);
            else painted.add(m);
        }
        ((TextView) v.findViewById(R.id.tvSheetTitle))
                .setText(getString(R.string.schedule_painted_title, painted.size(), members.size()));
        ((TextView) v.findViewById(R.id.tvSheetHint)).setText(painted.isEmpty()
                ? R.string.schedule_painted_none_yet : R.string.schedule_painted_hint);

        for (Member m : painted) rows.addView(readOnlyRow(rows, m));
        if (!notYet.isEmpty()) {
            TextView label = new TextView(c);
            label.setTextAppearance(R.style.Text_Label);
            label.setText(getString(R.string.schedule_unpainted_label, notYet.size()));
            label.setPadding(0, Ui.dp(c, 20), 0, Ui.dp(c, 4));
            rows.addView(label);
            for (Member m : notYet) rows.addView(readOnlyRow(rows, m));
        }
        sheet.setContentView(v);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.show();
    }

    /** 고르는 동그라미 없이 얼굴 · 이름 · 역할 · 칠한 칸 수만 보이는 줄 */
    private View readOnlyRow(LinearLayout parent, Member m) {
        View row = getLayoutInflater().inflate(R.layout.item_schedule_member, parent, false);
        bindMemberRow(row, m, false);
        row.findViewById(R.id.ivRadio).setVisibility(View.GONE);
        row.setClickable(false);
        row.setFocusable(false);
        return row;
    }

    /** 얼굴 · 이름(나) · "기획 · 팀장 · 되는 시간 4칸". m 이 null 이면 [전체 보기] 줄 */
    private void bindMemberRow(View row, @Nullable Member m, boolean selected) {
        Context c = requireContext();
        TextView avatar = row.findViewById(R.id.tvAvatar);
        TextView name = row.findViewById(R.id.tvName);
        TextView sub = row.findViewById(R.id.tvSub);
        row.setSelected(selected);
        ((ImageView) row.findViewById(R.id.ivRadio))
                .setImageResource(selected ? R.drawable.ic_radio_on : R.drawable.ic_radio_off);

        if (m == null) {
            avatar.setText(R.string.schedule_members_all_short);
            avatar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(ContextCompat.getColor(c, R.color.primary));
            avatar.setBackground(bg);
            name.setText(R.string.schedule_members_all);
            sub.setText(getString(R.string.schedule_members_all_sub, members.size()));
            row.setAlpha(1f);
            return;
        }
        Ui.bindAvatar(avatar, m);
        boolean isMe = m.uid.equals(FirestoreRepo.get().currentUid());
        name.setText(isMe ? m.name + " (" + getString(R.string.schedule_me) + ")" : m.name);

        List<String> slots = votes.get(m.uid);
        int n = slots == null ? 0 : slots.size();
        List<String> parts = new ArrayList<>();
        if (m.roleName != null && !m.roleName.isEmpty()) parts.add(m.roleName);
        if (team != null && m.uid.equals(team.leaderUid)) parts.add(getString(R.string.schedule_leader_badge));
        parts.add(n == 0 ? getString(R.string.schedule_member_none) : getString(R.string.schedule_member_slots, n));
        sub.setText(TextUtils.join(getString(R.string.schedule_member_sep), parts));
        // 안 칠한 사람은 목록에서 흐리게. 고른 카드에서는 흐리게 하지 않는다
        row.setAlpha(n == 0 && !selected ? 0.5f : 1f);
    }

    /** "칠한 사람 3 / 5 — 수아 · 지훈 · 나" (F-22). 나는 맨 뒤에 둔다 */
    private String paintedText(int painted, int memberCount) {
        if (painted == 0) return getString(R.string.schedule_painted_none, memberCount);
        if (painted >= memberCount) return getString(R.string.schedule_painted_all, painted, memberCount);
        String me = FirestoreRepo.get().currentUid();
        List<String> names = new ArrayList<>();
        boolean iPainted = false;
        for (Member m : members) {
            List<String> slots = votes.get(m.uid);
            if (slots == null || slots.isEmpty()) continue;
            if (m.uid.equals(me)) iPainted = true;
            else names.add(m.name);
        }
        if (iPainted) names.add(getString(R.string.schedule_me));
        return getString(R.string.schedule_painted_some, painted, memberCount,
                TextUtils.join(getString(R.string.schedule_name_sep), names));
    }

    private void updateButtons() {
        boolean busy = !ready || saving || confirming;
        btnSave.setEnabled(!busy);
        btnSave.setText(saving ? R.string.schedule_saving : R.string.schedule_btn_save);   // F-19
        btnConfirm.setEnabled(!busy);
    }

    /** 요일 머리줄과 시각 열은 바뀌지 않으므로 한 번만 만든다 */
    private void buildHeaders(View root) {
        Context c = requireContext();
        LinearLayout rowDays = root.findViewById(R.id.llRowDays);
        for (int d = 0; d < tvDays.length; d++) {
            TextView t = new TextView(c);
            t.setTextAppearance(R.style.Text_Label);
            t.setGravity(Gravity.CENTER);
            tvDays[d] = t;
            rowDays.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        LinearLayout colHours = root.findViewById(R.id.llColHours);
        // 칸 높이 36dp + 위아래 여백 2dp 씩과 맞춘다 (item_time_cell.xml)
        int hourHeight = Ui.dp(c, 40);
        for (int h = TimeGridAdapter.FIRST_HOUR; h <= TimeGridAdapter.LAST_HOUR; h++) {
            TextView t = new TextView(c);
            t.setTextAppearance(R.style.Text_Label);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setText(getString(R.string.schedule_hour_format, h));
            colHours.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, hourHeight));
        }
    }

    /**
     * 요일 아래 날짜. 일정 탭의 다음 회의와 같은 날짜가 나오도록 F-03 규칙을 따른다.
     * 그래서 지난 요일은 다음 주 날짜가 되어 순서대로 늘지 않을 수 있다. 자정을 넘길 수 있어 화면이 보일 때마다 고친다.
     */
    private void updateDayHeaders() {
        Context c = requireContext();
        for (int d = 0; d < tvDays.length; d++) {
            int diff = ScheduleOverview.daysUntilSlot(TimeGridAdapter.keyAt(d));
            Calendar date = Calendar.getInstance();
            date.add(Calendar.DAY_OF_MONTH, diff);
            tvDays[d].setText(getString(R.string.schedule_day_header, DisplayText.weekday(c, TimeGridAdapter.DAYS[d]),
                    DateFormat.format(getString(R.string.schedule_day_header_date), date.getTime())));
            tvDays[d].setTextColor(ContextCompat.getColor(c, diff == 0 ? R.color.primary : R.color.muted));
        }
    }

    /** 범례 다섯 칸 — 1/5 ~ 5/5 의 진하기. 격자 칸과 같은 칠하기 규칙을 쓴다 */
    private void buildLegend(View root) {
        Context c = requireContext();
        LinearLayout row = root.findViewById(R.id.rowLegend);
        int size = Ui.dp(c, 16);
        for (int i = 1; i <= 5; i++) {
            View v = new View(c);
            v.setBackground(TimeGridAdapter.cellBackground(c, i, 5, false, false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginStart(Ui.dp(c, 4));
            row.addView(v, lp);
        }
    }

    // ── 네 가지 상태 (스펙 3.2) ──

    private void showLoading() {
        ready = false;
        progress.setVisibility(View.VISIBLE);
        boxGrid.setVisibility(View.INVISIBLE);
        boxError.setVisibility(View.GONE);
        updateButtons();
    }

    private void showError() {
        ready = false;
        progress.setVisibility(View.GONE);
        // 격자는 빈 채로 두고 버튼은 못 누른다
        adapter.setData(new HashMap<>(), new HashSet<>(), new HashSet<>(), 1, "", false);
        boxGrid.setVisibility(View.VISIBLE);
        boxError.setVisibility(View.VISIBLE);
        updateButtons();
    }
}
