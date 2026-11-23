package com.kookmin.happyproject.chat;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.data.RepoException;
import com.kookmin.happyproject.data.Subscription;
import com.kookmin.happyproject.model.ChatRoom;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * S-13 대화 — 프로젝트 소통을 카톡에서 분리한다 (마스터 v1.2).  담당 : 강상준
 *
 * 사람 메시지, 시스템 소식(회의 확정 · 문서 등록 · 팀장 확정), 기한 조정 카드가 시간 순서 하나로 흐른다.
 * 글만 보낸다 — 파일은 문서 탭, 일정은 일정 탭이 맡는다. 날짜 구분은 구현됐고 읽음 표시는 2차다 (F-30, F-40~F-44).
 *
 * 채팅방 (11/16, F-60~F-69) — 위의 방 줄에서 방을 고르면 아래 대화가 바뀐다. 예전부터 있던 팀 대화가 "전체" 방이고
 * 시스템 소식 · 기한 조정 카드는 전체 방에만 나온다. 그 밖의 방은 사람이 쓴 글만 흐른다.
 */
public class ChatFragment extends Fragment {

    private RecyclerView rvChat;
    private ProgressBar progress;
    private View boxEmpty, boxError;
    private TextView tvEmptyTitle, tvEmptySub, tvProjectName, tvChatConnection;
    private EditText etMessage;
    private ImageButton btnSend;
    private ChatAdapter adapter;

    private String teamId = "";
    private Team team;
    private List<Member> members = new ArrayList<>();
    private List<Message> messages = new ArrayList<>();
    private List<Notice> notices = new ArrayList<>();
    private Subscription subMessages, subNotices, subRooms;
    private final java.util.Set<String> pendingSends = new java.util.HashSet<>();

    // ── 채팅방 (11/16) ──
    private HorizontalScrollView scrollRooms;
    private LinearLayout llRooms;
    private View barInput, barJoin, btnJoinRoom;
    /** 지금 보는 방. "전체"는 빈 글자다 — 방 문서가 따로 없는 고정 방이라서 */
    private String roomId = "";
    private List<ChatRoom> rooms = new ArrayList<>();
    // 캐시 목록도 먼저 그리되, 기억해 둔 방의 부재는 서버가 확인한 뒤 판단한다 (F-68).
    private boolean roomsLoaded;
    private boolean roomsServerConfirmed;
    // 방을 옮길 때마다 1씩 올린다. 옛 방의 늦은 글 · 전송 결과가 새 방 화면을 덮지 않게 한다 (F-67)
    private int roomGen;
    // 방마다 쓰던 글. 방을 옮겨도 다른 방에 잘못 보내지 않게 따로 둔다
    private final Map<String, String> drafts = new HashMap<>();
    private boolean joining, creating;
    // 방금 만든 방. 서버 목록에서 확인될 때 이동한다. 임의로 목록에 넣으면 이미 삭제된 방이 계속 남을 수 있다
    private ChatRoom justCreated;
    // 내가 지우는 중인 방. 내가 지운 것까지 "보던 방이 지워졌어요"라고 알리지 않으려고 둔다
    private String deletingRoomId = "";
    // 방 줄을 다시 그릴 때마다가 아니라 고른 방이 바뀐 때만 그 칩으로 넘긴다
    private String scrolledToRoom;
    private AlertDialog dialog;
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
        tvChatConnection = view.findViewById(R.id.tvChatConnection);
        etMessage = view.findViewById(R.id.etMessage);
        btnSend = view.findViewById(R.id.btnSend);
        scrollRooms = view.findViewById(R.id.scrollRooms);
        llRooms = view.findViewById(R.id.llRooms);
        barInput = view.findViewById(R.id.barInput);
        barJoin = view.findViewById(R.id.barJoin);
        btnJoinRoom = view.findViewById(R.id.btnJoinRoom);
        btnJoinRoom.setOnClickListener(v -> join());
        view.findViewById(R.id.btnChatSafety).setOnClickListener(v -> {
            if (dialog != null) dialog.dismiss();
            dialog = new AlertDialog.Builder(requireContext()).setTitle(R.string.account_chat_safety_title)
                    .setMessage(R.string.account_chat_safety_body).setPositiveButton(R.string.account_close, null).create();
            dialog.show();
        });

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
        saveDraft();
        super.onStop();
        generation++;
        roomGen++;
        stopListening();
    }

    // 열려 있던 확인 창이 사라진 화면을 붙잡고 있지 않게 한다 (화면 모드를 바꾸면 화면이 다시 만들어진다)
    @Override
    public void onDestroyView() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
        // 같은 Fragment의 뷰만 다시 생겨도 새 입력칸의 빈 값이 보관한 초안을 덮지 않게 한다.
        roomsLoaded = false;
        etMessage = null;
        rvChat.setAdapter(null);
        super.onDestroyView();
    }

    private void start() {
        saveDraft();
        stopListening();
        final int gen = ++generation;
        roomGen++;
        messages = new ArrayList<>();
        notices = new ArrayList<>();
        lastCount = 0;
        joining = false;
        creating = false;
        String before = teamId;
        teamId = CurrentProject.get(requireContext());
        // 다른 프로젝트로 바뀌었으면 쓰던 글을 가져가지 않는다
        if (!teamId.equals(before)) drafts.clear();
        rooms = new ArrayList<>();
        roomsLoaded = false;
        roomsServerConfirmed = false;
        tvChatConnection.setVisibility(View.GONE);
        roomId = "";
        etMessage.setText("");
        justCreated = null;
        deletingRoomId = "";
        scrolledToRoom = null;
        scrollRooms.setVisibility(View.GONE);
        updateBars();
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
                // 방 목록이 먼저 와야 어느 방을 열지 정할 수 있다. 글 구독은 onRooms 가 건다
                subRooms = FirestoreRepo.get().listenRooms(teamId, new FirestoreRepo.RoomsCallback() {
                    @Override public void onRoomsResult(List<ChatRoom> list, boolean serverConfirmed) {
                        if (alive(gen)) onRooms(list, gen, serverConfirmed);
                    }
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
        stopRoomListening();
        if (subRooms != null) subRooms.remove();
        subRooms = null;
    }

    /** 지금 방의 글 · 소식 구독만 푼다. 방 목록 구독은 방을 옮겨도 그대로 둔다 */
    private void stopRoomListening() {
        if (subMessages != null) subMessages.remove();
        if (subNotices != null) subNotices.remove();
        subMessages = null;
        subNotices = null;
    }

    private boolean alive(int gen) {
        return isAdded() && getView() != null && gen == generation;
    }

    private boolean aliveRoom(int gen, int rg) {
        return alive(gen) && rg == roomGen;
    }

    // ── 채팅방 (11/16) ──

    private boolean inMainRoom() {
        return roomId.isEmpty();
    }

    private ChatRoom findRoom(String id) {
        for (ChatRoom r : rooms) if (r.roomId.equals(id)) return r;
        return null;
    }

    /** 방 목록이 오거나 바뀔 때마다. 처음이면 기억해 둔 방을 열고, 보던 방이 사라졌으면 전체로 옮긴다 (F-68, F-69) */
    private void onRooms(List<ChatRoom> list, int gen, boolean serverConfirmed) {
        boolean reconnected = serverConfirmed && !roomsServerConfirmed;
        roomsServerConfirmed = serverConfirmed;
        tvChatConnection.setVisibility(serverConfirmed ? View.GONE : View.VISIBLE);
        rooms = new ArrayList<>(list);
        String createdId = serverConfirmed && justCreated != null && findRoom(justCreated.roomId) != null
                ? justCreated.roomId : null;
        if (createdId != null) justCreated = null;
        if (!roomsLoaded) {
            roomsLoaded = true;
            String want = createdId != null ? createdId : ChatPrefs.lastRoom(requireContext(), teamId);
            boolean gone = serverConfirmed && !want.isEmpty() && findRoom(want) == null;
            // 화면이 되살아나며 입력칸에 남은 글은 없어진 방에 쓰던 것이다. 전체 방에 잘못 보내지 않게 비운다
            if (gone) etMessage.setText("");
            etMessage.setText(draftOf(gone ? "" : want));
            openRoom(gone ? "" : want, gen);
            return;
        }
        if (createdId != null) {
            selectRoom(createdId);
            return;
        }
        if (serverConfirmed && !inMainRoom() && findRoom(roomId) == null) {
            if (!roomId.equals(deletingRoomId)) {
                Toast.makeText(getContext(), R.string.chat_room_gone, Toast.LENGTH_SHORT).show();
            }
            drafts.remove(roomId);
            etMessage.setText(draftOf(""));
            openRoom("", gen);
            return;
        }
        renderRooms();
        updateBars();
        if (reconnected) refresh(gen);
    }

    private String draftOf(String id) {
        String d = drafts.get(id);
        return d == null ? "" : d;
    }

    /** 칩을 눌러 방을 옮긴다. 쓰던 글은 방마다 따로 둔다 */
    private void selectRoom(String id) {
        if (!roomsLoaded || id.equals(roomId)) return;
        drafts.put(roomId, etMessage.getText().toString());
        etMessage.setText(draftOf(id));
        etMessage.setSelection(etMessage.length());
        openRoom(id, generation);
    }

    /** 옛 방의 구독을 풀고 새 방의 글을 듣는다. 전체 방만 소식 · 기한 조정 카드를 함께 듣는다 (F-61) */
    private void openRoom(String id, int gen) {
        stopRoomListening();
        final int rg = ++roomGen;
        refreshRequest++;   // 옛 방에서 떠난 후속 조회를 버린다
        roomId = id;
        messages = new ArrayList<>();
        notices = new ArrayList<>();
        lastCount = 0;
        joining = false;
        ChatPrefs.setLastRoom(requireContext(), teamId, id);
        renderRooms();
        updateBars();
        updateSendButton();
        showLoading();
        RepoCallback<List<Message>> onMessages = new RepoCallback<List<Message>>() {
            @Override public void onResult(List<Message> list) { if (!aliveRoom(gen, rg)) return; messages = list; refresh(gen); }
            @Override public void onError(Exception e) { if (aliveRoom(gen, rg)) { refreshRequest++; showError(); } }
        };
        if (!id.isEmpty()) {
            subMessages = FirestoreRepo.get().listenRoomMessages(teamId, id, onMessages);
            return;
        }
        subMessages = FirestoreRepo.get().listenMessages(teamId, onMessages);
        subNotices = FirestoreRepo.get().listenNotices(teamId, new RepoCallback<List<Notice>>() {
            @Override public void onResult(List<Notice> list) { if (!aliveRoom(gen, rg)) return; notices = list; refresh(gen); }
            @Override public void onError(Exception e) { if (aliveRoom(gen, rg)) { refreshRequest++; showError(); } }
        });
    }

    /** 방 줄을 다시 그린다 — 전체 · 방들 · ＋ (F-60) */
    private void renderRooms() {
        scrollRooms.setVisibility(roomsLoaded ? View.VISIBLE : View.GONE);
        llRooms.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        View selected = addChip(inflater, getString(R.string.chat_room_main), "", null);
        for (ChatRoom r : rooms) {
            View chip = addChip(inflater, r.name, r.roomId, r);
            if (r.roomId.equals(roomId)) selected = chip;
        }
        TextView add = (TextView) inflater.inflate(R.layout.item_chat_room_chip, llRooms, false);
        add.setText(R.string.chat_room_add);
        add.setContentDescription(getString(R.string.chat_room_add_cd));
        add.setOnClickListener(v -> askNewRoom());
        llRooms.addView(add);

        if (!roomId.equals(scrolledToRoom)) {
            scrolledToRoom = roomId;
            final View target = selected;
            // 칩 자리는 그려진 뒤에야 정해진다. 기억해 둔 방이 줄 밖에 있으면 보이는 곳까지 넘긴다
            scrollRooms.post(() -> {
                // 고른 칩을 왼쪽 끝에 붙이지 않고 앞 칩이 조금 보이게 둔다. 앞에 방이 더 있다는 것을 알 수 있다
                if (getView() != null && target.getParent() == llRooms) {
                    scrollRooms.smoothScrollTo(target.getLeft() - scrollRooms.getWidth() / 3, 0);
                }
            });
        }
    }

    private View addChip(LayoutInflater inflater, String name, String id, @Nullable ChatRoom room) {
        TextView chip = (TextView) inflater.inflate(R.layout.item_chat_room_chip, llRooms, false);
        chip.setText(name);
        chip.setContentDescription(getString(R.string.chat_room_cd_format, name));
        chip.setSelected(id.equals(roomId));
        chip.setOnClickListener(v -> selectRoom(id));
        // 전체 방은 지울 수 없으니 길게 눌러도 아무 일이 없다 (F-66)
        if (room != null) chip.setOnLongClickListener(v -> { askDeleteRoom(room); return true; });
        llRooms.addView(chip);
        return chip;
    }

    /** 들어가지 않은 방에서는 입력칸 자리에 [들어가기] 를 보여 준다. 읽기는 그대로 된다 (F-64) */
    private void updateBars() {
        ChatRoom r = findRoom(roomId);
        String me = FirestoreRepo.get().currentUid();
        boolean canWrite = roomsLoaded && (inMainRoom() || (r != null && r.participantUids.contains(me)));
        barJoin.setVisibility(roomsLoaded && !canWrite ? View.VISIBLE : View.GONE);
        barInput.setVisibility(canWrite ? View.VISIBLE : View.GONE);
        btnJoinRoom.setEnabled(!joining && r != null);
    }

    private void join() {
        if (!roomsLoaded || joining || inMainRoom()) return;
        final int gen = generation, rg = roomGen;
        final String id = roomId;
        joining = true;
        updateBars();
        FirestoreRepo.get().joinRoom(teamId, id, new RepoCallback<Void>() {
            @Override
            public void onResult(Void v) {
                if (!aliveRoom(gen, rg)) return;
                joining = false;
                // 방 목록 구독이 곧 같은 값을 주지만, 그 사이에도 바로 쓸 수 있게 먼저 반영한다
                ChatRoom r = findRoom(id);
                String me = FirestoreRepo.get().currentUid();
                if (r != null && !r.participantUids.contains(me)) r.participantUids.add(me);
                updateBars();
            }

            @Override
            public void onError(Exception e) {
                if (!aliveRoom(gen, rg)) return;
                joining = false;
                updateBars();
                Toast.makeText(getContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** 방 만들기 — 이름 하나만 받는다. 다섯 개가 차 있으면 창을 열지 않고 이유를 알린다 (F-62, F-63) */
    private void askNewRoom() {
        if (!roomsLoaded || creating || (dialog != null && dialog.isShowing())) return;
        if (rooms.size() >= FirestoreRepo.MAX_ROOMS) {
            Toast.makeText(getContext(), getString(R.string.chat_room_full_format, FirestoreRepo.MAX_ROOMS), Toast.LENGTH_LONG).show();
            return;
        }
        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_chat_room, null);
        EditText etName = form.findViewById(R.id.etRoomName);
        etName.setHint(getString(R.string.chat_room_name_hint, FirestoreRepo.ROOM_NAME_MAX));
        etName.setFilters(new InputFilter[]{new InputFilter.LengthFilter(FirestoreRepo.ROOM_NAME_MAX)});
        AlertDialog d = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.chat_room_new_title)
                .setView(form)
                .setPositiveButton(R.string.chat_room_create, null)
                .setNegativeButton(R.string.chat_room_cancel, null)
                .create();
        // 이름이 비었거나 겹치면 창을 닫지 않고 알려 주려고, 누름을 창이 뜬 뒤에 직접 단다
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(getContext(), R.string.chat_room_name_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            if (nameTaken(name)) {
                Toast.makeText(getContext(), R.string.chat_room_name_dup, Toast.LENGTH_SHORT).show();
                return;
            }
            d.dismiss();
            createRoom(name);
        }));
        dialog = d;
        d.show();
    }

    /** 방 줄에서 구별이 안 되므로 같은 이름은 막는다. "전체"도 방 이름으로 쓰지 못한다 */
    private boolean nameTaken(String name) {
        if (name.equalsIgnoreCase(getString(R.string.chat_room_main))) return true;
        for (ChatRoom r : rooms) if (name.equalsIgnoreCase(r.name)) return true;
        return false;
    }

    private void createRoom(String name) {
        final int gen = generation;
        creating = true;
        FirestoreRepo.get().createRoom(teamId, name, new RepoCallback<ChatRoom>() {
            @Override
            public void onResult(ChatRoom r) {
                if (!alive(gen)) return;
                creating = false;
                if (findRoom(r.roomId) == null) justCreated = r;
                else selectRoom(r.roomId);   // 목록이 먼저 왔으면 바로 옮긴다 (F-62)
            }

            @Override
            public void onError(Exception e) {
                if (!alive(gen)) return;
                creating = false;
                Toast.makeText(getContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** 방을 길게 누르면 — 만든 사람에게만 지우기를 묻는다. 저장소도 만든 사람인지 다시 확인한다 (F-65) */
    private void askDeleteRoom(ChatRoom room) {
        if (dialog != null && dialog.isShowing()) return;
        if (!FirestoreRepo.get().currentUid().equals(room.creatorUid)) {
            Toast.makeText(getContext(), R.string.chat_room_delete_not_mine, Toast.LENGTH_SHORT).show();
            return;
        }
        dialog = new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.chat_room_delete_title_format, room.name))
                .setMessage(R.string.chat_room_delete_message)
                .setPositiveButton(R.string.chat_room_delete, (d, w) -> deleteRoom(room))
                .setNegativeButton(R.string.chat_room_cancel, null)
                .show();
    }

    private void deleteRoom(ChatRoom room) {
        final int gen = generation;
        deletingRoomId = room.roomId;
        FirestoreRepo.get().deleteRoom(teamId, room.roomId, new RepoCallback<Void>() {
            @Override
            public void onResult(Void v) {
                if (!alive(gen)) return;
                Toast.makeText(getContext(), R.string.chat_room_deleted, Toast.LENGTH_SHORT).show();
                // 방 목록 구독이 방 줄에서 빼고, 보던 방이었으면 전체로 옮긴다 (onRooms)
            }

            @Override
            public void onError(Exception e) {
                if (!alive(gen)) return;
                if (room.roomId.equals(deletingRoomId)) deletingRoomId = "";
                Toast.makeText(getContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private boolean currentRefresh(int gen, int request) {
        return alive(gen) && request == refreshRequest;
    }

    /** 소식 변경마다 요청·업무를 함께 읽되 마지막 요청만 반영한다 (F-07b, F-08, F-12). */
    private void refresh(int gen) {
        if (!alive(gen)) return;
        final int request = ++refreshRequest;
        // 그 밖의 방에는 소식 · 기한 조정 카드가 없으니 업무 · 요청을 읽지 않고 글만 그린다 (F-61)
        if (!inMainRoom()) {
            render(new ArrayList<>(), new ArrayList<>());
            return;
        }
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

    private void saveDraft() {
        if (roomsLoaded && etMessage != null) drafts.put(roomId, etMessage.getText().toString());
    }

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        if (state == null) return;
        teamId = state.getString("draftTeam", "");
        Bundle saved = state.getBundle("roomDrafts");
        if (saved != null) for (String key : saved.keySet()) drafts.put(key, saved.getString(key, ""));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        saveDraft();
        state.putString("draftTeam", teamId);
        Bundle saved = new Bundle();
        for (Map.Entry<String, String> entry : drafts.entrySet()) saved.putString(entry.getKey(), entry.getValue());
        state.putBundle("roomDrafts", saved);
        super.onSaveInstanceState(state);
    }

    private void send() {
        final String room = roomId, project = teamId;
        final String key = project + "/" + room;
        final String sentText = etMessage.getText().toString();
        String body = sentText.trim();
        ChatRoom selected = findRoom(room);
        if (!roomsLoaded || project.isEmpty() || body.isEmpty() || pendingSends.contains(key)) return;
        if (!room.isEmpty() && (selected == null || !selected.participantUids.contains(FirestoreRepo.get().currentUid()))) return;
        pendingSends.add(key);
        updateSendButton();
        RepoCallback<Message> cb = new RepoCallback<Message>() {
            @Override public void onResult(Message m) {
                pendingSends.remove(key);
                if (!project.equals(teamId)) return;
                if (sentText.equals(drafts.get(room))) drafts.remove(room);
                if (!isAdded() || getView() == null) return;
                if (roomsLoaded && room.equals(roomId) && sentText.equals(etMessage.getText().toString())) etMessage.setText("");
                updateSendButton();
            }
            @Override public void onError(Exception e) {
                pendingSends.remove(key);
                if (!isAdded() || getView() == null || !project.equals(teamId)) return;
                boolean known = e instanceof RepoException && ((RepoException) e).messageRes != R.string.err_unknown;
                Toast.makeText(getContext(), known ? Ui.errorText(requireContext(), e) : getString(R.string.chat_send_failed), Toast.LENGTH_SHORT).show();
                updateSendButton();
            }
        };
        if (room.isEmpty()) FirestoreRepo.get().sendMessage(project, body, cb);
        else FirestoreRepo.get().sendRoomMessage(project, room, body, cb);
    }

    private void updateSendButton() {
        btnSend.setEnabled(roomsLoaded && !pendingSends.contains(teamId + "/" + roomId) && !teamId.isEmpty()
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
        tvEmptySub.setText(inMainRoom() ? R.string.chat_empty_sub : R.string.chat_room_empty_sub);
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
