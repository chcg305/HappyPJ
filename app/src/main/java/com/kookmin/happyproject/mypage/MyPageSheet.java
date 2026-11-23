package com.kookmin.happyproject.mypage;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.ImageView;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 마이페이지.  담당 : 망다흐바야르
 * 설정 시트 맨 위 "내 정보" 줄에서 연다. 내가 속한 모든 프로젝트를 한 번에 모아
 *  ① 나(아바타 · 이름 · 이메일) ② 숫자 넷(참여 · 해야 할 일 · 끝낸 일 · 마감 지남)
 *  ③ 내 프로젝트(누르면 그 프로젝트로 바꾼다) ④ 다가오는 내 마감 5개 ⑤ 내가 보낸 기한 조정 요청 3개
 *  ⑥ 계정 관리(프로필 사진 · 이름 바꾸기 · 비밀번호 바꾸기) 를 보여 준다. 사진 · 비밀번호는 MyPageAccount.
 * 읽기만 한다 — 저장소(data/)에 새 메서드를 더하지 않고 이미 있는 load* 만 부른다.
 * Activity 가 아니라 전체 화면 DialogFragment 라서 AndroidManifest 를 고치지 않는다.
 */
public class MyPageSheet extends DialogFragment {

    public static final String TAG = "myPage";
    private static final int DUE_MAX = 5;
    private static final int DELAY_MAX = 3;

    /** 설정 시트에서 부른다. 이미 떠 있으면 또 띄우지 않는다 */
    public static void show(FragmentManager fm) {
        if (fm.isStateSaved() || fm.findFragmentByTag(TAG) != null) return;
        new MyPageSheet().show(fm, TAG);
    }

    /** 한 프로젝트에서 모은 것 */
    private static final class TeamData {
        Team team;
        Member me;
        List<Task> tasks = new ArrayList<>();
        List<DelayRequest> delays = new ArrayList<>();
    }

    private View root;
    private String uid;
    private int photoGeneration;
    private boolean photoSaving;
    private int generation;   // 다시 불러오는 사이에 늦게 온 옛 응답을 버린다
    private final List<String> teamIds = new ArrayList<>();   // 이름 바꾸기가 모든 프로젝트에 돈다
    private String shownName = "";
    private String shownColor;
    private AlertDialog dialog;   // 지금 떠 있는 작은 창. 화면이 닫힐 때 같이 닫는다
    // 프로필 바꾸기 창에서 고른 것. [저장]을 눌러야 모든 프로젝트에 올라간다
    @Nullable private Bitmap pendingBitmap;
    private int pendingIndex = -1;          // 캐릭터 번호. 내 사진이면 -1
    private boolean pendingRemove;          // 기본(이름 첫 글자)으로
    private boolean pendingChosen;
    @Nullable private View avatarForm;      // 열려 있는 프로필 바꾸기 창의 내용
    private ActivityResultLauncher<PickVisualMediaRequest> photoPicker;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(STYLE_NO_TITLE, 0);
        // 안드로이드 사진 선택기 — 저장소 권한 없이 사진 한 장만 받는다
        photoPicker = registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
            if (uri == null || !isAdded()) return;
            Context c = requireContext();
            // 바로 바꾸지 않는다. 프로필 바꾸기 창의 미리 보기에만 얹고 [저장]을 기다린다
            MyPageAccount.cropPicked(c, uri, bmp -> {
                if (!isAdded()) return;
                if (bmp == null) { Toast.makeText(c, R.string.mypage_photo_fail, Toast.LENGTH_SHORT).show(); return; }
                setPending(bmp, -1, false);
            });
        });
    }

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_mypage, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog d = getDialog();
        Window w = d == null ? null : d.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawableResource(R.color.bg);
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        root = view;
        view.findViewById(R.id.btnMyBack).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btnMyRetry).setOnClickListener(v -> load());
        PullRefreshLayout refresh = view.findViewById(R.id.pullMyRefresh);
        refresh.setOnRefresh(() -> { ProfilePhotos.expireAll(); load(); });

        FirestoreRepo repo = FirestoreRepo.get();
        uid = repo.currentUid();
        String email = repo.currentEmail();
        ((TextView) view.findViewById(R.id.tvMyEmail)).setText(email);
        // 이름은 프로젝트를 읽어 온 뒤 채운다. 그 전에는 이메일 앞부분을 잠깐 보여 준다
        bindMe(email.contains("@") ? email.substring(0, email.indexOf('@')) : email, null);

        view.findViewById(R.id.boxMyAvatar).setOnClickListener(v -> photoMenu());
        buildAccountRows();
        showPhoto();

        label(R.id.statProjects, R.string.mypage_stat_projects);
        label(R.id.statDoing, R.string.mypage_stat_doing);
        label(R.id.statDone, R.string.mypage_stat_done);
        label(R.id.statLate, R.string.mypage_stat_late);
        load();
    }

    @Override
    public void onDestroyView() {
        generation++;
        photoGeneration++;
        if (dialog != null) { dialog.dismiss(); dialog = null; }
        verificationRow = null;
        root = null;
        super.onDestroyView();
    }

    // ───────────────────────── 불러오기 ─────────────────────────

    private boolean alive(int gen) {
        return gen == generation && root != null && isAdded()
                && uid.equals(FirestoreRepo.get().currentUid());
    }

    private void load() {
        if (root == null || !isAdded()) return;
        final int gen = ++generation;
        showUnavailable(R.string.mypage_loading);
        root.findViewById(R.id.btnMyRetry).setVisibility(View.GONE);
        syncPhoto();
        FirestoreRepo.get().loadMyTeams(new RepoCallback<List<Team>>() {
            @Override public void onResult(List<Team> teams) {
                if (!alive(gen)) return;
                if (teams == null || teams.isEmpty()) { render(new ArrayList<>()); return; }
                List<TeamData> all = new ArrayList<>();
                int[] left = {teams.size() * 3};
                boolean[] failed = {false};
                // 일부 조회만 성공한 합계는 0건처럼 오해할 수 있어 전체가 성공해야 숫자를 보여 준다.
                Runnable step = () -> {
                    if (alive(gen) && --left[0] == 0) {
                        if (failed[0]) showError();
                        else render(all);
                    }
                };
                Runnable failure = () -> {
                    if (!alive(gen)) return;
                    failed[0] = true;
                    showError();
                    step.run();
                };
                for (Team t : teams) {
                    TeamData td = new TeamData();
                    td.team = t;
                    all.add(td);
                    loadTeam(td, gen, step, failure);
                }
            }
            @Override public void onError(Exception e) { if (alive(gen)) showError(); }
        });
    }

    private void loadTeam(TeamData td, int gen, Runnable step, Runnable failure) {
        FirestoreRepo repo = FirestoreRepo.get();
        String id = td.team.teamId;
        repo.loadMembers(id, new RepoCallback<List<Member>>() {
            @Override public void onResult(List<Member> list) {
                if (!alive(gen)) return;
                if (list != null) for (Member m : list) if (uid.equals(m.uid)) td.me = m;
                step.run();
            }
            @Override public void onError(Exception e) { failure.run(); }
        });
        repo.loadTasks(id, new RepoCallback<List<Task>>() {
            @Override public void onResult(List<Task> list) {
                if (!alive(gen)) return;
                if (list != null) td.tasks.addAll(list);
                step.run();
            }
            @Override public void onError(Exception e) { failure.run(); }
        });
        repo.loadDelayRequests(id, new RepoCallback<List<DelayRequest>>() {
            @Override public void onResult(List<DelayRequest> list) {
                if (!alive(gen)) return;
                if (list != null) for (DelayRequest r : list) if (uid.equals(r.requesterUid)) td.delays.add(r);
                step.run();
            }
            @Override public void onError(Exception e) { failure.run(); }
        });
    }

    // ───────────────────────── 그리기 ─────────────────────────

    private void render(List<TeamData> all) {
        if (root == null || !isAdded()) return;
        Context c = requireContext();
        TextView status = root.findViewById(R.id.tvMyStatus);
        status.setVisibility(View.GONE);
        root.findViewById(R.id.btnMyRetry).setVisibility(View.GONE);
        ((PullRefreshLayout) root.findViewById(R.id.pullMyRefresh)).setRefreshing(false);
        teamIds.clear();
        for (TeamData td : all) teamIds.add(td.team.teamId);

        // 나 — 지금 보는 프로젝트의 내 이름 · 색을 먼저, 없으면 아무 프로젝트에서나
        String current = CurrentProject.get(c);
        Member me = null;
        for (TeamData td : all) {
            if (td.me == null) continue;
            if (me == null || td.team.teamId.equals(current)) me = td.me;
        }
        if (me != null && me.name != null && !me.name.isEmpty()) bindMe(me.name, me.color);

        // 숫자 넷과 마감 목록
        int doing = 0, done = 0, late = 0;
        List<Object[]> upcoming = new ArrayList<>();   // {Task, Team}
        for (TeamData td : all) {
            for (Task t : td.tasks) {
                if (!uid.equals(t.assigneeUid)) continue;
                if ("완료".equals(t.status)) { done++; continue; }
                doing++;
                if (t.dueDate != null) {
                    if (Ui.daysUntil(t.dueDate.toDate()) < 0) late++;
                    upcoming.add(new Object[]{t, td.team});
                }
            }
        }
        value(R.id.statProjects, all.size(), R.color.ink);
        value(R.id.statDoing, doing, R.color.primary);
        value(R.id.statDone, done, R.color.done);
        value(R.id.statLate, late, late > 0 ? R.color.late : R.color.muted);

        renderProjects(all, current);
        count(R.id.tvMyProjectsCount, all.size());
        count(R.id.tvMyDueCount, upcoming.size());
        int sent = 0;
        for (TeamData td : all) sent += td.delays.size();
        count(R.id.tvMyDelayCount, sent);

        Collections.sort(upcoming, (a, b) -> ((Task) a[0]).dueDate.compareTo(((Task) b[0]).dueDate));
        renderDue(upcoming);
        renderDelays(all);
    }

    private void renderProjects(List<TeamData> all, String current) {
        LinearLayout box = root.findViewById(R.id.llMyProjects);
        box.removeAllViews();
        if (all.isEmpty()) { empty(box, R.string.mypage_empty_projects); return; }
        Context c = requireContext();
        for (TeamData td : all) {
            View row = row(box);
            TextView lead = row.findViewById(R.id.tvRowLead);
            lead.setTextColor(ContextCompat.getColor(c, R.color.on_avatar));
            lead.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_section));
            Ui.bindAvatar(lead, td.team.name, td.me == null ? null : td.me.color);
            Ui.setCrown(lead, Ui.isLeader(td.me));

            int mine = 0, mineDone = 0;
            for (Task t : td.tasks) {
                if (!uid.equals(t.assigneeUid)) continue;
                mine++;
                if ("완료".equals(t.status)) mineDone++;
            }
            String due = td.team.dueDate == null ? getString(R.string.mypage_project_no_due)
                    : dday(Ui.daysUntil(td.team.dueDate.toDate()));
            text(row, R.id.tvRowTitle, td.team.name);
            text(row, R.id.tvRowSub, getString(R.string.mypage_project_line, due, mineDone, mine));

            TextView tag = row.findViewById(R.id.tvRowTag);
            tag.setVisibility(View.VISIBLE);
            boolean viewing = td.team.teamId.equals(current);
            boolean leader = Ui.isLeader(td.me);
            tag.setText(viewing ? R.string.mypage_viewing : leader ? R.string.mypage_role_leader : R.string.mypage_role_member);
            tag.setBackgroundResource(viewing ? R.drawable.bg_tag_primary : R.drawable.bg_tag_muted);
            tag.setTextColor(ContextCompat.getColor(c, viewing ? R.color.primary : R.color.sub));

            // 누르면 그 프로젝트를 보게 한다. 다섯 탭이 CurrentProject 를 지켜보고 있어 스스로 바뀐다
            row.setOnClickListener(v -> {
                if (!viewing) {
                    CurrentProject.set(c, td.team.teamId);
                    Toast.makeText(c, getString(R.string.mypage_switched, td.team.name), Toast.LENGTH_SHORT).show();
                }
                dismiss();
            });
            add(box, row);
        }
    }

    private void renderDue(List<Object[]> upcoming) {
        LinearLayout box = root.findViewById(R.id.llMyDue);
        box.removeAllViews();
        if (upcoming.isEmpty()) { empty(box, R.string.mypage_empty_due); return; }
        Context c = requireContext();
        for (int i = 0; i < Math.min(DUE_MAX, upcoming.size()); i++) {
            Task t = (Task) upcoming.get(i)[0];
            Team team = (Team) upcoming.get(i)[1];
            long days = Ui.daysUntil(t.dueDate.toDate());
            View row = row(box);
            TextView lead = row.findViewById(R.id.tvRowLead);
            boolean urgent = days <= 1;
            lead.setText(dday(days));
            lead.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_caption));
            lead.setTextColor(ContextCompat.getColor(c, urgent ? R.color.late : R.color.primary));
            lead.setBackgroundResource(urgent ? R.drawable.bg_tag_late : R.drawable.bg_tag_primary);
            // D+12 처럼 긴 글도 들어가게 알약을 조금 넓힌다
            lead.getLayoutParams().width = Ui.dp(c, 52);
            lead.getLayoutParams().height = Ui.dp(c, 28);
            text(row, R.id.tvRowTitle, t.title);
            text(row, R.id.tvRowSub, getString(R.string.mypage_due_line,
                    team.name, Ui.formatKo(c, getString(R.string.mypage_date_format), t.dueDate.toDate())));
            add(box, row);
        }
    }

    private void renderDelays(List<TeamData> all) {
        LinearLayout box = root.findViewById(R.id.llMyDelay);
        box.removeAllViews();
        List<Object[]> reqs = new ArrayList<>();   // {DelayRequest, TeamData}
        for (TeamData td : all) for (DelayRequest r : td.delays) reqs.add(new Object[]{r, td});
        if (reqs.isEmpty()) { empty(box, R.string.mypage_empty_delay); return; }
        // 최근에 보낸 것부터
        Collections.sort(reqs, (a, b) -> {
            DelayRequest x = (DelayRequest) a[0], y = (DelayRequest) b[0];
            if (x.createdAt == null || y.createdAt == null) return x.createdAt == null ? 1 : -1;
            return y.createdAt.compareTo(x.createdAt);
        });
        Context c = requireContext();
        String shortFmt = getString(R.string.mypage_date_short);
        for (int i = 0; i < Math.min(DELAY_MAX, reqs.size()); i++) {
            DelayRequest r = (DelayRequest) reqs.get(i)[0];
            TeamData td = (TeamData) reqs.get(i)[1];
            Map<String, Task> byId = new HashMap<>();
            for (Task t : td.tasks) byId.put(t.taskId, t);
            Task task = byId.get(r.taskId);

            View row = row(box);
            TextView lead = row.findViewById(R.id.tvRowLead);
            iconLead(lead, getString(R.string.mypage_icon_delay));
            text(row, R.id.tvRowTitle, task == null ? getString(R.string.mypage_delay_task_gone) : task.title);
            String from = r.oldDue == null ? getString(R.string.mypage_unavailable) : Ui.formatKo(c, shortFmt, r.oldDue.toDate());
            String to = r.newDue == null ? getString(R.string.mypage_unavailable) : Ui.formatKo(c, shortFmt, r.newDue.toDate());
            text(row, R.id.tvRowSub, getString(R.string.mypage_delay_line, from, to, td.team.name));

            int acks = r.acks == null ? 0 : r.acks.size();
            TextView tag = row.findViewById(R.id.tvRowTag);
            tag.setVisibility(View.VISIBLE);
            tag.setText(acks > 0 ? getString(R.string.mypage_delay_acks, acks) : getString(R.string.mypage_delay_no_ack));
            tag.setBackgroundResource(acks > 0 ? R.drawable.bg_tag_done : R.drawable.bg_tag_request);
            tag.setTextColor(ContextCompat.getColor(c, acks > 0 ? R.color.done : R.color.request));
            add(box, row);
        }
    }

    // ───────────────────────── 작은 도우미 ─────────────────────────

    private void bindMe(String name, String color) {
        if (root == null) return;
        String shown = name == null || name.isEmpty() ? getString(R.string.mypage_name_unknown) : name;
        shownName = shown;
        shownColor = color;
        ((TextView) root.findViewById(R.id.tvMyName)).setText(shown);
        Ui.bindAvatar(root.findViewById(R.id.tvMyAvatar), shown, color);
    }

    // ───────────────────────── 계정 관리 ─────────────────────────

    private boolean verificationBusy;
    private View verificationRow;

    private void buildAccountRows() {
        LinearLayout box = root.findViewById(R.id.llMyAccount);
        box.removeAllViews();
        accountRow(box, getString(R.string.mypage_icon_photo), R.string.mypage_photo_row, R.string.mypage_photo_row_sub, this::photoMenu);
        accountRow(box, getString(R.string.mypage_icon_name), R.string.mypage_name_row, R.string.mypage_name_row_sub, this::nameDialog);
        accountRow(box, getString(R.string.mypage_icon_password), R.string.mypage_pw_row, R.string.mypage_pw_row_sub, this::passwordDialog);
        verificationRow = getLayoutInflater().inflate(R.layout.item_account_verification, box, false);
        box.addView(verificationRow);
        verificationRow.findViewById(R.id.btnResendVerification).setOnClickListener(v -> resendVerification());
        bindVerification();
        View delete = getLayoutInflater().inflate(R.layout.item_account_delete, box, false);
        delete.setOnClickListener(v -> com.kookmin.happyproject.settings.AccountDeleteFlow.show(getParentFragmentManager()));
        box.addView(delete);
    }

    @Override public void onResume() {
        super.onResume();
        FirestoreRepo.get().refreshEmailVerification(new RepoCallback<Boolean>() {
            @Override public void onResult(Boolean verified) { if (isAdded() && root != null) bindVerification(); }
            @Override public void onError(Exception e) {
                if (!isAdded() || root == null || verificationRow == null) return;
                ((TextView) verificationRow.findViewById(R.id.tvVerificationState)).setText(Ui.errorText(requireContext(), e));
            }
        });
    }

    private void bindVerification() {
        if (verificationRow == null || root == null) return;
        boolean verified = FirestoreRepo.get().isEmailVerified();
        ((TextView) verificationRow.findViewById(R.id.tvVerificationState)).setText(verified ? R.string.account_verified : R.string.account_unverified);
        View button = verificationRow.findViewById(R.id.btnResendVerification);
        button.setVisibility(verified ? View.GONE : View.VISIBLE);
        button.setEnabled(!verificationBusy);
    }

    private void resendVerification() {
        if (verificationBusy) return;
        verificationBusy = true; bindVerification();
        FirestoreRepo.get().resendEmailVerification(new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                verificationBusy = false;
                if (!isAdded() || root == null) return;
                bindVerification();
                Toast.makeText(requireContext(), R.string.account_verification_sent, Toast.LENGTH_LONG).show();
            }
            @Override public void onError(Exception e) {
                verificationBusy = false;
                if (!isAdded() || root == null) return;
                bindVerification();
                Toast.makeText(requireContext(), Ui.errorText(requireContext(), e), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void accountRow(LinearLayout box, String icon, int title, int sub, Runnable click) {
        View row = row(box);
        TextView lead = row.findViewById(R.id.tvRowLead);
        iconLead(lead, icon);
        ((TextView) row.findViewById(R.id.tvRowTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvRowSub)).setText(sub);
        TextView tag = row.findViewById(R.id.tvRowTag);
        tag.setVisibility(View.VISIBLE);
        tag.setBackground(null);
        tag.setText(R.string.mypage_symbol_next);
        tag.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_heading_m));
        tag.setTextColor(ContextCompat.getColor(requireContext(), R.color.muted));
        tag.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> click.run());
        add(box, row);
    }

    /** 사진이 있으면 동그랗게 보여 주고, 없으면 이름 첫 글자 아바타로 돌아간다 */
    private void showPhoto() {
        if (root == null || !isAdded()) return;
        showPhoto(MyPageAccount.loadPhoto(requireContext(), uid));
    }

    private void showPhoto(@Nullable Bitmap bmp) {
        if (root == null) return;
        ImageView iv = root.findViewById(R.id.ivMyPhoto);
        if (bmp == null) {
            iv.setImageDrawable(null);
            iv.setVisibility(View.GONE);
            return;
        }
        RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(getResources(), bmp);
        d.setCircular(true);
        iv.setImageDrawable(d);
        iv.setVisibility(View.VISIBLE);
    }

    /** 서버에서 없다고 확인한 사진만 지운다. 조회 실패 때는 기기 사본을 보존한다. */
    private void syncPhoto() {
        if (photoSaving) return;
        final int gen = ++photoGeneration;
        ProfilePhotos.load(uid, new RepoCallback<String>() {
            @Override public void onResult(String photo) {
                if (!photoAlive(gen)) return;
                showPhoto(cacheServerPhoto(requireContext(), uid, photo));
            }
            @Override public void onError(Exception e) {
                // 옛 사진의 자동 이전은 하지 않는다. 실패한 조회를 삭제로 해석해서도 안 된다.
            }
        });
    }

    private boolean photoAlive(int gen) {
        return gen == photoGeneration && isAdded() && root != null
                && uid.equals(FirestoreRepo.get().currentUid());
    }

    @Nullable private static Bitmap cacheServerPhoto(Context c, String uid, @Nullable String photo) {
        Bitmap bitmap = Ui.photoBitmap(photo);
        if (bitmap == null) MyPageAccount.removePhoto(c, uid);
        else MyPageAccount.cachePhoto(c, uid, bitmap);
        return bitmap;
    }

    /** 서버 저장에 성공한 사진만 기기 사본에 반영한다. 실패한 사진이 다음 진입 때 재업로드되지 않게 한다. */
    private void pushPhoto(@Nullable String photo, @Nullable String doneText) {
        if (photoSaving) return;
        photoSaving = true;
        final int gen = ++photoGeneration;
        final String owner = uid;
        Context app = requireContext().getApplicationContext();
        FirestoreRepo.get().updateMyPhoto(photo, new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                photoSaving = false;
                if (!owner.equals(FirestoreRepo.get().currentUid())) return;
                ProfilePhotos.put(owner, photo);
                Bitmap bitmap = cacheServerPhoto(app, owner, photo);
                if (!photoAlive(gen)) return;
                showPhoto(bitmap);
                if (doneText != null) Toast.makeText(app, doneText, Toast.LENGTH_SHORT).show();
            }
            @Override public void onError(Exception e) {
                photoSaving = false;
                if (photoAlive(gen)) Toast.makeText(app, Ui.errorText(app, e), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** 프로필 바꾸기 창 — 위 미리 보기, 캐릭터 다섯 · 아무거나 · 내 사진 · 기본으로. [저장]을 눌러야 바뀐다 */
    private void photoMenu() {
        if (photoSaving) return;
        Context c = requireContext();
        View form = LayoutInflater.from(c).inflate(R.layout.dialog_mypage_avatar, null);
        avatarForm = form;
        pendingBitmap = null;
        pendingIndex = -1;
        pendingRemove = false;
        pendingChosen = false;

        LinearLayout row = form.findViewById(R.id.llAnimals);
        int size = Ui.dp(c, 54);
        int pad = Ui.dp(c, 4);
        for (int i = 0; i < MyPageAvatars.count(); i++) {
            final int pick = i;
            LinearLayout cell = new LinearLayout(c);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            cell.setContentDescription(getString(MyPageAvatars.NAMES[i]));
            ImageView face = new ImageView(c);
            face.setTag("face");
            face.setPadding(pad, pad, pad, pad);
            RoundedBitmapDrawable img = RoundedBitmapDrawableFactory.create(getResources(), MyPageAvatars.render(c, i, size));
            img.setCircular(true);
            face.setImageDrawable(img);
            cell.addView(face, new LinearLayout.LayoutParams(size + pad * 2, size + pad * 2));
            TextView name = new TextView(c);
            name.setText(MyPageAvatars.NAMES[i]);
            name.setTextColor(ContextCompat.getColor(c, R.color.sub));
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_label));
            name.setPadding(0, Ui.dp(c, 4), 0, 0);
            name.setGravity(android.view.Gravity.CENTER);
            cell.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            cell.setOnClickListener(v -> pickCharacter(pick));
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        form.findViewById(R.id.btnAvatarRandom).setOnClickListener(v -> {
            int r = MyPageAvatars.random();
            if (r == pendingIndex) r = (r + 1) % MyPageAvatars.count();   // 같은 게 또 나오면 다음 것
            pickCharacter(r);
        });
        form.findViewById(R.id.btnAvatarPhoto).setOnClickListener(v -> pickPhoto());
        form.findViewById(R.id.btnAvatarRemove).setOnClickListener(v -> setPending(null, -1, true));

        // 처음에는 지금 프로필을 보여 준다
        showPreview(MyPageAccount.loadPhoto(c, uid), getString(R.string.mypage_avatar_now));

        AlertDialog d = new AlertDialog.Builder(c)
                .setTitle(R.string.mypage_avatar_title)
                .setView(form)
                .setNegativeButton(R.string.mypage_cancel, null)
                .setPositiveButton(R.string.mypage_save, null)
                .create();
        d.setOnShowListener(x -> {
            View save = d.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setEnabled(false);   // 무언가 고르기 전에는 저장할 게 없다
            save.setOnClickListener(v -> {
                if (!pendingChosen) return;
                d.dismiss();
                applyPending();
            });
        });
        d.setOnDismissListener(x -> avatarForm = null);
        showDialog(d);
    }

    private void pickCharacter(int i) {
        setPending(MyPageAvatars.render(requireContext(), i, MyPageAccount.PHOTO_PX), i, false);
    }

    /** 고른 것을 미리 보기에 얹고 [저장]을 켠다. bmp 가 null 이고 remove 면 기본(이름 첫 글자) */
    private void setPending(@Nullable Bitmap bmp, int index, boolean remove) {
        pendingBitmap = bmp;
        pendingIndex = index;
        pendingRemove = remove;
        pendingChosen = true;
        if (avatarForm == null) return;
        String label = remove ? getString(R.string.mypage_avatar_default)
                : index >= 0 ? getString(MyPageAvatars.NAMES[index]) : getString(R.string.mypage_avatar_photo_picked);
        showPreview(remove ? null : bmp, label);
        // 고른 캐릭터에 고리
        LinearLayout row = avatarForm.findViewById(R.id.llAnimals);
        for (int i = 0; i < row.getChildCount(); i++) {
            View face = row.getChildAt(i).findViewWithTag("face");
            face.setBackgroundResource(i == index ? R.drawable.bg_mypage_pick : 0);
        }
        if (dialog != null && dialog.isShowing()) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
    }

    private void showPreview(@Nullable Bitmap bmp, String label) {
        if (avatarForm == null) return;
        ImageView iv = avatarForm.findViewById(R.id.ivAvatarPreview);
        TextView letter = avatarForm.findViewById(R.id.tvAvatarPreviewLetter);
        Ui.bindAvatar(letter, shownName, shownColor);
        if (bmp == null) {
            iv.setImageDrawable(null);
        } else {
            RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(getResources(), bmp);
            d.setCircular(true);
            iv.setImageDrawable(d);
        }
        ((TextView) avatarForm.findViewById(R.id.tvAvatarPreviewName)).setText(label);
    }

    /** [저장] — 이 휴대폰 사본을 바꾸고 모든 프로젝트에 올린다 */
    private void applyPending() {
        if (pendingRemove) {
            pushPhoto(null, getString(R.string.mypage_photo_removed));
            return;
        }
        if (pendingBitmap == null) return;
        String done = pendingIndex >= 0
                ? getString(R.string.mypage_avatar_picked, getString(MyPageAvatars.NAMES[pendingIndex]))
                : getString(R.string.mypage_photo_saved);
        pushPhoto(MyPageAccount.encodeShared(pendingBitmap), done);
    }

    private void pickPhoto() {
        photoPicker.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    /** 참여 중인 모든 프로젝트의 닉네임을 같은 이름으로 바꾼다 (저장소의 updateMyName 을 프로젝트마다 부른다) */
    private void nameDialog() {
        if (teamIds.isEmpty()) {
            TextView status = root.findViewById(R.id.tvMyStatus);
            Toast.makeText(requireContext(), status.getVisibility() == View.VISIBLE
                    ? status.getText() : getString(R.string.mypage_empty_projects), Toast.LENGTH_SHORT).show();
            return;
        }
        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_mypage_name, null);
        EditText et = form.findViewById(R.id.etMyName);
        if (!getString(R.string.mypage_name_unknown).equals(shownName)) {
            et.setText(shownName);
            et.setSelection(et.length());
        }
        AlertDialog d = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.mypage_name_row)
                .setView(form)
                .setNegativeButton(R.string.mypage_cancel, null)
                .setPositiveButton(R.string.mypage_save, null)
                .create();
        // 확인을 눌러도 바로 닫히지 않게 — 저장이 끝나야 닫는다
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = et.getText().toString().trim();
            if (name.isEmpty()) { et.setError(getString(R.string.mypage_name_empty)); return; }
            v.setEnabled(false);
            saveNameEverywhere(name, d, v);
        }));
        showDialog(d);
    }

    private void saveNameEverywhere(String name, AlertDialog d, View button) {
        List<String> ids = new ArrayList<>(teamIds);
        int[] left = {ids.size()};
        int[] ok = {0};
        String[] firstError = {null};
        for (String id : ids) {
            FirestoreRepo.get().updateMyName(id, name, new RepoCallback<Void>() {
                @Override public void onResult(Void v) { ok[0]++; finish(); }
                @Override public void onError(Exception e) {
                    if (firstError[0] == null && isAdded()) firstError[0] = Ui.errorText(requireContext(), e);
                    finish();
                }
                private void finish() {
                    if (--left[0] > 0 || !isAdded()) return;
                    Context c = requireContext();
                    if (ok[0] == ids.size()) {
                        d.dismiss();
                        Toast.makeText(c, getString(R.string.mypage_name_saved, name), Toast.LENGTH_SHORT).show();
                    } else if (ok[0] > 0) {
                        d.dismiss();
                        Toast.makeText(c, getString(R.string.mypage_name_partial, ids.size(), ok[0]), Toast.LENGTH_LONG).show();
                    } else {
                        button.setEnabled(true);
                        Toast.makeText(c, firstError[0], Toast.LENGTH_LONG).show();
                        return;
                    }
                    bindMe(name, shownColor);
                    load();
                }
            });
        }
    }

    private void passwordDialog() {
        int blocker = MyPageAccount.passwordBlocker();
        if (blocker != 0) {
            Toast.makeText(requireContext(), blocker, Toast.LENGTH_LONG).show();
            return;
        }
        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_mypage_password, null);
        EditText now = form.findViewById(R.id.etPwNow);
        EditText next = form.findViewById(R.id.etPwNew);
        EditText again = form.findViewById(R.id.etPwAgain);
        TextView err = form.findViewById(R.id.tvPwError);
        AlertDialog d = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.mypage_pw_title)
                .setView(form)
                .setNegativeButton(R.string.mypage_cancel, null)
                .setPositiveButton(R.string.mypage_change, null)
                .create();
        form.findViewById(R.id.btnPwForgot).setOnClickListener(v -> {
            v.setEnabled(false);
            MyPageAccount.sendResetMail(res -> {
                if (!isAdded() || root == null || !d.isShowing()) return;
                v.setEnabled(true);
                if (res == 0) {
                    d.dismiss();
                    Toast.makeText(requireContext(), R.string.account_reset_sent, Toast.LENGTH_LONG).show();
                } else {
                    showError(err, res);
                }
            });
        });
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String a = now.getText().toString(), b = next.getText().toString(), c2 = again.getText().toString();
            int problem = TextUtils.isEmpty(a) || TextUtils.isEmpty(b) || TextUtils.isEmpty(c2) ? R.string.mypage_pw_err_empty
                    : !com.kookmin.happyproject.data.AccountPolicy.validNewPassword(b) ? R.string.account_password_rule
                    : !b.equals(c2) ? R.string.mypage_pw_err_same
                    : a.equals(b) ? R.string.mypage_pw_err_unchanged : 0;
            if (problem != 0) { showError(err, problem); return; }
            err.setVisibility(View.GONE);
            v.setEnabled(false);
            MyPageAccount.changePassword(a, b, res -> {
                if (!isAdded() || root == null || !d.isShowing()) return;
                if (res == 0) {
                    d.dismiss();
                    Toast.makeText(requireContext(), R.string.mypage_pw_done, Toast.LENGTH_SHORT).show();
                } else {
                    v.setEnabled(true);
                    showError(err, res);
                }
            });
        }));
        showDialog(d);
    }

    private static void showError(TextView err, int res) {
        err.setText(res);
        err.setVisibility(View.VISIBLE);
    }

    private void showDialog(AlertDialog d) {
        if (dialog != null) dialog.dismiss();
        dialog = d;
        d.show();
    }

    private void label(int statId, int textRes) {
        ((TextView) root.findViewById(statId).findViewById(R.id.tvStatLabel)).setText(textRes);
    }

    private void value(int statId, int n, int colorRes) {
        TextView v = root.findViewById(statId).findViewById(R.id.tvStatValue);
        v.setText(String.valueOf(n));
        v.setTextColor(ContextCompat.getColor(requireContext(), colorRes));
    }

    private View row(ViewGroup parent) {
        return LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mypage_row, parent, false);
    }

    private static void text(View row, int id, CharSequence s) {
        ((TextView) row.findViewById(id)).setText(s);
    }

    /** 묶음 카드 안에서 둘째 줄부터는 위에 가는 선을 긋는다 (아이콘 칸만큼 들여서) */
    private void add(LinearLayout box, View row) {
        if (box.getChildCount() > 0) {
            View line = new View(box.getContext());
            line.setBackgroundColor(ContextCompat.getColor(box.getContext(), R.color.border));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(box.getContext(), 1));
            lp.setMarginStart(Ui.dp(box.getContext(), 70));
            box.addView(line, lp);
        }
        box.addView(row);
    }

    private void iconLead(TextView lead, String icon) {
        lead.setText(icon);
        lead.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_lead));
        lead.setBackgroundResource(R.drawable.bg_mypage_icon);
    }

    private void count(int id, int n) {
        if (root == null) return;
        TextView t = root.findViewById(id);
        t.setText(n > 0 ? String.valueOf(n) : "");
    }

    private void empty(LinearLayout box, int textRes) {
        TextView t = new TextView(requireContext());
        t.setText(textRes);
        t.setTextColor(ContextCompat.getColor(requireContext(), R.color.muted));
        t.setGravity(android.view.Gravity.CENTER);
        int pad = Ui.dp(requireContext(), 20);
        t.setPadding(pad, pad, pad, pad);
        box.addView(t);
    }

    private String dday(long days) {
        if (days == 0) return getString(R.string.mypage_dday_today);
        return days > 0 ? getString(R.string.mypage_dday_left, days) : getString(R.string.mypage_dday_over, -days);
    }

    private void showError() {
        if (root == null || !isAdded()) return;
        ((PullRefreshLayout) root.findViewById(R.id.pullMyRefresh)).setRefreshing(false);
        showUnavailable(R.string.mypage_error);
        root.findViewById(R.id.btnMyRetry).setVisibility(View.VISIBLE);
    }

    private void showUnavailable(int message) {
        teamIds.clear();
        TextView status = root.findViewById(R.id.tvMyStatus);
        status.setText(message);
        status.setVisibility(View.VISIBLE);
        for (int id : new int[]{R.id.statProjects, R.id.statDoing, R.id.statDone, R.id.statLate}) {
            TextView value = root.findViewById(id).findViewById(R.id.tvStatValue);
            value.setText(R.string.mypage_unavailable);
            value.setTextColor(ContextCompat.getColor(requireContext(), R.color.muted));
        }
        for (int id : new int[]{R.id.tvMyProjectsCount, R.id.tvMyDueCount, R.id.tvMyDelayCount})
            ((TextView) root.findViewById(id)).setText(R.string.mypage_unavailable);
        for (int id : new int[]{R.id.llMyProjects, R.id.llMyDue, R.id.llMyDelay}) {
            LinearLayout box = root.findViewById(id);
            box.removeAllViews();
            empty(box, message);
        }
    }
}
