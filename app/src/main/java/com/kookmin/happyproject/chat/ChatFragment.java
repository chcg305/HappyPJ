package com.kookmin.happyproject.chat;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.Subscription;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Message;
import com.kookmin.happyproject.model.Notice;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * S-13 대화 — 프로젝트 소통을 카톡에서 분리한다 (마스터 v1.2).  담당 : 강상준
 *
 * 사람 메시지, 시스템 소식(회의 확정 · 문서 등록 · 팀장 확정), 기한 조정 카드가 시간 순서 하나로 흐른다.
 * 글만 보낸다 — 파일은 문서 탭, 일정은 일정 탭이 맡는다. 날짜 구분은 구현됐고 읽음 표시는 2차다 (F-30, F-40~F-44).
 */
public class ChatFragment extends Fragment {

    private RecyclerView rvChat;
    private ProgressBar progress;
    private View boxEmpty, boxError;
    private TextView tvEmptyTitle, tvEmptySub, tvProjectName;
    private EditText etMessage;
    private ImageButton btnSend;
    private ChatAdapter adapter;

    private String teamId = "";
    private Team team;
    private List<Member> members = new ArrayList<>();
    private List<Message> messages = new ArrayList<>();
    private List<Notice> notices = new ArrayList<>();
    private Subscription subMessages, subNotices;
    private boolean sending;
    // 마지막으로 그린 메시지 · 소식 · 카드 수. 날짜 줄을 뺀 값이라 adapter.getItemCount() 와 다르다 (F-32)
    private int lastCount;
    // 시작할 때마다 1씩 올린다. 이전 시작의 늦은 콜백이 onStop 뒤에 구독을 다시 붙이지 않게 한다
    private int generation;
    // 같은 화면에서 겹친 후속 조회도 마지막 요청만 그린다 (F-07b).
    private int refreshRequest;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_chat, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        rvChat = view.findViewById(R.id.rvChat);
        progress = view.findViewById(R.id.progressChat);
        boxEmpty = view.findViewById(R.id.boxEmpty);
        boxError = view.findViewById(R.id.boxError);
        tvEmptyTitle = view.findViewById(R.id.tvEmptyTitle);
        tvEmptySub = view.findViewById(R.id.tvEmptySub);
        tvProjectName = view.findViewById(R.id.tvProjectName);
        etMessage = view.findViewById(R.id.etMessage);
        btnSend = view.findViewById(R.id.btnSend);

        LinearLayoutManager lm = new LinearLayoutManager(getContext());
        lm.setStackFromEnd(true);   // 메신저처럼 최신 메시지가 아래에 붙어 있게
        rvChat.setLayoutManager(lm);
        adapter = new ChatAdapter(this::ack);
        rvChat.setAdapter(adapter);

        etMessage.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { updateSendButton(); }
        });
        btnSend.setOnClickListener(v -> send());
        view.findViewById(R.id.btnRetry).setOnClickListener(v -> start());
    }

    @Override
    public void onStart() {
        super.onStart();
        start();
    }

    // 화면이 안 보이는 동안에도 콜백이 오면 이미 사라진 뷰를 건드려 앱이 죽는다 (AGENTS 9절)
    @Override
    public void onStop() {
        super.onStop();
        generation++;
        stopListening();
    }

    private void start() {
        stopListening();
        final int gen = ++generation;
        messages = new ArrayList<>();
        notices = new ArrayList<>();
        lastCount = 0;
        sending = false;
        teamId = CurrentProject.get(requireContext());
        updateSendButton();
        if (teamId.isEmpty()) {
            showNoProject();
            return;
        }
        showLoading();
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override
            public void onResult(Team t) {
                if (!alive(gen)) return;
                team = t;
                tvProjectName.setText(t.name);
                loadMembersThenListen(gen);
            }

            @Override
            public void onError(Exception e) {
                if (alive(gen)) showError();
            }
        });
    }

    private void loadMembersThenListen(int gen) {
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override
            public void onResult(List<Member> ms) {
                if (!alive(gen)) return;
                members = ms;
                subMessages = FirestoreRepo.get().listenMessages(teamId, new RepoCallback<List<Message>>() {
                    @Override public void onResult(List<Message> list) { if (!alive(gen)) return; messages = list; refresh(gen); }
                    @Override public void onError(Exception e) { if (alive(gen)) { refreshRequest++; showError(); } }
                });
                subNotices = FirestoreRepo.get().listenNotices(teamId, new RepoCallback<List<Notice>>() {
                    @Override public void onResult(List<Notice> list) { if (!alive(gen)) return; notices = list; refresh(gen); }
                    @Override public void onError(Exception e) { if (alive(gen)) { refreshRequest++; showError(); } }
                });
            }

            @Override
            public void onError(Exception e) {
                if (alive(gen)) { refreshRequest++; showError(); }
            }
        });
    }

    private void stopListening() {
        if (subMessages != null) subMessages.remove();
        if (subNotices != null) subNotices.remove();
        subMessages = null;
        subNotices = null;
    }

    private boolean alive(int gen) {
        return isAdded() && getView() != null && gen == generation;
    }

    private boolean currentRefresh(int gen, int request) {
        return alive(gen) && request == refreshRequest;
    }

    /** 소식 변경마다 요청·업무를 함께 읽되 마지막 요청만 반영한다 (F-07b, F-08, F-12). */
    private void refresh(int gen) {
        if (!alive(gen)) return;
        final int request = ++refreshRequest;
        FirestoreRepo.get().loadDelayRequests(teamId, new RepoCallback<List<DelayRequest>>() {
            @Override
            public void onResult(List<DelayRequest> delays) {
                // 탭 복귀 전 응답과 같은 세대의 옛 요청을 모두 버린다 (F-07b).
                if (!currentRefresh(gen, request)) return;
                FirestoreRepo.get().loadTasks(teamId, new RepoCallback<List<Task>>() {
                    @Override
                    public void onResult(List<Task> tasks) {
                        if (currentRefresh(gen, request)) render(delays, tasks);
                    }

                    @Override
                    public void onError(Exception e) {
                        if (currentRefresh(gen, request)) showError();
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                if (currentRefresh(gen, request)) showError();
            }
        });
    }

    private void render(List<DelayRequest> delays, List<Task> tasks) {
        String me = FirestoreRepo.get().currentUid();
        List<ChatItem> items = new ArrayList<>();
        for (Message m : messages) items.add(ChatItem.of(m, me));
        for (Notice n : notices) {
            // 기한 조정은 아래에서 카드로 따로 그린다. 같은 일을 두 줄로 보이지 않게 소식 줄은 뺀다
            if (!"지연요청".equals(n.type)) items.add(ChatItem.of(n));
        }
        for (DelayRequest d : delays) {
            if (canSee(d, me)) items.add(ChatItem.of(d));
        }
        Collections.sort(items, (a, b) -> a.at.compareTo(b.at));
        // 날짜 줄은 "줄이 늘어났나"(F-05)에 세지 않으므로 끼워 넣기 전에 센다 (F-32)
        int count = items.size();
        boolean grew = count > lastCount;
        lastCount = count;

        List<ChatItem> withDates = new ArrayList<>();
        String lastDay = null;
        for (ChatItem it : items) {
            String day = dayKey(it.at);
            if (!day.equals(lastDay)) {
                withDates.add(ChatItem.date(it.at));   // 날짜가 바뀌는 곳마다 하나. 첫 줄 위에도 (F-30)
                lastDay = day;
            }
            withDates.add(it);
        }
        // 같은 사람이 이어 보낸 말은 아바타 · 이름을 숨긴다. 사이에 날짜 줄이 끼면 다시 보여 준다 (F-06, F-33)
        for (int i = 1; i < withDates.size(); i++) {
            ChatItem prev = withDates.get(i - 1), cur = withDates.get(i);
            cur.continued = cur.type == ChatItem.OTHER && prev.type == ChatItem.OTHER
                    && prev.senderUid().equals(cur.senderUid());
        }

        adapter.setData(withDates, members, tasks, me);
        if (items.isEmpty()) showEmpty();
        else showContent();
        if (grew) rvChat.scrollToPosition(withDates.size() - 1);
    }

    /** 기기 시간대의 날짜 하나를 "2026-10-12" 꼴로. 자정이 경계다 (F-30) */
    private static String dayKey(com.google.firebase.Timestamp at) {
        Calendar c = Calendar.getInstance();
        c.setTime(at.toDate());
        return c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
    }

    /** "팀장에게만" 보낸 요청은 팀장과 보낸 사람만 본다 (기한 조정 scope) */
    private boolean canSee(DelayRequest d, String me) {
        if (!"팀장에게만".equals(d.scope)) return true;
        return me.equals(d.requesterUid) || (team != null && me.equals(team.leaderUid));
    }

    private void ack(DelayRequest d) {
        final int gen = generation;
        FirestoreRepo.get().ackDelayRequest(teamId, d.reqId, new RepoCallback<Void>() {
            @Override public void onResult(Void v) { /* 소식 구독이 다시 그린다 */ }
            @Override public void onError(Exception e) {
                if (!alive(gen)) return;
                Toast.makeText(getContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_SHORT).show();
                refresh(gen);
            }
        });
    }

    private void send() {
        final int gen = generation;
        final String sentText = etMessage.getText().toString();
        String body = sentText.trim();
        if (body.isEmpty() || sending) return;
        sending = true;
        updateSendButton();
        FirestoreRepo.get().sendMessage(teamId, body, new RepoCallback<Message>() {
            @Override
            public void onResult(Message m) {
                if (!alive(gen)) return;
                sending = false;
                // 전송 중 새로 쓴 글은 지우지 않는다 (F-16).
                if (etMessage.getText().toString().equals(sentText)) etMessage.setText("");
                updateSendButton();
            }

            @Override
            public void onError(Exception e) {
                if (!alive(gen)) return;
                sending = false;
                // 쓴 글은 지우지 않는다. 다시 누르기만 하면 되도록
                updateSendButton();
                Toast.makeText(getContext(), R.string.chat_send_failed, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateSendButton() {
        btnSend.setEnabled(!sending && !teamId.isEmpty()
                && etMessage.getText().toString().trim().length() > 0);
    }

    // ── 네 가지 상태 (마스터 6.1) ──

    private void showLoading() {
        progress.setVisibility(View.VISIBLE);
        rvChat.setVisibility(View.GONE);
        boxEmpty.setVisibility(View.GONE);
        boxError.setVisibility(View.GONE);
    }

    private void showContent() {
        progress.setVisibility(View.GONE);
        rvChat.setVisibility(View.VISIBLE);
        boxEmpty.setVisibility(View.GONE);
        boxError.setVisibility(View.GONE);
        etMessage.setEnabled(true);
    }

    private void showEmpty() {
        progress.setVisibility(View.GONE);
        rvChat.setVisibility(View.GONE);
        boxError.setVisibility(View.GONE);
        boxEmpty.setVisibility(View.VISIBLE);
        tvEmptyTitle.setText(R.string.chat_empty_title);
        tvEmptySub.setText(R.string.chat_empty_sub);
        etMessage.setEnabled(true);
    }

    private void showNoProject() {
        showEmpty();
        tvProjectName.setText("");
        tvEmptyTitle.setText(R.string.chat_no_project_title);
        tvEmptySub.setText(R.string.chat_no_project_sub);
        etMessage.setEnabled(false);
        updateSendButton();
    }

    private void showError() {
        progress.setVisibility(View.GONE);
        rvChat.setVisibility(View.GONE);
        boxEmpty.setVisibility(View.GONE);
        boxError.setVisibility(View.VISIBLE);
    }
}
