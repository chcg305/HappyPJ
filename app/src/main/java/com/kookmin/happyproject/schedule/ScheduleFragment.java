package com.kookmin.happyproject.schedule;

import android.content.Context;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.MeetingPoll;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * S-06 일정 — 다음 회의와 이번 주 마감.  담당 : 망다흐바야르
 * 스펙: docs/02_담당/망다흐바야르/일정.md
 *
 * 읽기만 하는 화면이다. 칠하기 · 확정은 [회의 시간 맞추기] 로 여는 S-07 이 맡는다.
 */
public class ScheduleFragment extends Fragment {

    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private TextView tvProjectName, tvNoProject, tvNextSlot, tvNextSub, tvWeekEmpty;
    private View boxContent, boxNext, boxError;
    private ProgressBar progressNext, progressWeek;
    private RecyclerView rvWeek;
    private Button btnPoll, btnDecide;
    private boolean leader;
    private boolean pendingPollDecide;
    private ScheduleRowAdapter adapter;
    // 프로젝트 일정 카드 · 날짜 줄 · 다음 마감 (11/04 보강, F-39~F-45)
    private ScheduleOverview overview;
    private List<Task> lastTasks = new ArrayList<>();
    private List<Member> lastMembers = new ArrayList<>();
    private String lastSlot = "";
    // 7칸 격자에서 고른 날(그날 0시 ms). -1 이면 이번 주 전체
    private long selectedDay = -1;
    private int monthOffset = 0;
    private ScheduleMonth month;
    private TextView tvListLabel;

    private String teamId = "";
    private MeetingPoll poll;
    private boolean creating;
    private String pendingPollTeamId;
    private FragmentManager.OnBackStackChangedListener pollBackStackListener;
    // 시작할 때마다 1씩 올린다. 이전 시작의 늦은 콜백이 새 화면을 덮어쓰지 않게 한다
    private int generation;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_schedule, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        tvProjectName = view.findViewById(R.id.tvProjectName);
        tvNoProject = view.findViewById(R.id.tvNoProject);
        tvNextSlot = view.findViewById(R.id.tvNextSlot);
        tvNextSub = view.findViewById(R.id.tvNextSub);
        tvWeekEmpty = view.findViewById(R.id.tvWeekEmpty);
        boxContent = view.findViewById(R.id.boxContent);
        boxNext = view.findViewById(R.id.boxNext);
        boxError = view.findViewById(R.id.boxError);
        progressNext = view.findViewById(R.id.progressNext);
        progressWeek = view.findViewById(R.id.progressWeek);
        rvWeek = view.findViewById(R.id.rvWeek);
        tvListLabel = view.findViewById(R.id.tvListLabel);
        month = new ScheduleMonth(view, new ScheduleMonth.Listener() {
            @Override
            public void onDayPick(long dayStart) {
                selectedDay = dayStart;
                renderDays();
                renderWeek(lastTasks, lastMembers);
            }

            @Override
            public void onMonthMove(int delta) {
                monthOffset += delta;
                renderDays();
            }
        });
        btnPoll = view.findViewById(R.id.btnPoll);
        btnDecide = view.findViewById(R.id.btnDecide);

        rvWeek.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new ScheduleRowAdapter();
        rvWeek.setAdapter(adapter);
        overview = new ScheduleOverview(view);

        btnPoll.setOnClickListener(v -> openPoll());
        btnDecide.setOnClickListener(v -> launchPoll(true));
        view.findViewById(R.id.btnRetry).setOnClickListener(v -> start());

        // S-07 을 닫고 돌아오면 onStart 가 다시 불리지 않으므로 여기서 다시 읽는다 (F-12)
        pollBackStackListener = () -> {
            if (isAdded() && getView() != null && getChildFragmentManager().getBackStackEntryCount() == 0) start();
        };
        getChildFragmentManager().addOnBackStackChangedListener(pollBackStackListener);
    }

    // 확정하고 돌아오면 "다음 회의" 가 바로 바뀌어 있어야 하므로 돌아올 때마다 다시 읽는다 (F-12)
    @Override
    public void onStart() {
        super.onStart();
        start();
    }

    @Override
    public void onResume() {
        super.onResume();
        // 상태 저장 뒤의 진입 요청은 같은 팀 화면으로 돌아왔을 때만 연다 (F-11, F-11b).
        if (pendingPollTeamId != null) {
            if (pendingPollTeamId.equals(teamId)
                    && teamId.equals(CurrentProject.get(requireContext()))) launchPoll(pendingPollDecide);
            else pendingPollTeamId = null;
        }
    }

    @Override
    public void onDestroyView() {
        // 뷰 재생성 때 복귀 조회 리스너가 중복으로 남지 않게 한다 (F-12).
        if (pollBackStackListener != null) getChildFragmentManager().removeOnBackStackChangedListener(pollBackStackListener);
        pollBackStackListener = null;
        pendingPollTeamId = null;
        super.onDestroyView();
    }

    @Override
    public void onStop() {
        super.onStop();
        generation++;
    }

    // ── 읽기 (F-01) ──

    private void start() {
        final int gen = ++generation;
        creating = false;
        teamId = CurrentProject.get(requireContext());
        if (teamId.isEmpty()) {
            showNoProject();
            return;
        }
        showLoading();
        FirestoreRepo repo = FirestoreRepo.get();
        repo.loadTeam(teamId, new RepoCallback<Team>() {
            @Override
            public void onResult(Team team) {
                if (!alive(gen)) return;
                tvProjectName.setText(team.name);
                leader = !team.leaderUid.isEmpty() && team.leaderUid.equals(FirestoreRepo.get().currentUid());
                repo.loadMembers(teamId, new RepoCallback<List<Member>>() {
                    @Override
                    public void onResult(List<Member> members) {
                        if (!alive(gen)) return;
                        repo.loadTasks(teamId, new RepoCallback<List<Task>>() {
                            @Override
                            public void onResult(List<Task> tasks) {
                                if (!alive(gen)) return;
                                lastTasks = tasks;
                                lastMembers = members;
                                overview.bindProject(team, tasks);
                                renderWeek(tasks, members);
                                renderDays();
                                loadMeeting(gen, members);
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

            @Override
            public void onError(Exception e) {
                if (alive(gen)) showError();
            }
        });
    }

    private void loadMeeting(int gen, List<Member> members) {
        FirestoreRepo.get().loadPoll(teamId, new RepoCallback<MeetingPoll>() {
            @Override
            public void onResult(MeetingPoll p) {
                if (!alive(gen)) return;
                poll = p;
                if (p == null) {   // 투표가 아직 없다 (F-11a)
                    renderNext(null, members);
                    return;
                }
                FirestoreRepo.get().loadVotes(teamId, p.pollId, new RepoCallback<Map<String, List<String>>>() {
                    @Override
                    public void onResult(Map<String, List<String>> votes) {
                        if (alive(gen)) renderNext(votes, members);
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

    private boolean alive(int gen) {
        return isAdded() && getView() != null && gen == generation;
    }

    // ── 다음 회의 카드 (F-02 ~ F-05, F-11a) ──

    private void renderNext(@Nullable Map<String, List<String>> votes, List<Member> members) {
        progressNext.setVisibility(View.GONE);
        boxNext.setVisibility(View.VISIBLE);
        btnPoll.setEnabled(true);
        // 투표가 생긴 뒤에만 팀장에게 칠하기와 확정을 나눠 보여 준다. 확정할 투표가 아직 없기 때문이다
        boolean split = leader && poll != null;
        btnDecide.setVisibility(split ? View.VISIBLE : View.GONE);
        btnDecide.setEnabled(true);
        btnPoll.setText(poll == null ? R.string.schedule_btn_poll_start
                : split ? R.string.schedule_btn_paint : R.string.schedule_card_title);

        String slot = poll == null || poll.confirmedSlot == null ? "" : poll.confirmedSlot;
        // 회의 점은 확정 칸이 있어야 찍히므로 회의를 읽은 뒤에 격자를 다시 그린다 (F-43)
        lastSlot = slot;
        renderDays();
        if (slot.isEmpty()) {
            tvNextSlot.setText(R.string.schedule_next_none);
            tvNextSlot.setTextAppearance(R.style.Text_Body);
            tvNextSub.setVisibility(View.GONE);
            return;
        }
        tvNextSlot.setText(MeetingPollFragment.slotLabel(requireContext(), slot));
        tvNextSlot.setTextAppearance(R.style.Text_ScreenTitle);

        String date = nextDateOf(requireContext(), slot);
        int n = 0;
        if (votes != null) for (List<String> s : votes.values()) if (s.contains(slot)) n++;
        String sub;
        if (n == 0) sub = date;
        else if (n >= members.size()) sub = getString(R.string.schedule_next_sub_all, date, n);
        else sub = getString(R.string.schedule_next_sub_some, date, n);
        tvNextSub.setText(sub);
        tvNextSub.setVisibility(View.VISIBLE);
    }

    /** 오늘부터 7일 안에 오는 그 요일의 날짜. 오늘이 그 요일이면 오늘. 시각이 지났는지는 보지 않는다 (F-03, Q-10) */
    static String nextDateOf(Context context, String slotKey) {
        int diff = ScheduleOverview.daysUntilSlot(slotKey);
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, diff);
        String date = DateFormat.format(context.getString(R.string.date_format_md), c.getTime()).toString();
        // 날짜만 보고 남은 날을 세지 않아도 되게 오늘 · 내일 · 모레 · n일 뒤를 붙인다 (F-42)
        return context.getString(R.string.schedule_date_rel, date, ScheduleOverview.relativeDay(context, diff));
    }

    // ── 이번 주 마감 (F-06 ~ F-10) ──

    /** 마감 달력. 칸을 누르면 그날로 거르고, 같은 칸을 다시 누르면 이번 주로 돌아간다. ‹ › 는 달을 옮긴다 */
    private void renderDays() {
        if (!isAdded() || month == null) return;
        long today = startOfToday();
        long meetingDay = lastSlot.isEmpty() ? -1
                : today + ScheduleOverview.daysUntilSlot(lastSlot) * DAY_MS;
        month.bind(lastTasks, FirestoreRepo.get().currentUid(), meetingDay, selectedDay, monthOffset, today);
    }

    private void renderWeek(List<Task> tasks, List<Member> members) {
        long today = startOfToday();
        long limit = today + 8 * DAY_MS;   // 오늘부터 7일 뒤의 하루 끝까지
        boolean filtered = selectedDay >= 0;
        tvListLabel.setText(filtered ? getString(R.string.schedule_list_day,
                Ui.formatKo(getString(R.string.schedule_due_long), new java.util.Date(selectedDay)))
                : getString(R.string.schedule_list_week));
        List<Task> onTime = new ArrayList<>(), late = new ArrayList<>();
        for (Task t : tasks) {
            if ("완료".equals(t.status) || t.dueDate == null) continue;
            // 하루를 골랐으면 그날만 (이번 주 밖의 날도 된다), 아니면 이번 주와 늦어진 일
            if (!filtered && t.dueDate.toDate().getTime() >= limit) continue;
            if (filtered) {
                long ms = t.dueDate.toDate().getTime();
                if (ms < selectedDay || ms >= selectedDay + DAY_MS) continue;
            }
            // 기한 지난 미완료는 넣는다 (계약 5절)
            if (ScheduleRowAdapter.isLate(t, today)) late.add(t);
            else onTime.add(t);
        }
        // 늦어지지 않은 일을 먼저, 늦어진 일을 아래에. 각각 기한 이른 순 (F-09, 목업 순서)
        Collections.sort(onTime, (a, b) -> a.dueDate.compareTo(b.dueDate));
        Collections.sort(late, (a, b) -> a.dueDate.compareTo(b.dueDate));
        List<Task> rows = new ArrayList<>(onTime);
        rows.addAll(late);

        progressWeek.setVisibility(View.GONE);
        adapter.setShowDate(!filtered);
        adapter.setMine(FirestoreRepo.get().currentUid(), teamId);
        adapter.setData(rows, tasks, members, today);
        rvWeek.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
        tvWeekEmpty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        tvWeekEmpty.setText(filtered ? R.string.schedule_day_empty : R.string.schedule_week_empty);
        // 하루를 거르는 중에는 "다음 마감" 을 보이지 않는다. 그날이 빈 것이지 이번 주가 빈 것이 아니다
        overview.bindLater(tasks, members, today, limit, rows.isEmpty() && !filtered);
    }

    private static long startOfToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    // ── S-07 열기 (F-11, F-11b) ──

    private void openPoll() {
        if (poll != null) {
            launchPoll(false);
            return;
        }
        if (creating) return;
        final int gen = generation;
        creating = true;
        btnPoll.setEnabled(false);
        // 이미 있으면 저장소가 그것을 돌려주므로 두 사람이 동시에 눌러도 투표는 하나다 (E-6a)
        FirestoreRepo.get().createPoll(teamId, getString(R.string.schedule_poll_title_default), new RepoCallback<MeetingPoll>() {
            @Override
            public void onResult(MeetingPoll p) {
                if (!alive(gen)) return;
                creating = false;
                poll = p;
                btnPoll.setEnabled(true);
                launchPoll(false);
            }

            @Override
            public void onError(Exception e) {
                if (!alive(gen)) return;
                creating = false;
                btnPoll.setEnabled(true);
                Toast.makeText(getContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_SHORT).show();   // F-38
            }
        });
    }

    /**
     * 팀장 대행이 채택한 자식 Fragment 진입으로 teamId만 넘긴다 (11/03 결정, F-11).
     */
    private void launchPoll(boolean decide) {
        // 저장된 상태에 commit 하면 예외가 나므로 onResume까지 미룬다 (F-11, F-11b).
        if (!isAdded() || getView() == null) return;
        if (getChildFragmentManager().isStateSaved()) {
            pendingPollTeamId = teamId;
            pendingPollDecide = decide;
            return;
        }
        pendingPollTeamId = null;
        if (getChildFragmentManager().findFragmentById(R.id.pollContainer) != null) return;
        getChildFragmentManager().beginTransaction()
                .replace(R.id.pollContainer, MeetingPollFragment.newInstance(teamId, decide))
                .addToBackStack(null)
                .commit();
    }

    // ── 네 가지 상태 (스펙 3.2) ──

    private void showLoading() {
        tvNoProject.setVisibility(View.GONE);
        boxError.setVisibility(View.GONE);
        boxContent.setVisibility(View.VISIBLE);
        boxNext.setVisibility(View.INVISIBLE);
        progressNext.setVisibility(View.VISIBLE);
        rvWeek.setVisibility(View.GONE);
        tvWeekEmpty.setVisibility(View.GONE);
        progressWeek.setVisibility(View.VISIBLE);
        btnPoll.setEnabled(false);
        btnDecide.setEnabled(false);
        overview.hide();
    }

    private void showNoProject() {
        tvProjectName.setText("");
        boxContent.setVisibility(View.GONE);
        boxError.setVisibility(View.GONE);
        tvNoProject.setVisibility(View.VISIBLE);
    }

    private void showError() {
        boxContent.setVisibility(View.GONE);
        tvNoProject.setVisibility(View.GONE);
        boxError.setVisibility(View.VISIBLE);
    }
}
