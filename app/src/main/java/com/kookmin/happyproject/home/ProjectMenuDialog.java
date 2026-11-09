package com.kookmin.happyproject.home;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 회전 후에도 FragmentManager가 메뉴를 복원한다 (F-45~F-47, F-49). */
public class ProjectMenuDialog extends DialogFragment {
    public static final String TAG = "projectMenu";
    public static final String REQUEST_CHANGED = "homeProjectChanged";

    private int generation;
    private View progress, empty, error, content, invite;
    private TextView errorText, inviteCode;
    private LinearLayout rows;
    private View inviteButton, settingsRow;

    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_project_menu, container, false);
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        progress = view.findViewById(R.id.progressProjectMenu);
        empty = view.findViewById(R.id.tvProjectMenuEmpty);
        error = view.findViewById(R.id.llProjectMenuError);
        content = view.findViewById(R.id.llProjectMenuContent);
        invite = view.findViewById(R.id.llProjectMenuInvite);
        errorText = view.findViewById(R.id.tvProjectMenuError);
        inviteCode = view.findViewById(R.id.tvProjectMenuInviteCode);
        rows = view.findViewById(R.id.llProjectMenuRows);
        inviteButton = view.findViewById(R.id.btnProjectMenuInvite);
        settingsRow = view.findViewById(R.id.llProjectMenuSettings);
        view.findViewById(R.id.btnRetryProjectMenu).setOnClickListener(v -> load());
    }

    @Override public void onStart() {
        super.onStart();
        Window window = requireDialog().getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(ContextCompat.getColor(requireContext(), android.R.color.transparent)));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        }
    }

    @Override public void onResume() {
        super.onResume();
        load();
    }

    @Override public void onStop() {
        generation++;
        super.onStop();
    }

    @Override public void onDestroyView() {
        generation++;
        progress = empty = error = content = invite = inviteButton = settingsRow = null;
        errorText = inviteCode = null;
        rows = null;
        super.onDestroyView();
    }

    private boolean alive(int gen) {
        return isAdded() && getView() != null && gen == generation;
    }

    private void load() {
        int gen = ++generation;
        showState(true, false, false);
        FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
            @Override public void onResult(List<Team> teams) {
                if (!alive(gen)) return;
                Map<String, Integer> memberCounts = new HashMap<>();
                if (teams.isEmpty()) { bind(teams, memberCounts); return; }
                int[] remaining = {teams.size()};
                for (Team team : teams) {
                    FirestoreRepo.get().loadMembers(team.teamId, new RepoCallback<List<Member>>() {
                        @Override public void onResult(List<Member> members) {
                            if (!alive(gen)) return;
                            memberCounts.put(team.teamId, members.size());
                            if (--remaining[0] == 0) bind(teams, memberCounts);
                        }
                        @Override public void onError(Exception e) { fail(gen, e); }
                    });
                }
            }
            @Override public void onError(Exception e) { fail(gen, e); }
        });
    }

    private void bind(List<Team> teams, Map<String, Integer> memberCounts) {
        rows.removeAllViews();
        String current = CurrentProject.get(requireContext());
        List<Team> sorted = new ArrayList<>(teams);
        sorted.sort(ProjectDisplay.teamOrder());
        invite.setVisibility(View.GONE);
        inviteButton.setOnClickListener(null);
        inviteCode.setOnClickListener(null);
        for (Team team : sorted) {
            View row = getLayoutInflater().inflate(R.layout.item_project_menu, rows, false);
            ((TextView) row.findViewById(R.id.tvMenuProjectName)).setText(team.name);
            TextView meta = row.findViewById(R.id.tvMenuProjectMeta);
            String dday = ProjectDisplay.dday(requireContext(), team.dueDate);
            SpannableString detail = new SpannableString(getString(R.string.home_menu_meta,
                    dday, memberCounts.get(team.teamId)));
            detail.setSpan(new ForegroundColorSpan(ContextCompat.getColor(requireContext(),
                    ProjectDisplay.dueColor(team.dueDate))), 0, dday.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            meta.setText(detail);
            boolean selected = team.teamId.equals(current);
            row.setSelected(selected);
            row.setBackgroundColor(ContextCompat.getColor(requireContext(),
                    selected ? R.color.primary_tint : R.color.surface));
            row.findViewById(R.id.tvMenuProjectCheck).setVisibility(selected ? View.VISIBLE : View.GONE);
            row.setOnClickListener(v -> select(team));
            rows.addView(row);
            if (selected) {
                invite.setVisibility(View.VISIBLE);
                inviteCode.setText(getString(R.string.home_invite_code, team.inviteCode));
                inviteButton.setOnClickListener(v -> share(team));
                // "복사 · 공유" 라고 적힌 줄이라 눌러도 같은 일을 한다 (F-47)
                inviteCode.setOnClickListener(v -> share(team));
                // 설정은 지금 보는 프로젝트의 것이다. extra 에는 teamId 만 넣는다 (F-48)
                settingsRow.setOnClickListener(v -> {
                    startActivity(ProjectSettingsActivity.intent(requireContext(), team.teamId));
                    dismiss();
                });
            }
        }
        showState(false, false, teams.isEmpty());
    }

    private void select(Team team) {
        if (getParentFragmentManager().isStateSaved()) return;
        boolean changed = !team.teamId.equals(CurrentProject.get(requireContext()));
        if (changed) {
            CurrentProject.set(requireContext(), team.teamId);
            // Activity 참조를 저장하지 않아 회전 후 새 몸통에도 전환을 알린다 (F-46).
            getParentFragmentManager().setFragmentResult(REQUEST_CHANGED, new Bundle());
        }
        dismiss();
    }

    private void share(Team team) {
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.invite_clip_label), team.inviteCode));
        Toast.makeText(requireContext(), R.string.home_invite_copied, Toast.LENGTH_SHORT).show();
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, getString(R.string.invite_share_text, team.name, team.inviteCode));
        startActivity(Intent.createChooser(send, getString(R.string.invite_share_title)));
    }

    private void fail(int gen, Exception e) {
        if (!alive(gen)) return;
        generation++;
        errorText.setText(Ui.errorText(requireContext(), e));
        showState(false, true, false);
    }

    private void showState(boolean loading, boolean failed, boolean isEmpty) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        error.setVisibility(failed ? View.VISIBLE : View.GONE);
        empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        content.setVisibility(!loading && !failed && !isEmpty ? View.VISIBLE : View.GONE);
    }
}
