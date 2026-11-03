package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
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

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.Subscription;
import com.kookmin.happyproject.model.MeetingPoll;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Notice;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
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
    private static final String STATE_MINE = "pollMine";
    private static final String STATE_MINE_LOADED = "pollMineLoaded";

    private TextView tvProjectName, tvLeaderBadge, tvHint, tvPainted, tvBestLabel, tvBest,
            tvConfirmedSub, tvFooter, tvConfirmedBand;
    private ImageView ivConfirmed;
    private View boxGrid, boxError, boxButtons;
    private ProgressBar progress;
    private Button btnSave, btnConfirm;
    private TimeGridAdapter adapter;

    private String teamId = "";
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
    public static MeetingPollFragment newInstance(String teamId) {
        MeetingPollFragment f = new MeetingPollFragment();
        Bundle b = new Bundle();
        b.putString(ARG_TEAM_ID, teamId);
        f.setArguments(b);
        return f;
    }

    /** "화-15" → "화요일 15시". 일정 탭과 같은 글을 쓰려고 밖에서도 부른다 */
    static String slotLabel(Context c, String slotKey) {
        String[] p = slotKey.split("-");
        if (p.length != 2) return slotKey;
        return c.getString(R.string.schedule_slot_format, p[0], p[1]);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 회전 전 빈 선택도 복원하여 저장소의 옛 선택으로 덮지 않는다 (F-14~F-16, F-26).
        if (savedInstanceState != null) {
            ArrayList<String> restored = savedInstanceState.getStringArrayList(STATE_MINE);
            if (restored != null) mine.addAll(restored);
            mineLoaded = savedInstanceState.getBoolean(STATE_MINE_LOADED, false);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putStringArrayList(STATE_MINE, new ArrayList<>(mine));
        outState.putBoolean(STATE_MINE_LOADED, mineLoaded);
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
        progress = view.findViewById(R.id.progressPoll);
        btnSave = view.findViewById(R.id.btnSave);
        btnConfirm = view.findViewById(R.id.btnConfirm);

        RecyclerView rvGrid = view.findViewById(R.id.rvGrid);
        rvGrid.setLayoutManager(new GridLayoutManager(getContext(), TimeGridAdapter.DAYS.length));
        adapter = new TimeGridAdapter(this::toggle);
        rvGrid.setAdapter(adapter);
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
        String best = bestSlot(countsOf(votes));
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
                // 소식은 저장소가 남기므로 이 화면은 확정된 값만 다시 읽는다 (F-32).
                reloadPoll(gen);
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

    /** 사람 수가 가장 많은 칸. 같으면 요일이 빠른 것, 그래도 같으면 이른 시각 (F-23, F-24). 아무도 없으면 null */
    private static String bestSlot(Map<String, Integer> counts) {
        String best = null;
        int bestCount = 0;
        for (String day : TimeGridAdapter.DAYS) {
            for (int h = TimeGridAdapter.FIRST_HOUR; h <= TimeGridAdapter.LAST_HOUR; h++) {
                String key = day + "-" + h;
                Integer n = counts.get(key);
                if (n != null && n > bestCount) {   // 같은 수는 먼저 본 칸을 그대로 둔다
                    best = key;
                    bestCount = n;
                }
            }
        }
        return best;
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
        boolean editable = !(confirmed && !leader);

        progress.setVisibility(View.GONE);
        boxError.setVisibility(View.GONE);
        boxGrid.setVisibility(View.VISIBLE);
        adapter.setData(counts, mine, memberCount, confirmed ? poll.confirmedSlot : "", editable);

        // F-21 안내 줄
        String hint = painted >= memberCount && memberCount > 0
                ? getString(R.string.schedule_hint_all, painted)
                : getString(R.string.schedule_hint_some, painted);
        if (leader && painted > 0 && !confirmed) hint += getString(R.string.schedule_hint_leader_suffix);
        tvHint.setText(hint);

        tvPainted.setText(paintedText(painted, memberCount));
        tvLeaderBadge.setVisibility(leader ? View.VISIBLE : View.GONE);   // F-28

        // F-23 ~ F-25 · F-34 카드
        if (confirmed) {
            ivConfirmed.setVisibility(View.VISIBLE);
            tvBestLabel.setVisibility(View.GONE);
            tvBest.setText(getString(R.string.schedule_confirmed_title, slotLabel(c, poll.confirmedSlot)));
            tvBest.setTextAppearance(R.style.Text_CardTitle);
            String sub = getString(R.string.schedule_confirmed_sub);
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
                    : leader ? R.string.schedule_footer_leader : R.string.schedule_footer_member);
            btnConfirm.setVisibility(leader ? View.VISIBLE : View.GONE);
            // 팀장 화면에서는 [일정 확정하기] 가 주인공이라 [저장하기] 를 테두리 버튼으로 낮춘다 (목업 4쪽)
            btnSave.setBackgroundResource(leader ? R.drawable.bg_btn_outline : R.drawable.bg_btn_primary);
            btnSave.setTextColor(ContextCompat.getColor(c, leader ? R.color.primary : R.color.on_primary));
        }
        updateButtons();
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
        for (String day : TimeGridAdapter.DAYS) {
            TextView t = new TextView(c);
            t.setTextAppearance(R.style.Text_Label);
            t.setGravity(Gravity.CENTER);
            t.setText(day);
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
        adapter.setData(new HashMap<>(), new HashSet<>(), 1, "", false);
        boxGrid.setVisibility(View.VISIBLE);
        boxError.setVisibility(View.VISIBLE);
        updateButtons();
    }
}
