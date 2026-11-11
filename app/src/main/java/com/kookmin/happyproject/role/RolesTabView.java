package com.kookmin.happyproject.role;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * 할당 탭 역할 섹션 (S-05 v1.5 — 팀장 투표 대신).  담당 : 아이게림
 * 팀원마다 한 줄 역할과 [자세히]. 내 것만 고칠 수 있다 — 팀장도 남의 역할은 못 고친다.
 * 프로젝트를 만든 사람이 임시 팀장이고, 팀장은 [팀장 넘기기]로 다른 팀원에게 넘긴다.
 * 팀장만 맨 위로 올리고 나머지는 팀원 순서 그대로 둔다 (순위를 매기지 않는다).
 */
class RolesTabView extends RoleTabView {

    private final LinearLayout llMembers;
    private List<Member> members = new ArrayList<>();
    // 저장 · 팀장 넘기기 응답이 오기 전에 또 누르지 못하게
    private boolean busy;

    RolesTabView(Fragment fragment, ViewGroup parent) {
        super(fragment, parent, R.layout.view_role_roles);
        llMembers = root.findViewById(R.id.llRoleMembers);
    }

    @Override
    protected void fetch() {
        FirestoreRepo.get().loadMembers(teamId, new RepoCallback<List<Member>>() {
            @Override
            public void onResult(List<Member> ms) {
                if (!alive()) return;
                members = ms;
                render();
                showContent();
            }

            @Override
            public void onError(Exception e) {
                if (alive()) showError(R.string.role_err_load_roles, true);
            }
        });
    }

    private void render() {
        String me = myUid();
        boolean hasLeader = false, iAmLeader = false;
        for (Member m : members) {
            if (Ui.isLeader(m)) {
                hasLeader = true;
                if (m.uid.equals(me)) iAmLeader = true;
            }
        }

        // 팀장만 맨 위로. 나머지는 loadMembers 순서 그대로
        List<Member> ordered = new ArrayList<>();
        for (Member m : members) if (Ui.isLeader(m)) ordered.add(m);
        for (Member m : members) if (!Ui.isLeader(m)) ordered.add(m);

        ((TextView) root.findViewById(R.id.tvRolesHint)).setText(
                iAmLeader ? R.string.role_roles_hint_leader : R.string.role_roles_hint);

        llMembers.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(ctx());
        for (Member m : ordered) {
            View row = inf.inflate(R.layout.item_role_member, llMembers, false);
            bindRow(row, m, m.uid.equals(me), iAmLeader, hasLeader);
            llMembers.addView(row);
        }
    }

    private void bindRow(View row, Member m, boolean isMe, boolean iAmLeader, boolean hasLeader) {
        boolean leader = Ui.isLeader(m);
        Ui.bindAvatar((TextView) row.findViewById(R.id.tvAvatar), m);
        ((TextView) row.findViewById(R.id.tvName)).setText(markMe(m, nz(m.name)));
        row.findViewById(R.id.tvLeaderTag).setVisibility(leader ? View.VISIBLE : View.GONE);
        row.setSelected(leader);   // bg_card_select — 팀장 줄은 primary 테두리

        EditText etSummary = row.findViewById(R.id.etSummary);
        TextView tvSummary = row.findViewById(R.id.tvSummary);
        Button btnDetail = row.findViewById(R.id.btnDetail);
        Button btnSave = row.findViewById(R.id.btnSave);
        Button btnLeader = row.findViewById(R.id.btnLeader);

        String summary = nz(m.roleName);
        if (isMe) {
            // 내 줄 — 고칠 수 있고 [저장]으로 저장한다
            etSummary.setVisibility(View.VISIBLE);
            tvSummary.setVisibility(View.GONE);
            etSummary.setText(summary);
            btnSave.setVisibility(View.VISIBLE);
            btnSave.setEnabled(!busy);
            btnSave.setOnClickListener(v -> save(m.uid, etSummary.getText().toString().trim(), nz(m.roleDetail), null));
        } else {
            // 다른 사람 줄 — 줄에서는 읽기만. 팀장은 [자세히] 시트에서 고친다 (v1.6 — 11/09 회의)
            etSummary.setVisibility(View.GONE);
            tvSummary.setVisibility(View.VISIBLE);
            tvSummary.setText(summary.isEmpty() ? ctx().getString(R.string.role_summary_empty) : summary);
            tvSummary.setTextColor(ContextCompat.getColor(ctx(), summary.isEmpty() ? R.color.muted : R.color.ink));
            btnSave.setVisibility(View.GONE);
        }
        btnDetail.setOnClickListener(v -> openDetail(m, isMe || iAmLeader, isMe ? etSummary.getText().toString() : summary));

        // 팀장은 다른 사람 줄에서 [팀장 넘기기]. 팀장이 없는 팀(예전에 만든 팀 · 팀장이 나간 팀)은 내 줄에 [팀장 맡기]
        if (iAmLeader && !isMe) {
            btnLeader.setVisibility(View.VISIBLE);
            btnLeader.setText(R.string.role_btn_pass);
            btnLeader.setOnClickListener(v -> askPass(m));
        } else if (!hasLeader && isMe) {
            btnLeader.setVisibility(View.VISIBLE);
            btnLeader.setText(R.string.role_btn_take_leader);
            btnLeader.setOnClickListener(v -> askTake(m));
        } else {
            btnLeader.setVisibility(View.GONE);
        }
        btnLeader.setEnabled(!busy);
    }

    // ───────────────────────── [자세히] 시트 ─────────────────────────

    private void openDetail(Member m, boolean canEdit, String currentSummary) {
        BottomSheetDialog dialog = new BottomSheetDialog(ctx());
        View v = LayoutInflater.from(ctx()).inflate(R.layout.sheet_role_detail, null);
        dialog.setContentView(v);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);

        Ui.bindAvatar((TextView) v.findViewById(R.id.tvAvatar), m);
        ((TextView) v.findViewById(R.id.tvName)).setText(markMe(m, nz(m.name)));
        v.findViewById(R.id.tvLeaderTag).setVisibility(Ui.isLeader(m) ? View.VISIBLE : View.GONE);

        EditText etSummary = v.findViewById(R.id.etDetailSummary);
        EditText etDetail = v.findViewById(R.id.etDetail);
        Button btnSave = v.findViewById(R.id.btnDetailSave);
        etSummary.setText(currentSummary);
        etDetail.setText(nz(m.roleDetail));

        if (canEdit) {
            btnSave.setOnClickListener(x -> {
                btnSave.setEnabled(false);
                save(m.uid, etSummary.getText().toString().trim(), etDetail.getText().toString().trim(), dialog);
            });
        } else {
            // 다른 사람 것은 읽기만 — 입력칸을 글처럼 보이게 잠근다
            readOnly(etSummary, R.string.role_summary_empty);
            readOnly(etDetail, R.string.role_detail_empty);
            btnSave.setVisibility(View.GONE);
        }
        dialog.show();
    }

    private void readOnly(EditText et, int emptyText) {
        et.setKeyListener(null);
        et.setFocusable(false);
        et.setCursorVisible(false);
        et.setBackgroundResource(R.drawable.bg_tag_muted);
        if (et.getText().length() == 0) et.setHint(emptyText);
    }

    // ───────────────────────── 저장 · 팀장 ─────────────────────────

    /** 내 역할 또는 (팀장이면) 다른 사람 역할을 저장한다. 누가 고쳐도 되는지는 저장소가 한 번 더 확인한다 (v1.6) */
    private void save(String uid, String summary, String detail, BottomSheetDialog sheet) {
        setBusy(true);
        FirestoreRepo.get().updateMemberRole(teamId, uid, summary, detail, new RepoCallback<Void>() {
            @Override
            public void onResult(Void data) {
                if (!alive()) return;
                if (sheet != null) sheet.dismiss();
                Toast.makeText(ctx(), R.string.role_saved, Toast.LENGTH_SHORT).show();
                busy = false;
                load();
            }

            @Override
            public void onError(Exception e) {
                if (!alive()) return;
                busy = false;
                toastError(e);
                if (sheet != null) sheet.findViewById(R.id.btnDetailSave).setEnabled(true);   // 입력은 그대로 둔다
                render();
            }
        });
    }

    private void askPass(Member to) {
        String name = nz(to.name);
        new AlertDialog.Builder(ctx())
                .setTitle(ctx().getString(R.string.role_pass_title, name))
                .setMessage(ctx().getString(R.string.role_pass_message, name))
                .setPositiveButton(R.string.role_btn_pass_confirm, (d, w) -> makeLeader(to.uid))
                .setNegativeButton(R.string.role_btn_cancel, null)
                .show();
    }

    private void askTake(Member me) {
        new AlertDialog.Builder(ctx())
                .setTitle(R.string.role_take_title)
                .setMessage(R.string.role_take_message)
                .setPositiveButton(R.string.role_btn_take_confirm, (d, w) -> makeLeader(me.uid))
                .setNegativeButton(R.string.role_btn_cancel, null)
                .show();
    }

    // leaderUid · 모든 팀원의 role · 대화의 "팀장확정" 소식은 setLeader 가 한 번에 바꾼다
    private void makeLeader(String uid) {
        setBusy(true);
        FirestoreRepo.get().setLeader(teamId, uid, new RepoCallback<Void>() {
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
        });
    }

    private void setBusy(boolean b) {
        busy = b;
        render();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
