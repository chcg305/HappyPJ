package com.kookmin.happyproject.role;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * S-05 팀장 세그.  담당 : 아이게림
 * 1인 1표(자기 제외) · 전원이 투표하면 확정 · [다시 뽑기].
 * 팀장은 권한이 아니라 역할이라 표 순으로 줄 세우지 않는다 (F-42, Q-15).
 */
class LeaderTabView extends RoleTabView {

    private final TextView tvEmpty, tvVoteCount, tvConfirmHelp;
    private final View llVoteArea;
    private final LinearLayout llCandidates;
    private final Button btnConfirm, btnRevote;

    private Team team;
    private List<Member> members = new ArrayList<>();
    private Map<String, String> votes = new HashMap<>();
    // 투표 · 확정 · 다시 뽑기 응답이 오기 전에 또 누르지 못하게
    private boolean busy;

    LeaderTabView(Fragment fragment, ViewGroup parent) {
        super(fragment, parent, R.layout.view_role_leader);
        tvEmpty = root.findViewById(R.id.tvLeaderEmpty);
        llVoteArea = root.findViewById(R.id.llVoteArea);
        llCandidates = root.findViewById(R.id.llCandidates);
        tvVoteCount = root.findViewById(R.id.tvVoteCount);
        tvConfirmHelp = root.findViewById(R.id.tvConfirmHelp);
        btnConfirm = root.findViewById(R.id.btnConfirmLeader);
        btnRevote = root.findViewById(R.id.btnRevote);
        btnRevote.setOnClickListener(v -> askRevote());
    }

    // F-41 — loadTeam · loadMembers · loadLeaderVotes 를 차례로 읽는다
    @Override
    protected void fetch() {
        FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
            @Override
            public void onResult(Team t) {
                if (!alive()) return;
                FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
                    @Override
                    public void onResult(List<Member> ms) {
                        if (!alive()) return;
                        FirestoreRepo.get().loadLeaderVotes(teamId, new RepoCallback<Map<String, String>>() {
                            @Override
                            public void onResult(Map<String, String> vs) {
                                if (!alive()) return;
                                team = t;
                                members = ms;
                                votes = vs;
                                render();
                                showContent();
                            }

                            @Override
                            public void onError(Exception e) { failed(); }
                        });
                    }

                    @Override
                    public void onError(Exception e) { failed(); }
                });
            }

            @Override
            public void onError(Exception e) { failed(); }
        });
    }

    private void failed() {
        if (alive()) showError(R.string.role_err_load_leader, true);
    }

    private void render() {
        // F-49 — 나 혼자면 안내 카드와 빈 상태 글만
        if (members.size() <= 1) {
            tvEmpty.setVisibility(View.VISIBLE);
            llVoteArea.setVisibility(View.GONE);
            return;
        }
        tvEmpty.setVisibility(View.GONE);
        llVoteArea.setVisibility(View.VISIBLE);

        String me = myUid();
        Set<String> ids = new HashSet<>();
        for (Member m : members) ids.add(m.uid);

        // F-45 · E-12 — 지금 팀원인 투표자만, 지금 팀원이 받은 표만 센다
        Map<String, Integer> got = new HashMap<>();
        int voters = 0;
        String myVote = "";
        for (Map.Entry<String, String> e : votes.entrySet()) {
            if (!ids.contains(e.getKey()) || !ids.contains(e.getValue())) continue;
            voters++;
            Integer c = got.get(e.getValue());
            got.put(e.getValue(), c == null ? 1 : c + 1);
            if (e.getKey().equals(me)) myVote = e.getValue();
        }

        // 가장 많은 표 — 둘 이상 같으면 확정할 수 없다 (Q-16)
        int top = 0, atTop = 0;
        String topUid = "";
        for (Member m : members) {
            int v = count(got, m.uid);
            if (v > top) { top = v; atTop = 1; topUid = m.uid; }
            else if (v == top && v > 0) atTop++;
        }
        boolean uniqueTop = top > 0 && atTop == 1;

        String leaderUid = team.leaderUid == null ? "" : team.leaderUid;
        boolean hasLeader = ids.contains(leaderUid);   // 팀원에 없는 uid 면 미정으로 본다 (7.2)

        // F-42 · F-43 — 팀원 카드, loadMembers 순서 그대로
        llCandidates.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(ctx());
        int maxVotes = members.size() - 1;   // 한 사람이 받을 수 있는 가장 많은 표
        for (Member m : members) {
            View card = inf.inflate(R.layout.item_leader_candidate, llCandidates, false);
            bindCandidate(card, m, count(got, m.uid), maxVotes, me, myVote, hasLeader && m.uid.equals(leaderUid));
            llCandidates.addView(card);
        }

        tvVoteCount.setText(ctx().getString(R.string.role_vote_count, voters, members.size()));

        // F-46 — ① 전원 투표 ② 1등이 한 명 ③ 그 사람이 지금 팀장이 아님. 팀원 누구나 누를 수 있다
        boolean canConfirm = voters == members.size() && uniqueTop && !topUid.equals(leaderUid);
        btnConfirm.setEnabled(!busy && canConfirm);
        final String confirmUid = topUid;
        btnConfirm.setOnClickListener(v -> confirm(confirmUid));

        // F-47 — 보조 글
        String topName = "";
        for (Member m : members) if (m.uid.equals(topUid)) topName = m.name;
        tvConfirmHelp.setText(uniqueTop
                ? ctx().getString(R.string.role_confirm_help_named, topName)
                : ctx().getString(R.string.role_confirm_help));

        // F-48 — 팀장이 있을 때만 [다시 뽑기]
        btnRevote.setVisibility(hasLeader ? View.VISIBLE : View.GONE);
        btnRevote.setEnabled(!busy);
    }

    private void bindCandidate(View card, Member m, int v, int maxVotes, String me, String myVote, boolean isLeader) {
        Ui.bindAvatar(card.findViewById(R.id.tvAvatar), m.name, m.color);
        ((TextView) card.findViewById(R.id.tvName)).setText(markMe(m, nameWithRole(m)));
        card.findViewById(R.id.tvLeaderTag).setVisibility(isLeader ? View.VISIBLE : View.GONE);

        weight(card.findViewById(R.id.vVoteFill), v);
        weight(card.findViewById(R.id.vVoteRest), Math.max(0, maxVotes - v));
        ((TextView) card.findViewById(R.id.tvVotes)).setText(ctx().getString(R.string.role_votes, v));

        TextView tvSelf = card.findViewById(R.id.tvSelf);
        Button btnVote = card.findViewById(R.id.btnVote);
        boolean isMe = m.uid.equals(me);
        boolean isMyPick = m.uid.equals(myVote);

        tvSelf.setVisibility(isMe ? View.VISIBLE : View.GONE);     // 나 자신은 "—" 만, 버튼 없음
        btnVote.setVisibility(isMe ? View.GONE : View.VISIBLE);
        card.setSelected(isMyPick);                               // bg_card_select — primary 테두리
        if (isMyPick) {
            // "✓ 내 표" 는 Button.Tonal 모양. 내 표 하나만 거두는 기능은 없다 (F-44)
            btnVote.setBackgroundResource(R.drawable.bg_btn_tonal);
            btnVote.setText(R.string.role_btn_my_vote);
            btnVote.setOnClickListener(null);
        } else {
            btnVote.setBackgroundResource(R.drawable.bg_btn_outline);
            btnVote.setText(R.string.role_btn_vote);
            btnVote.setOnClickListener(x -> vote(m.uid));
        }
        btnVote.setEnabled(!busy);
    }

    // F-44 — 이미 다른 사람에게 줬으면 표가 옮겨 간다 (투표자 하나에 후보 하나)
    private void vote(String candidateUid) {
        setBusy(true);
        FirestoreRepo.get().voteLeader(teamId, candidateUid, afterChange());
    }

    // F-47 — leaderUid · Member.role · 대화의 "팀장확정" 소식은 setLeader 가 함께 한다. addNotice 를 따로 부르지 않는다 (두 번 남지 않게)
    private void confirm(String uid) {
        if (uid.isEmpty()) return;
        setBusy(true);
        FirestoreRepo.get().setLeader(teamId, uid, afterChange());
    }

    // F-48 — 표만 비운다. 팀장은 새로 확정할 때까지 그대로
    private void askRevote() {
        new AlertDialog.Builder(ctx())
                .setMessage(R.string.role_revote_question)
                .setPositiveButton(R.string.role_btn_revote, (d, w) -> {
                    setBusy(true);
                    FirestoreRepo.get().resetLeaderVotes(teamId, afterChange());
                })
                .setNegativeButton(R.string.role_btn_cancel, null)
                .show();
    }

    private RepoCallback<Void> afterChange() {
        return new RepoCallback<Void>() {
            @Override
            public void onResult(Void data) {
                if (!alive()) return;
                busy = false;
                load();
            }

            @Override
            public void onError(Exception e) {
                if (!alive()) return;
                busy = false;
                toastError(e);
                load();
            }
        };
    }

    private void setBusy(boolean b) {
        busy = b;
        if (team != null) render();
    }

    private static int count(Map<String, Integer> got, String uid) {
        Integer c = got.get(uid);
        return c == null ? 0 : c;
    }
}
