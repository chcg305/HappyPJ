package com.kookmin.happyproject.data;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.StringRes;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.ChatRoom;
import com.kookmin.happyproject.model.Condition;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.MeetingPoll;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Message;
import com.kookmin.happyproject.model.Notice;
import com.kookmin.happyproject.model.Slot;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.TaskEdit;
import com.kookmin.happyproject.model.TaskEditLog;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.model.User;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.security.SecureRandom;
import java.util.UUID;

/**
 * 읽기·쓰기는 전부 이 클래스를 통해서 한다. 화면에서 직접 Firestore를 부르지 않는다.
 * 메서드 목록과 약속은 docs/PRD/04_저장소_계약.md 가 정본이다.
 *
 * 지금은 google-services.json이 없어 앱 메모리 안의 가짜 저장소로 동작한다.
 * 가짜지만 모든 탭이 같은 저장소를 보므로, 역할 탭에서 만든 업무가 문서 탭 "미배치"에 바로 보이고
 * 일정 탭에서 회의를 확정하면 대화 탭에 소식이 뜬다. 앱을 끄면 지워진다.
 * 실제 연동 때는 이 파일 안쪽만 바꾸고 메서드 이름과 매개변수는 그대로 둔다.
 */
public class FirestoreRepo {

    private static FirestoreRepo instance;

    public static FirestoreRepo get() {
        if (instance == null) {
            instance = new FirestoreRepo();
            // 진짜 Firebase를 쓸 때는 데모 샘플을 넣지 않는다. 내 계정 · 팀은 서버에서 읽어 온다
            if (!Backend.REAL) DemoData.seed(instance);
        }
        return instance;
    }

    // 실제 Firestore는 콜백이 늘 나중에 온다. 가짜도 똑같이 나중에 보내야
    // "콜백이 바로 온다"고 가정한 화면 코드가 연동 뒤에 깨지는 일을 미리 잡는다.
    private final Handler main = new Handler(Looper.getMainLooper());

    final Map<String, User> users = new LinkedHashMap<>();
    final Map<String, String> passwords = new HashMap<>();     // email → 비밀번호 (가짜 저장소 전용)
    final Map<String, TeamBox> teams = new LinkedHashMap<>();
    private final Map<String, List<Listener<?>>> listeners = new HashMap<>();
    private String currentUid = "";
    // 이미 진짜 Firebase로 옮긴 메서드가 쓴다. 가짜 모드(Backend.REAL = false)에서는 null
    private final RealBackend real = Backend.REAL ? new RealBackend(this) : null;

    /** 팀 문서 하나와 그 아래 하위 컬렉션들 (마스터 8.1) */
    static class TeamBox {
        Team team;
        final Map<String, Member> members = new LinkedHashMap<>();
        final Map<String, Task> tasks = new LinkedHashMap<>();
        final Map<String, Slot> slots = new LinkedHashMap<>();
        final Map<String, DelayRequest> delays = new LinkedHashMap<>();
        final Map<String, TaskEdit> taskEdits = new LinkedHashMap<>();   // taskId → 기다리는 수정 요청 (v1.6)
        final List<TaskEditLog> taskEditLogs = new ArrayList<>();        // 팀장이 처리한 기록 (v1.6)
        final Map<String, Notice> notices = new LinkedHashMap<>();
        final List<Message> messages = new ArrayList<>();
        final Map<String, ChatRoom> rooms = new LinkedHashMap<>();               // "전체"를 뺀 방 (11/16)
        final Map<String, List<Message>> roomMessages = new HashMap<>();         // roomId → 그 방의 글
        final Map<String, String> leaderVotes = new HashMap<>();
        final Map<String, Condition> conditions = new HashMap<>();
        MeetingPoll poll;
        final Map<String, List<String>> votes = new LinkedHashMap<>();
    }

    private static class Listener<T> {
        final RepoCallback<T> cb;
        final Runnable reload;
        Listener(RepoCallback<T> cb, Runnable reload) { this.cb = cb; this.reload = reload; }
    }

    FirestoreRepo() {}

    // ───────────────────────── 몸통 — 계정과 팀 ─────────────────────────

    public String currentUid() {
        // 앱을 껐다 켜도 Firebase 로그인은 남아 있으므로, 가짜 쪽 값도 매번 맞춘다
        if (real != null) currentUid = real.uid();
        return currentUid;
    }

    /** 로그인한 계정의 이메일. 설정 시트의 "내 계정"에 보인다. 로그인 안 했거나 모르면 "" (11/16) */
    public String currentEmail() {
        if (real != null) return real.email();
        User me = users.get(currentUid);
        return me == null || me.email == null ? "" : me.email;
    }

    public void signUp(String name, String email, String password, RepoCallback<User> cb) {
        String key = email.trim().toLowerCase();
        if (real != null) {
            if (password.length() < 6) { fail(cb, R.string.err_password_short); return; }
            real.signUp(name.trim(), key, password, cb);
            return;
        }
        if (passwords.containsKey(key)) { fail(cb, R.string.err_email_taken); return; }
        if (password.length() < 6) { fail(cb, R.string.err_password_short); return; }
        User u = newUser(name.trim(), key);
        passwords.put(key, password);
        currentUid = u.uid;
        ok(cb, u);
    }

    public void signIn(String email, String password, RepoCallback<User> cb) {
        String key = email.trim().toLowerCase();
        if (real != null) { real.signIn(key, password, cb); return; }
        if (!password.equals(passwords.get(key))) { fail(cb, R.string.err_wrong_login); return; }
        User u = userByEmail(key);
        currentUid = u.uid;
        ok(cb, u);
    }

    public void signOut() {
        if (real != null) real.signOut();
        currentUid = "";
    }

    public void createTeam(final String name, final String template, final Timestamp dueDate, final RepoCallback<Team> cb) {
        if (real != null) {
            // 한도(프로젝트 수 · 이름 길이)를 서버 값으로 먼저 확인한다
            real.checkCanCreate(name, new RepoCallback<Void>() {
                @Override public void onResult(Void ok) { createTeamChecked(name, template, dueDate, cb); }
                @Override public void onError(Exception e) { cb.onError(e); }
            });
            return;
        }
        createTeamChecked(name, template, dueDate, cb);
    }

    private void createTeamChecked(String name, String template, Timestamp dueDate, RepoCallback<Team> cb) {
        User me = users.get(currentUid());
        if (me == null) { fail(cb, R.string.err_need_login); return; }
        if (real == null && me.teamIds.size() >= Limits.of(null).maxJoined) {
            fail(cb, R.string.err_limit_joined); return;
        }
        TeamBox box = newTeam(name.trim(), template, dueDate);
        seedTemplate(box);
        // 만든 사람이 임시 팀장이 된다. 나중에 할당 탭 역할 섹션에서 다른 팀원에게 넘긴다 (v1.5)
        addMember(box, me, "팀장");
        box.team.leaderUid = me.uid;
        if (real == null) { ok(cb, box.team); return; }
        // 서버 쓰기가 실패하면 가짜 쪽에 만든 팀도 되돌린다. 안 그러면 서버에 없는 팀이 이 폰에만 남는다
        real.saveNewTeam(box, me, new RepoCallback<Team>() {
            @Override public void onResult(Team t) { cb.onResult(t); }
            @Override public void onError(Exception e) {
                teams.remove(box.team.teamId);
                me.teamIds.remove(box.team.teamId);
                cb.onError(e);
            }
        });
    }

    /** 템플릿의 단계별 업무와 빈 제출 칸을 만든다. 진짜 모드에서는 RealBackend.saveNewTeam 이 이것을 서버에 쓴다 */
    private void seedTemplate(TeamBox box) {
        String[] phases = Templates.phases(box.team.template);
        String[][] titles = Templates.titles(box.team.template);
        for (int i = 0; i < phases.length; i++) {
            Timestamp phaseDue = phaseDue(box.team.dueDate, i, phases.length);
            for (int j = 0; j < titles[i].length; j++) {
                Task t = newTask(box, titles[i][j], phases[i], 3, "보통");
                t.dueDate = phaseDue;
                newSlot(box, titles[i][j], phases[i], j).taskId = t.taskId;
            }
        }
    }

    /** RealBackend가 서버에서 읽은 팀을 가짜 쪽에도 둘 때 쓴다 */
    void mirrorNewTeam(Team team) {
        TeamBox box = new TeamBox();
        box.team = team;
        teams.put(team.teamId, box);
    }

    static String avatarColor(int index) {
        return AVATAR_COLORS[index % AVATAR_COLORS.length];
    }

    public void joinTeam(String inviteCode, RepoCallback<Team> cb) {
        if (real != null) { real.joinTeam(inviteCode.trim().toUpperCase(), cb); return; }
        User me = users.get(currentUid);
        if (me == null) { fail(cb, R.string.err_need_login); return; }
        String code = inviteCode.trim().toUpperCase();
        for (TeamBox box : teams.values()) {
            if (box.team.inviteCode.equals(code)) {
                if (!box.members.containsKey(me.uid)) {
                    if (box.team.deleting) { fail(cb, R.string.err_project_delete_busy); return; }
                    if (me.teamIds.size() >= Limits.of(null).maxJoined) {
                        fail(cb, R.string.err_limit_joined); return;
                    }
                    addMember(box, me, "팀원");
                }
                ok(cb, box.team);
                return;
            }
        }
        fail(cb, R.string.err_wrong_code);
    }

    /** 참여 화면의 "이 팀이 맞나요?" 미리보기. 없으면 onResult(null) — 오류가 아니라 입력 중인 상태다 */
    public void findTeamByCode(String inviteCode, RepoCallback<Team> cb) {
        String code = inviteCode.trim().toUpperCase();
        if (real != null) { real.findTeamByCode(code, cb); return; }
        for (TeamBox box : teams.values()) {
            if (box.team.inviteCode.equals(code)) { ok(cb, box.team); return; }
        }
        ok(cb, null);
    }

    public void loadMyTeams(RepoCallback<List<Team>> cb) {
        if (real != null) { real.loadMyTeams(cb); return; }
        List<Team> out = new ArrayList<>();
        User me = users.get(currentUid);
        if (me != null) {
            // 지워진 팀은 내 목록에서 스스로 걷어 낸다 (삭제 재시도와 과거 데이터의 안전망)
            for (String id : new ArrayList<>(me.teamIds)) {
                TeamBox box = teams.get(id);
                if (box != null) out.add(box.team);
                else me.teamIds.remove(id);
            }
        }
        ok(cb, out);
    }

    public void loadTeam(String teamId, RepoCallback<Team> cb) {
        if (real != null) { real.loadTeam(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        ok(cb, box.team);
    }

    /**
     * 오늘 이 프로젝트의 1인당 서버 사용량 추정치(회) = 프로젝트 사용량 ÷ 인원. 홈 카드 · 탭 머리 배터리가 한 사람 몫
     * (Limits.teamDailyOps)과 견준다. 프로젝트 하루 몫이 한 사람 몫 × 인원이라(12/2 가용 인원 20명 기준) 인원이 달라도 같은 눈금이다.
     * 정확한 값이 아니라 앱이 자주 쓰는 곳만 센 어림값이다 (data/Usage).
     */
    public void loadTeamUsage(String teamId, RepoCallback<Integer> cb) {
        Usage.loadPerPerson(teamId, cb);
    }

    /** 기기에 읽어 둔 프로젝트 인원 (data/Usage 의 하루 몫 계산). 아직 못 읽었으면 0 */
    int memberCountOf(String teamId) {
        TeamBox box = teams.get(teamId);
        if (box == null || box.team == null) return 0;
        // memberCount 가 없는 옛 팀은 0 이라 읽어 둔 멤버를 센다 (model/Team)
        return box.team.memberCount > 0 ? box.team.memberCount : box.members.size();
    }

    public void loadMembers(String teamId, RepoCallback<List<Member>> cb) {
        if (real != null) { real.loadMembers(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        ok(cb, box == null ? new ArrayList<>() : new ArrayList<>(box.members.values()));
    }

    /** users.teamIds와 members를 함께 고친다. 내 업무는 주인 없음으로 돌린다 (마스터 v1.3 설정 S-17) */
    public void leaveTeam(String teamId, RepoCallback<Void> cb) { leave(teamId, false, cb); }

    /** 나간다. 내가 마지막 한 명이면 프로젝트를 통째로 지운다 — 화면이 "지워진다"를 알린 뒤에만 부른다 (11/24) */
    public void leaveOrDeleteLast(String teamId, RepoCallback<Void> cb) { leave(teamId, true, cb); }

    private void leave(String teamId, boolean deleteIfLast, RepoCallback<Void> cb) {
        if (real != null) {
            TeamBox box = teams.get(teamId);
            boolean wasLeader = box != null && currentUid().equals(box.team.leaderUid);
            real.leaveTeam(teamId, wasLeader, deleteIfLast, new RepoCallback<Void>() {
                @Override public void onResult(Void v) { leaveLocally(teamId); cb.onResult(null); }
                @Override public void onError(Exception e) { cb.onError(e); }
            });
            return;
        }
        TeamBox current = teams.get(teamId);
        if (AccountOps.deletingAccount() && current != null && currentUid.equals(current.team.leaderUid)
                && current.members.size() > 1) { fail(cb, R.string.account_delete_check_changed); return; }
        // 실제 저장소와 같은 약속: 마지막 한 명은 그냥 나가지 못하고, 알린 뒤에는 프로젝트를 지운다
        if (current != null && current.members.size() == 1 && current.members.containsKey(currentUid)) {
            if (!deleteIfLast) { fail(cb, R.string.err_leave_last); return; }
            deleteLocally(teamId);
            ok(cb, null);
            return;
        }
        if (!leaveLocally(teamId)) { fail(cb, R.string.err_project_missing); return; }
        ok(cb, null);
    }

    private boolean leaveLocally(String teamId) {
        TeamBox box = teams.get(teamId);
        User me = users.get(currentUid);
        if (box == null || me == null) return false;
        box.members.remove(me.uid);
        box.team.memberCount = box.members.size();
        fakeNotes.remove(teamId + "/" + me.uid);
        me.teamIds.remove(teamId);
        for (Task t : box.tasks.values()) {
            if (me.uid.equals(t.assigneeUid)) { t.assigneeUid = ""; if (!"완료".equals(t.status)) t.status = "대기"; }
        }
        if (me.uid.equals(box.team.leaderUid)) box.team.leaderUid = "";
        return true;
    }

    /**
     * 팀장만. 프로젝트를 통째로 지운다 (v1.9) — 하위 문서 전부, 팀원 문서, 내 teamIds, 팀 문서.
     * 모든 팀원의 teamIds도 함께 정리하고 loadMyTeams의 정리는 안전망으로 남긴다.
     * 이미 지워진 프로젝트면 성공으로 돌려준다. 올린 파일(Dropbox)은 여기서 지우지 않는다.
     */
    public void deleteTeam(String teamId, RepoCallback<Void> cb) {
        if (real != null) {
            real.deleteTeam(teamId, currentUid(), new RepoCallback<Void>() {
                @Override public void onResult(Void v) { deleteLocally(teamId); cb.onResult(null); }
                @Override public void onError(Exception e) { cb.onError(e); }
            });
            return;
        }
        TeamBox box = teams.get(teamId);
        if (box != null && !currentUid.equals(box.team.leaderUid)) { fail(cb, R.string.err_delete_needs_leader); return; }
        deleteLocally(teamId);
        ok(cb, null);
    }

    /** 앱 메모리 쪽에서도 팀을 뺀다. 남겨 두면 알림함(loadMyNotices)이 지운 팀의 소식을 계속 찾는다 */
    private void deleteLocally(String teamId) {
        teams.remove(teamId);
        fakeNotes.keySet().removeIf(key -> key.startsWith(teamId + "/"));
        for (User user : users.values()) {
            if (user.teamIds != null) user.teamIds.remove(teamId);
        }
        changed("team:" + teamId);
    }

    /** 서버 확인된 팀 문서만 전달한다. 삭제되면 null, 연결 오류는 onError다. */
    public Subscription listenTeam(String teamId, RepoCallback<Team> cb) {
        if (real != null) return real.listenTeam(teamId, cb);
        return listen("team:" + teamId, cb, () -> {
            TeamBox box = teams.get(teamId);
            ok(cb, box == null ? null : box.team);
        });
    }

    public void addPhase(String teamId, String phase, RepoCallback<Void> cb) {
        if (phase == null || phase.length() > 100) { fail(cb, R.string.err_invalid_value); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        if (real != null) {
            real.addPhase(teamId, phase, new RepoCallback<Void>() {
                @Override public void onResult(Void value) {
                    if (!box.team.phases.contains(phase)) box.team.phases.add(phase);
                    cb.onResult(null);
                }
                @Override public void onError(Exception e) { cb.onError(e); }
            });
            return;
        }
        if (!box.team.phases.contains(phase)) box.team.phases.add(phase);
        ok(cb, null);
    }

    /** G: 단계와 연결된 기록을 함께 정리한다. 외부 파일 원본은 보존한다. */
    public void deletePhase(String teamId, String phase, RepoCallback<Void> cb) {
        if (real != null) { real.deletePhase(teamId, phase, cb); return; }
        changePhase(teamId, phase, null, cb);
    }

    public void renamePhase(String teamId, String phase, String newName, RepoCallback<Void> cb) {
        String name = newName == null ? "" : newName.trim();
        if (name.length() > 100) { fail(cb, R.string.err_invalid_value); return; }
        if (real != null) { real.renamePhase(teamId, phase, name, cb); return; }
        changePhase(teamId, phase, name, cb);
    }

    private void changePhase(String teamId, String phase, String name, RepoCallback<Void> cb) {
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        if (currentUid().isEmpty() || !currentUid().equals(box.team.leaderUid)) {
            fail(cb, R.string.err_edit_needs_leader); return;
        }
        if (phase == null || phase.isEmpty() || box.team.phases == null || !box.team.phases.contains(phase)) {
            fail(cb, R.string.role_phase_missing); return;
        }
        if (name != null && (name.isEmpty() || box.team.phases.contains(name))) {
            fail(cb, R.string.role_phase_invalid); return;
        }
        if (name != null) {
            box.team.phases.set(box.team.phases.indexOf(phase), name);
            for (Task t : box.tasks.values()) if (phase.equals(t.phase)) t.phase = name;
            for (Slot slot : box.slots.values()) if (phase.equals(slot.phase)) slot.phase = name;
            // 대기 중 요청을 승인해도 옛 단계 이름이 되살아나지 않게 한다.
            for (TaskEdit edit : box.taskEdits.values()) if (phase.equals(edit.phase)) edit.phase = name;
        } else {
            java.util.Set<String> taskIds = new java.util.HashSet<>();
            java.util.Set<String> refs = new java.util.HashSet<>();
            for (Task t : box.tasks.values()) if (phase.equals(t.phase)) taskIds.add(t.taskId);
            refs.addAll(taskIds);
            box.slots.values().removeIf(slot -> {
                boolean remove = phase.equals(slot.phase) || taskIds.contains(slot.taskId);
                if (remove) refs.add(slot.slotId);
                return remove;
            });
            box.delays.values().removeIf(req -> {
                if (!taskIds.contains(req.taskId)) return false;
                refs.add(req.reqId); return true;
            });
            box.taskEdits.values().removeIf(edit -> taskIds.contains(edit.taskId));
            for (TaskEdit edit : box.taskEdits.values()) if (phase.equals(edit.phase)) edit.phase = "";
            box.taskEditLogs.removeIf(log -> taskIds.contains(log.taskId));
            box.notices.values().removeIf(notice -> refs.contains(notice.refId));
            box.tasks.keySet().removeAll(taskIds);
            for (Task t : box.tasks.values()) if (t.dependsOn != null) t.dependsOn.removeAll(taskIds);
            box.team.phases.remove(phase);
        }
        changed("team:" + teamId);
        changed("notices:" + teamId);
        ok(cb, null);
    }

    // ───────────────────────── 업무와 팀장 ─────────────────────────

    public void loadTasks(String teamId, RepoCallback<List<Task>> cb) {
        if (real != null) { real.loadTasks(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        ok(cb, box == null ? new ArrayList<>() : new ArrayList<>(box.tasks.values()));
    }

    public void loadMyTasks(String teamId, String uid, RepoCallback<List<Task>> cb) {
        if (real != null) { real.loadMyTasks(teamId, uid, cb); return; }
        List<Task> out = new ArrayList<>();
        TeamBox box = teams.get(teamId);
        if (box != null) {
            for (Task t : box.tasks.values()) {
                if (uid.equals(t.assigneeUid) && !"완료".equals(t.status)) out.add(t);
            }
        }
        ok(cb, out);
    }

    // 서버 규칙과 메모리 구현이 같은 입력을 받게 한다. 화면 밖의 호출도 한도를 우회하지 않는다.
    private boolean validTaskInput(String title, String detail, int hours, String phase, String priority, Integer difficulty) {
        Limits limits = Limits.of(null);
        return title != null && title.length() <= limits.maxTitleChars
                && (detail == null || detail.length() <= limits.maxDetailChars) && hours >= 0
                && (phase == null || phase.length() <= 100)
                && (priority == null || java.util.Arrays.asList("높음", "보통", "낮음").contains(priority))
                && (difficulty == null || (difficulty >= 1 && difficulty <= 3));
    }

    public void createTask(String teamId, Task task, RepoCallback<Task> cb) {
        if (task == null || !validTaskInput(task.title, task.detail, task.estHours, task.phase, task.priority, task.difficulty)) {
            fail(cb, R.string.err_invalid_value); return;
        }
        if (real != null) { real.createTask(teamId, task, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        Task t = newTask(box, task.title, task.phase, task.estHours,
                task.priority == null ? "보통" : task.priority);
        t.assigneeUid = task.assigneeUid == null ? "" : task.assigneeUid;
        t.dueDate = task.dueDate;
        t.detail = task.detail;
        t.createdByUid = currentUid;
        // 난이도는 팀장이 만든 업무만 바로 확정된다. 나머지는 팀장 승인을 기다리고 그동안 "중"으로 센다 (v1.8)
        String leader = nz(box.team.leaderUid);
        t.difficulty = cleanDifficulty(task.difficulty);
        t.difficultyApproved = t.difficulty != null && currentUid.equals(leader);
        if (t.difficulty != null) t.difficultyByUid = currentUid;
        if (t.difficulty != null && !t.difficultyApproved && !leader.isEmpty()) {
            notice(box, "수정요청", leader, difficultyAskBody(t.title, t.difficulty)).refId = t.taskId;
        }
        // 만들기와 제출이 한 흐름이 되도록 빈 칸을 "미배치"로 함께 만든다 (v1.3)
        newSlot(box, t.title, "", countUnplaced(box)).taskId = t.taskId;
        ok(cb, t);
    }

    public void assignTask(String teamId, String taskId, String uid, RepoCallback<Void> cb) {
        if (real != null) { real.assignTask(teamId, taskId, uid, cb); return; }
        Task t = task(teamId, taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        if (!uid.equals(currentUid())) { fail(cb, R.string.err_not_my_task); return; }
        if (!t.assigneeUid.isEmpty()) { fail(cb, R.string.err_task_taken); return; }
        t.assigneeUid = uid;
        // 담당과 상태를 한 번에 바꾼다. 화면이 두 번 부르면 사이에서 실패할 때 둘이 어긋난다 (역할 스펙 E-10)
        if ("대기".equals(t.status)) t.status = "진행";
        ok(cb, null);
    }

    public void releaseTask(String teamId, String taskId, String uid, RepoCallback<Void> cb) {
        if (real != null) { real.releaseTask(teamId, taskId, uid, cb); return; }
        Task t = task(teamId, taskId);
        if (t == null || !uid.equals(currentUid()) || !uid.equals(t.assigneeUid)) { fail(cb, R.string.err_not_my_task); return; }
        if (t.confirmed) { fail(cb, R.string.err_task_confirmed); return; }   // 확정된 업무는 되돌릴 수 없다 (v1.7)
        t.assigneeUid = "";
        t.status = "대기";
        ok(cb, null);
    }

    public void loadTask(String teamId, String taskId, RepoCallback<Task> cb) {
        if (real != null) { real.loadTask(teamId, taskId, cb); return; }
        Task t = task(teamId, taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        ok(cb, t);
    }

    public void updateTaskStatus(String teamId, String taskId, String status, RepoCallback<Void> cb) {
        if (real != null) { real.updateTaskStatus(teamId, taskId, status, cb); return; }
        Task t = task(teamId, taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        TeamBox box = teams.get(teamId);
        if (!currentUid().equals(t.assigneeUid) && !currentUid().equals(box.team.leaderUid)) {
            fail(cb, R.string.err_not_my_task); return;
        }
        if (!java.util.Arrays.asList("대기", "진행", "완료").contains(status)) { fail(cb, R.string.err_unknown); return; }
        t.status = status;
        ok(cb, null);
    }

    // ───────────────────────── 업무 고치기 · 수정 요청 (v1.6) ─────────────────────────

    /**
     * 업무를 바로 고친다. 주인 없는 업무는 팀원 누구나, 주인 있는 업무는 팀장만 고칠 수 있다.
     * 주인 있는 업무를 팀원이 고치려면 requestTaskEdit 으로 팀장 승인을 받는다 (v1.6)
     */
    public void updateTask(String teamId, Task edited, RepoCallback<Void> cb) {
        if (edited == null || !validTaskInput(edited.title, edited.detail, edited.estHours, edited.phase, edited.priority, edited.difficulty)) {
            fail(cb, R.string.err_invalid_value); return;
        }
        if (real != null) { real.updateTask(teamId, edited, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        Task t = box == null ? null : box.tasks.get(edited.taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        if ((!t.assigneeUid.isEmpty() || t.confirmed) && !currentUid.equals(box.team.leaderUid)) { fail(cb, R.string.err_edit_needs_leader); return; }
        applyEdit(box, t, edited.title, edited.phase, edited.estHours, edited.priority, edited.dueDate, edited.detail);
        // 난이도 — null 이면 건드리지 않는다. 팀장이 적으면 바로 확정, 팀원이 바꾸면 다시 승인을 기다린다 (v1.8)
        Integer d = cleanDifficulty(edited.difficulty);
        String leader = nz(box.team.leaderUid);
        if (d != null && currentUid.equals(leader)) {
            t.difficulty = d;
            t.difficultyApproved = true;
            t.difficultyByUid = currentUid;
        } else if (d != null && !d.equals(t.difficulty)) {
            t.difficulty = d;
            t.difficultyApproved = false;
            t.difficultyByUid = currentUid;
            if (!leader.isEmpty()) notice(box, "수정요청", leader, difficultyAskBody(t.title, d)).refId = t.taskId;
        }
        if (currentUid.equals(leader)) box.taskEdits.remove(t.taskId);   // 팀장이 직접 고쳤으면 기다리던 요청은 뜻이 없다
        ok(cb, null);
    }

    /** 내가 맡은 업무를 고쳐 달라고 팀장에게 요청한다. 승인 전에는 업무가 그대로다 (v1.6) */
    public void requestTaskEdit(String teamId, TaskEdit edit, RepoCallback<Void> cb) {
        if (edit == null || !validTaskInput(edit.title, edit.detail, edit.estHours, edit.phase, edit.priority, edit.difficulty)) {
            fail(cb, R.string.err_invalid_value); return;
        }
        if (real != null) { real.requestTaskEdit(teamId, edit, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        Task t = box == null ? null : box.tasks.get(edit.taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        if (!currentUid.equals(t.assigneeUid)) { fail(cb, R.string.err_edit_not_mine); return; }
        String leader = box.team.leaderUid == null ? "" : box.team.leaderUid;
        if (leader.isEmpty()) { fail(cb, R.string.err_edit_no_leader); return; }
        edit.requesterUid = currentUid;
        edit.createdAt = Timestamp.now();
        box.taskEdits.put(edit.taskId, edit);
        notice(box, "수정요청", leader, nameOf(box, currentUid) + "님이 " + t.title + (edit.isRelease() ? " 되돌리기를 요청했어요" : " 수정을 요청했어요")).refId = edit.taskId;
        ok(cb, null);
    }

    public void loadTaskEdits(String teamId, RepoCallback<List<TaskEdit>> cb) {
        if (real != null) { real.loadTaskEdits(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        ok(cb, box == null ? new ArrayList<>() : new ArrayList<>(box.taskEdits.values()));
    }

    /** 팀장이 승인한다. 요청한 값이 업무에 들어가고 요청은 사라진다 (v1.6) */
    public void approveTaskEdit(String teamId, String taskId, RepoCallback<Void> cb) {
        if (real != null) { real.approveTaskEdit(teamId, taskId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        TaskEdit e = box == null ? null : box.taskEdits.get(taskId);
        if (e == null) { fail(cb, R.string.err_edit_missing); return; }
        if (!currentUid.equals(box.team.leaderUid)) { fail(cb, R.string.err_edit_needs_leader); return; }
        Task t = box.tasks.get(taskId);
        box.taskEdits.remove(taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        box.taskEditLogs.add(logOf(t, e, "승인"));   // 고치기 전 값과 견줘야 해서 applyEdit 보다 먼저
        if (e.isRelease()) {
            // 되돌리기 요청을 승인하면 업무가 주인 없는 업무로 돌아간다 (v1.7)
            t.assigneeUid = "";
            t.status = "대기";
            t.confirmed = false;
            notice(box, "수정승인", e.requesterUid, t.title + " 되돌리기가 승인됐어요").refId = taskId;
        } else {
            applyEdit(box, t, e.title, e.phase, e.estHours, e.priority, e.dueDate, e.detail);
            // 요청에 난이도가 담겨 있고 지금과 다르면, 팀장이 승인한 값이므로 바로 확정한다 (v1.8)
            Integer d = cleanDifficulty(e.difficulty);
            if (d != null && !d.equals(t.difficulty)) {
                t.difficulty = d;
                t.difficultyApproved = true;
                t.difficultyByUid = e.requesterUid;
            }
            notice(box, "수정승인", e.requesterUid, t.title + " 수정이 승인됐어요").refId = taskId;
        }
        ok(cb, null);
    }

    /** 팀장이 거절하거나 요청한 사람이 거둔다. 업무는 그대로다 (v1.6) */
    public void rejectTaskEdit(String teamId, String taskId, RepoCallback<Void> cb) {
        if (real != null) { real.rejectTaskEdit(teamId, taskId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        TaskEdit e = box == null ? null : box.taskEdits.get(taskId);
        if (e == null) { fail(cb, R.string.err_edit_missing); return; }
        boolean leader = currentUid.equals(box.team.leaderUid);
        if (!leader && !currentUid.equals(e.requesterUid)) { fail(cb, R.string.err_edit_needs_leader); return; }
        box.taskEdits.remove(taskId);
        Task t = box.tasks.get(taskId);
        // 내가 거둔 것은 나에게 알릴 필요가 없다
        if (leader && !currentUid.equals(e.requesterUid)) {
            if (t != null) box.taskEditLogs.add(logOf(t, e, "거절"));
            notice(box, "수정거절", e.requesterUid, (t == null ? "업무" : t.title) + " 수정 요청이 거절됐어요").refId = taskId;
        }
        ok(cb, null);
    }

    /** 팀장이 처리한 수정 요청 기록. 최근 것부터 (v1.6) */
    public void loadTaskEditLogs(String teamId, RepoCallback<List<TaskEditLog>> cb) {
        if (real != null) { real.loadTaskEditLogs(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        List<TaskEditLog> out = box == null ? new ArrayList<>() : new ArrayList<>(box.taskEditLogs);
        Collections.reverse(out);
        ok(cb, out);
    }

    /**
     * 팀장이 다른 팀원의 업무 담당을 푼다. 업무는 "주인 없는 업무"로 돌아가고, 맡았던 사람에게 "담당해제" 소식이 간다.
     * 기다리던 수정 요청도 함께 사라진다 — 맡은 사람이 없으면 요청도 뜻이 없다 (v1.6)
     */
    public void unassignTask(String teamId, String taskId, RepoCallback<Void> cb) {
        if (real != null) { real.unassignTask(teamId, taskId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        Task t = box == null ? null : box.tasks.get(taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        if (!currentUid.equals(box.team.leaderUid)) { fail(cb, R.string.err_edit_needs_leader); return; }
        String owner = t.assigneeUid;
        t.assigneeUid = "";
        t.status = "대기";
        t.confirmed = false;
        box.taskEdits.remove(taskId);
        if (!owner.isEmpty() && !owner.equals(currentUid)) {
            notice(box, "담당해제", owner, "팀장이 " + t.title + " 담당을 풀었어요").refId = taskId;
        }
        ok(cb, null);
    }

    /**
     * 팀장이 맡은 업무를 확정하거나(true) 확정을 푼다(false). 확정되면 맡은 사람이 [되돌리기]를 못 하고,
     * 바꾸려면 수정 요청(정보수정 · 되돌리기)을 보내 팀장 승인을 받아야 한다 (v1.7)
     */
    public void confirmTask(String teamId, String taskId, boolean confirmed, RepoCallback<Void> cb) {
        if (real != null) { real.confirmTask(teamId, taskId, confirmed, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        Task t = box == null ? null : box.tasks.get(taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        if (!currentUid.equals(box.team.leaderUid)) { fail(cb, R.string.err_edit_needs_leader); return; }
        if (t.assigneeUid.isEmpty()) { fail(cb, R.string.err_confirm_no_owner); return; }
        t.confirmed = confirmed;
        ok(cb, null);
    }

    // ───────────────────────── 기여도 양식 · 난이도 승인 (v1.8) ─────────────────────────

    /**
     * 팀장이 기여도 양식(업무에 적을 항목)을 바꾼다. fields 는 Team.FIELD_* 키 목록이고 빈 목록이면 모두 끈다.
     * expectedRevision 은 화면이 읽었던 Team.creditFormRevision — 그 사이 양식이 바뀌었으면 저장하지 않고 오류를 준다.
     * 바뀌면 팀 전체 소식("양식변경")이 대화에 올라온다. 지금과 같은 양식이면 아무것도 쓰지 않고 성공으로 끝난다.
     * 점수는 저장하지 않는다 — 화면이 늘 지금 양식으로 다시 계산하므로 지난 업무도 바로 새 양식을 따른다.
     */
    public void updateCreditForm(String teamId, List<String> fields, long expectedRevision, RepoCallback<Void> cb) {
        List<String> next = cleanCreditFields(fields);
        if (real != null) {
            real.updateCreditForm(teamId, next, expectedRevision, currentUid(), cb);
            return;
        }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        if (!currentUid.equals(box.team.leaderUid)) { fail(cb, R.string.err_form_needs_leader); return; }
        if (box.team.creditFormRevision != expectedRevision) { fail(cb, R.string.err_form_stale); return; }
        if (sameCreditForm(box.team.creditFields, next)) { ok(cb, null); return; }
        box.team.creditFields = next;
        box.team.creditFormRevision++;
        notice(box, "양식변경", "", creditFormBody(next));
        ok(cb, null);
    }

    /**
     * 팀장이 승인을 기다리는 난이도를 승인한다. 그때부터 적힌 난이도로 점수를 센다 (v1.8).
     * seenDifficulty 는 팀장이 화면에서 본 값 — 그 사이 다른 값으로 바뀌었으면 처리하지 않고 오류를 준다
     */
    public void approveDifficulty(String teamId, String taskId, int seenDifficulty, RepoCallback<Void> cb) {
        decideDifficulty(teamId, taskId, seenDifficulty, true, cb);
    }

    /** 팀장이 거절한다. 난이도는 "중"으로 확정된다 — 다른 값이 맞으면 팀장이 업무를 직접 고친다 (v1.8) */
    public void rejectDifficulty(String teamId, String taskId, int seenDifficulty, RepoCallback<Void> cb) {
        decideDifficulty(teamId, taskId, seenDifficulty, false, cb);
    }

    private void decideDifficulty(String teamId, String taskId, int seen, boolean approve, RepoCallback<Void> cb) {
        if (real != null) { real.decideDifficulty(teamId, taskId, seen, approve, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        Task t = box == null ? null : box.tasks.get(taskId);
        if (t == null) { fail(cb, R.string.err_task_missing); return; }
        if (!currentUid.equals(box.team.leaderUid)) { fail(cb, R.string.err_edit_needs_leader); return; }
        Integer asked = cleanDifficulty(t.difficulty);
        if (asked == null || asked != seen || t.difficultyApproved) { fail(cb, R.string.err_difficulty_missing); return; }
        t.difficulty = approve ? asked : Task.DIFFICULTY_MID;
        t.difficultyApproved = true;
        String who = nz(t.difficultyByUid);
        TaskEditLog l = new TaskEditLog();
        l.logId = id();
        l.taskId = t.taskId;
        l.taskTitle = t.title;
        l.requesterUid = who;
        l.deciderUid = currentUid;
        l.result = approve ? "승인" : "거절";
        l.changes = difficultyLogText(asked, approve);
        l.decidedAt = Timestamp.now();
        l.requestedAt = l.decidedAt;
        box.taskEditLogs.add(l);
        if (!who.isEmpty() && !who.equals(currentUid)) {
            notice(box, approve ? "수정승인" : "수정거절", who, difficultyDecidedBody(t.title, asked, approve)).refId = taskId;
        }
        ok(cb, null);
    }

    // ───────────────────────── 나의 업무노트 (v1.7) ─────────────────────────

    private final Map<String, com.kookmin.happyproject.model.WorkNote> fakeNotes = new HashMap<>();

    /** 내 업무노트를 읽는다. 아직 없으면 빈 노트를 준다 */
    public void loadMyNote(String teamId, RepoCallback<com.kookmin.happyproject.model.WorkNote> cb) {
        if (real != null) { real.loadMyNote(teamId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null || !box.members.containsKey(currentUid())) { fail(cb, R.string.err_project_missing); return; }
        com.kookmin.happyproject.model.WorkNote n = fakeNotes.get(teamId + "/" + currentUid);
        ok(cb, (n == null ? new com.kookmin.happyproject.model.WorkNote() : n).normalized());
    }

    /** 내 업무노트를 통째로 저장한다 */
    public void saveMyNote(String teamId, com.kookmin.happyproject.model.WorkNote note, RepoCallback<Void> cb) {
        if (real != null) { real.saveMyNote(teamId, currentUid(), note, cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null || !box.members.containsKey(currentUid())) { fail(cb, R.string.err_project_missing); return; }
        note.normalized();
        note.updatedAt = Timestamp.now();
        fakeNotes.put(teamId + "/" + currentUid, note);
        ok(cb, null);
    }

    private TaskEditLog logOf(Task t, TaskEdit e, String result) {
        TaskEditLog l = new TaskEditLog();
        l.logId = id();
        l.taskId = t.taskId;
        l.taskTitle = t.title;
        l.requesterUid = e.requesterUid;
        l.deciderUid = currentUid;
        l.result = result;
        l.changes = editSummary(t.title, t.phase, t.estHours, t.priority, t.dueDate, t.detail, t.difficulty, e);
        l.requestedAt = e.createdAt;
        l.decidedAt = Timestamp.now();
        return l;
    }

    /**
     * 지금 값과 요청한 값이 다른 칸만 "이름: A → B" 꼴로 한 줄씩 적는다. 기록에 저장되는 글이라 strings.xml 이 아니라 여기서 만든다.
     * 화면(요청 카드)과 기록이 같은 글을 쓰도록 한곳에 둔다.
     */
    public static String editSummary(String title, String phase, int estHours, String priority, Timestamp dueDate, String detail, TaskEdit e) {
        // 난이도를 모르는 옛 호출. 난이도 줄은 적지 않는다
        return editSummary(title, phase, estHours, priority, dueDate, detail, e.difficulty, e);
    }

    /** 위와 같되 업무의 지금 난이도도 견준다. 요청에 난이도가 없으면(null) 난이도 줄은 적지 않는다 (v1.8) */
    public static String editSummary(String title, String phase, int estHours, String priority, Timestamp dueDate, String detail, Integer difficulty, TaskEdit e) {
        if (e.isRelease()) return "되돌리기 요청 — 승인하면 주인 없는 업무로 돌아가요";
        List<String> lines = new ArrayList<>();
        if (!nz(title).equals(nz(e.title))) lines.add("이름: " + nz(title) + " → " + nz(e.title));
        if (!nz(phase).equals(nz(e.phase))) lines.add("단계: " + nz(phase) + " → " + nz(e.phase));
        if (estHours != e.estHours) lines.add("예상 시간: " + estHours + "시간 → " + e.estHours + "시간");
        if (!nz(priority).equals(nz(e.priority))) lines.add("우선순위: " + nz(priority) + " → " + nz(e.priority));
        String oldDue = dueText(dueDate), newDue = dueText(e.dueDate);
        if (!oldDue.equals(newDue)) lines.add("마감: " + oldDue + " → " + newDue);
        if (!nz(detail).equals(nz(e.detail))) lines.add("내용: " + (nz(detail).isEmpty() ? "없음" : nz(detail)) + " → " + (nz(e.detail).isEmpty() ? "없음" : nz(e.detail)));
        Integer newDifficulty = cleanDifficulty(e.difficulty);
        if (newDifficulty != null && !newDifficulty.equals(cleanDifficulty(difficulty))) {
            lines.add("난이도: " + difficultyName(difficulty) + " → " + difficultyName(newDifficulty));
        }
        if (lines.isEmpty()) return "바뀐 내용이 없어요";
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(l);
        }
        return sb.toString();
    }

    private static String dueText(Timestamp ts) {
        if (ts == null) return "없음";
        return new java.text.SimpleDateFormat("M월 d일", java.util.Locale.KOREA).format(ts.toDate());
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** 1 · 2 · 3 만 난이도다. 그 밖의 값과 null 은 빈 값(null)으로 본다 (v1.8) */
    static Integer cleanDifficulty(Integer d) {
        return d != null && d >= Task.DIFFICULTY_LOW && d <= Task.DIFFICULTY_HIGH ? d : null;
    }

    // 소식 · 기록에 저장되는 글이라 strings.xml 이 아니라 여기서 만든다 (editSummary 와 같은 까닭)
    static String difficultyName(Integer d) {
        Integer c = cleanDifficulty(d);
        if (c == null) return "없음";
        return c == Task.DIFFICULTY_LOW ? "하" : c == Task.DIFFICULTY_HIGH ? "상" : "중";
    }

    static String difficultyAskBody(String title, Integer d) {
        return nz(title) + " 난이도(" + difficultyName(d) + ") 승인을 기다려요";
    }

    static String difficultyDecidedBody(String title, Integer asked, boolean approved) {
        return nz(title) + (approved
                ? " 난이도(" + difficultyName(asked) + ")가 승인됐어요"
                : " 난이도(" + difficultyName(asked) + ") 요청이 거절돼 중으로 정해졌어요");
    }

    static String difficultyLogText(Integer asked, boolean approved) {
        return approved ? "난이도: " + difficultyName(asked) + " 승인"
                : "난이도: " + difficultyName(asked) + " → 중 (거절)";
    }

    /** 아는 항목 키만, 늘 같은 순서로 남긴다. 화면이 순서를 달리 보내도 저장 값이 같게 */
    static List<String> cleanCreditFields(List<String> fields) {
        List<String> out = new ArrayList<>();
        for (String f : Team.CREDIT_FIELDS) if (fields != null && fields.contains(f)) out.add(f);
        return out;
    }

    /** current 가 null 이면 아직 양식을 정하지 않은 팀 — 네 항목이 모두 켜진 것으로 견준다 */
    static boolean sameCreditForm(List<String> current, List<String> next) {
        for (String f : Team.CREDIT_FIELDS) {
            if ((current == null || current.contains(f)) != next.contains(f)) return false;
        }
        return true;
    }

    static String creditFormBody(List<String> fields) {
        List<String> names = new ArrayList<>();
        if (fields.contains(Team.FIELD_HOURS)) names.add("예상 시간");
        if (fields.contains(Team.FIELD_PRIORITY)) names.add("우선순위");
        if (fields.contains(Team.FIELD_DUE)) names.add("마감");
        if (fields.contains(Team.FIELD_DIFFICULTY)) names.add("난이도");
        return "기여도 양식이 바뀌었어요. 지금 항목: " + (names.isEmpty() ? "없음" : android.text.TextUtils.join(" · ", names));
    }

    // 업무 이름이 바뀌면 문서 탭의 칸 이름도 따라 바꾼다. 안 그러면 같은 업무가 두 이름으로 보인다
    private void applyEdit(TeamBox box, Task t, String title, String phase, int estHours, String priority, Timestamp dueDate, String detail) {
        t.title = title;
        t.detail = detail;
        t.phase = phase;
        t.estHours = estHours;
        t.priority = priority == null ? "보통" : priority;
        t.dueDate = dueDate;
        for (Slot s : box.slots.values()) if (t.taskId.equals(s.taskId)) s.title = title;
    }

    public void voteLeader(String teamId, String candidateUid, RepoCallback<Void> cb) {
        if (real != null) {
            if (candidateUid.equals(currentUid())) { fail(cb, R.string.err_vote_self); return; }
            real.voteLeader(teamId, currentUid(), candidateUid, cb);
            return;
        }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        if (candidateUid.equals(currentUid)) { fail(cb, R.string.err_vote_self); return; }
        box.leaderVotes.put(currentUid, candidateUid);
        ok(cb, null);
    }

    /** 재선출 — 표를 모두 비운다. 팀장은 새로 확정될 때까지 그대로 둔다 */
    public void resetLeaderVotes(String teamId, RepoCallback<Void> cb) {
        if (real != null) { real.resetLeaderVotes(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        if (!currentUid().equals(box.team.leaderUid)) { fail(cb, R.string.err_leader_only); return; }
        box.leaderVotes.clear();
        ok(cb, null);
    }

    public void loadLeaderVotes(String teamId, RepoCallback<Map<String, String>> cb) {
        if (real != null) { real.loadLeaderVotes(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        ok(cb, box == null ? new HashMap<>() : new HashMap<>(box.leaderVotes));
    }

    /** 내 역할 한 줄과 자세히를 저장한다. 나만 내 것을 고칠 수 있어서 uid 를 받지 않고 currentUid() 를 쓴다 (v1.5) */
    public void updateMyRole(String teamId, String roleName, String roleDetail, RepoCallback<Void> cb) {
        String uid = currentUid();
        if (real != null) { real.updateMyRole(teamId, uid, roleName, roleDetail, cb); return; }
        TeamBox box = teams.get(teamId);
        Member m = box == null ? null : box.members.get(uid);
        if (m == null) { fail(cb, R.string.err_member_missing); return; }
        m.roleName = roleName;
        m.roleDetail = roleDetail;
        ok(cb, null);
    }

    /** 팀원의 역할을 고친다. 내 것은 누구나, 다른 사람 것은 팀장만 고칠 수 있다 (v1.6 — 11/09 회의) */
    public void updateMemberRole(String teamId, String uid, String roleName, String roleDetail, RepoCallback<Void> cb) {
        String me = currentUid();
        if (real != null) { real.updateMemberRole(teamId, uid, me, roleName, roleDetail, cb); return; }
        TeamBox box = teams.get(teamId);
        Member m = box == null ? null : box.members.get(uid);
        if (m == null) { fail(cb, R.string.err_member_missing); return; }
        if (!uid.equals(me) && !me.equals(box.team.leaderUid)) { fail(cb, R.string.err_role_needs_leader); return; }
        m.roleName = roleName;
        m.roleDetail = roleDetail;
        ok(cb, null);
    }

    /** 이 프로젝트에서 보일 내 이름(닉네임)을 바꾼다. 프로젝트마다 따로라 계정 이름(users)은 건드리지 않는다 */
    public void updateMyName(String teamId, String name, RepoCallback<Void> cb) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > NICKNAME_MAX) { fail(cb, R.string.err_nickname); return; }
        String uid = currentUid();
        if (real != null) { real.updateMyName(teamId, uid, clean, cb); return; }
        TeamBox box = teams.get(teamId);
        Member m = box == null ? null : box.members.get(uid);
        if (m == null) { fail(cb, R.string.err_member_missing); return; }
        for (Notice n : box.notices.values()) {
            String fixed = renamedBody(n.body, n.type, uid.equals(n.senderUid), m.name, clean);
            if (fixed != null) n.body = fixed;
        }
        m.name = clean;
        changed("notices:" + teamId);
        ok(cb, null);
    }

    public static final int NICKNAME_MAX = 12;

    // ───────────────────────── 프로필 사진 (마이페이지, 망다흐바야르) ─────────────────────────
    // 사람마다 한 장만 profilePhotos/{uid} 에 둔다 (팀마다 복사하지 않는다). 값은 96px JPEG 의 base64.
    // 사진만 든 문서라 로그인한 누구나 읽고, 쓰기는 본인만 하도록 규칙을 둔다 (users 문서는 이메일 · 팀 목록이 있어 쓰지 않는다)

    final Map<String, String> photos = new HashMap<>();   // 가짜 저장소 전용

    /** 내 프로필 사진을 바꾼다. null 이면 지운다 */
    public void updateMyPhoto(String photo, RepoCallback<Void> cb) {
        String uid = currentUid();
        if (real != null) { real.updateMyPhoto(uid, photo, cb); return; }
        if (photo == null) photos.remove(uid); else photos.put(uid, photo);
        ok(cb, null);
    }

    /** 한 사람의 프로필 사진. 없으면 null */
    public void loadPhoto(String uid, RepoCallback<String> cb) {
        if (real != null) { real.loadPhoto(uid, cb); return; }
        ok(cb, photos.get(uid));
    }

    /**
     * 옛 이름으로 시작하는 소식 글을 새 이름으로 바꾼 글. 바꿀 게 없으면 null.
     * 본인이 일으킨 소식만 고친다. 타인이 쓴 팀장확정까지 바꾸면 작성자 권한을 넘고 동명이인의 기록도 바뀐다.
     */
    static String renamedBody(String body, String type, boolean mine, String oldName, String newName) {
        if (body == null || oldName == null || oldName.isEmpty() || oldName.equals(newName)) return null;
        if (!mine) return null;
        String prefix = oldName + "님이 ";
        return body.startsWith(prefix) ? newName + body.substring(oldName.length()) : null;
    }

    public void setLeader(String teamId, String uid, RepoCallback<Void> cb) {
        if (real != null) { real.setLeader(teamId, uid, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        Member m = box == null ? null : box.members.get(uid);
        if (m == null) { fail(cb, R.string.err_member_missing); return; }
        String current = currentUid();
        if (box.team.deleting || !box.members.containsKey(current) || (!current.equals(box.team.leaderUid)
                && !(box.team.leaderUid.isEmpty() && current.equals(uid)))) {
            fail(cb, R.string.err_edit_needs_leader); return;
        }
        box.team.leaderUid = uid;
        for (Member each : box.members.values()) each.role = each.uid.equals(uid) ? "팀장" : "팀원";
        notice(box, "팀장확정", "", m.name + "님이 팀장이 되었어요");
        ok(cb, null);
    }

    // ───────────────────────── 제출 칸 ─────────────────────────

    public void loadSlots(String teamId, RepoCallback<List<Slot>> cb) {
        if (real != null) {
            TeamBox box = teams.get(teamId);
            real.loadSlots(teamId, box == null ? new ArrayList<String>() : box.team.phases, cb);
            return;
        }
        TeamBox box = teams.get(teamId);
        List<Slot> out = box == null ? new ArrayList<>() : new ArrayList<>(box.slots.values());
        if (box != null) {
            List<String> order = box.team.phases;
            Collections.sort(out, (a, b) -> {
                int pa = a.phase.isEmpty() ? -1 : order.indexOf(a.phase);
                int pb = b.phase.isEmpty() ? -1 : order.indexOf(b.phase);
                return pa != pb ? Integer.compare(pa, pb) : Integer.compare(a.order, b.order);
            });
        }
        ok(cb, out);
    }

    public void placeSlot(String teamId, String slotId, String phase, int order, RepoCallback<Void> cb) {
        if (real != null) { real.placeSlot(teamId, slotId, phase, order, cb); return; }
        Slot s = slot(teamId, slotId);
        if (s == null) { fail(cb, R.string.err_slot_missing); return; }
        s.phase = phase;
        s.order = order;
        ok(cb, null);
    }

    public void saveSlotLink(String teamId, String slotId, String linkUrl, RepoCallback<Void> cb) {
        if (real != null) {
            TeamBox box = teams.get(teamId);
            String who = nameOf(box, currentUid());
            real.saveSlotLink(teamId, slotId, linkUrl, currentUid(), title -> who + "님이 " + withObjectParticle(title) + " 올렸어요", cb);
            return;
        }
        TeamBox box = teams.get(teamId);
        Slot s = slot(teamId, slotId);
        if (s == null) { fail(cb, R.string.err_slot_missing); return; }
        s.linkUrl = linkUrl;
        s.assigneeUid = currentUid;
        s.filledAt = Timestamp.now();
        notice(box, "문서등록", "", nameOf(box, currentUid) + "님이 " + withObjectParticle(s.title) + " 올렸어요");
        ok(cb, null);
    }

    /**
     * 폴더 안에 파일 링크(드롭박스 등)를 바로 넣는다. 업무 없이 생기는 칸이라 taskId 는 "" 이고 처음부터 채워져 있다.
     * 대화 탭 소식은 saveSlotLink 와 같은 "문서등록" (v1.6)
     */
    public void addFileLink(String teamId, String phase, String title, String linkUrl, int order, RepoCallback<Void> cb) {
        TeamBox box = teams.get(teamId);
        String uid = currentUid();
        String body = nameOf(box, uid) + "님이 " + withObjectParticle(title) + " 올렸어요";
        Slot s = new Slot();
        s.slotId = id();
        s.title = title;
        s.phase = phase;
        s.order = order;
        s.assigneeUid = uid;
        s.fileId = "";
        s.linkUrl = linkUrl;
        s.taskId = "";
        s.filledAt = Timestamp.now();
        if (real != null) { real.addFileLink(teamId, s, body, cb); return; }
        if (box == null) { fail(cb, R.string.err_slot_missing); return; }
        box.slots.put(s.slotId, s);
        notice(box, "문서등록", "", body);
        ok(cb, null);
    }

    /** 업무 없이 넣은 파일 칸을 통째로 지운다. 업무에서 생긴 칸은 지우지 않고 clearSlotLink 로 비운다 (v1.6) */
    public void deleteFileSlot(String teamId, String slotId, RepoCallback<Void> cb) {
        if (real != null) { real.deleteFileSlot(teamId, slotId, cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null || box.slots.remove(slotId) == null) { fail(cb, R.string.err_slot_missing); return; }
        ok(cb, null);
    }

    public void clearSlotLink(String teamId, String slotId, RepoCallback<Void> cb) {
        if (real != null) { real.clearSlotLink(teamId, slotId, cb); return; }
        Slot s = slot(teamId, slotId);
        if (s == null) { fail(cb, R.string.err_slot_missing); return; }
        s.linkUrl = "";
        // 비운 칸에 옛 사람 · 날짜가 남아 있으면 "누가 채웠다"로 잘못 보인다
        s.assigneeUid = "";
        s.filledAt = null;
        ok(cb, null);
    }

    // ───────────────────────── 회의 ─────────────────────────

    public void loadPoll(String teamId, RepoCallback<MeetingPoll> cb) {
        if (real != null) { real.loadPoll(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        ok(cb, box == null ? null : box.poll);
    }

    /** 팀에 회의 투표가 없을 때 누구든 시작한다. 이미 있으면 그것을 돌려준다 */
    public void createPoll(String teamId, String title, RepoCallback<MeetingPoll> cb) {
        if (real != null) { real.createPoll(teamId, title, cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        if (box.poll == null) {
            MeetingPoll p = new MeetingPoll();
            p.pollId = id();
            p.title = title;
            p.from = Timestamp.now();
            p.to = daysFromNow(7);
            p.minutes = 60;
            p.confirmedSlot = "";
            box.poll = p;
            box.votes.clear();
        }
        ok(cb, box.poll);
    }

    public void loadVotes(String teamId, String pollId, RepoCallback<Map<String, List<String>>> cb) {
        if (real != null) { real.loadVotes(teamId, pollId, cb); return; }
        ok(cb, copyVotes(teams.get(teamId)));
    }

    public Subscription listenVotes(String teamId, String pollId, RepoCallback<Map<String, List<String>>> cb) {
        if (real != null) return real.listenVotes(teamId, pollId, cb);
        return listen("votes:" + teamId, cb, () -> loadVotes(teamId, pollId, cb));
    }

    public void saveMySlots(String teamId, String pollId, List<String> slotKeys, RepoCallback<Void> cb) {
        if (real != null) { real.saveMySlots(teamId, pollId, currentUid(), slotKeys, cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null || box.poll == null) { fail(cb, R.string.err_poll_missing); return; }
        box.votes.put(currentUid, new ArrayList<>(slotKeys));
        ok(cb, null);
        changed("votes:" + teamId);
    }

    public void confirmMeeting(String teamId, String pollId, String slotKey, RepoCallback<Void> cb) {
        if (real != null) {
            if (slotKey == null || !slotKey.matches("[월화수목금]-(9|1[0-7])")) { fail(cb, R.string.err_bad_slot); return; }
            real.confirmMeeting(teamId, pollId, slotKey, currentUid(), cb);
            return;
        }
        TeamBox box = teams.get(teamId);
        if (box == null || box.poll == null) { fail(cb, R.string.err_poll_missing); return; }
        if (!currentUid.equals(box.team.leaderUid)) { fail(cb, R.string.err_leader_only); return; }
        if (slotKey == null || !slotKey.matches("[월화수목금]-(9|1[0-7])")) { fail(cb, R.string.err_bad_slot); return; }
        box.poll.confirmedSlot = slotKey;
        String[] p = slotKey.split("-");
        notice(box, "회의확정", "", "회의가 " + p[0] + "요일 " + p[1] + "시로 정해졌어요");
        ok(cb, null);
    }

    // ───────────────────────── 기한 조정 ─────────────────────────

    public void loadDelayRequests(String teamId, RepoCallback<List<DelayRequest>> cb) {
        if (real != null) { real.loadDelayRequests(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        List<DelayRequest> out = new ArrayList<>();
        if (box != null && box.members.containsKey(currentUid())) for (DelayRequest req : box.delays.values()) {
            if (!"팀장에게만".equals(req.scope) || currentUid().equals(req.requesterUid)
                    || currentUid().equals(box.team.leaderUid)) out.add(req);
        }
        ok(cb, out);
    }

    public void sendDelayRequest(String teamId, DelayRequest req, RepoCallback<Void> cb) {
        if (real != null) { real.sendDelayRequest(teamId, req, currentUid(), nameOf(teams.get(teamId), currentUid()), cb); return; }
        TeamBox box = teams.get(teamId);
        Task t = task(teamId, req.taskId);
        if (box == null || t == null) { fail(cb, R.string.err_task_missing); return; }
        if (!currentUid().equals(t.assigneeUid)) { fail(cb, R.string.err_not_my_task); return; }
        if (t.confirmed && !currentUid().equals(box.team.leaderUid)) { fail(cb, R.string.delay_confirmed); return; }
        // 팀장이 없는데 "팀장에게만"으로 보내면 받는 사람이 비어 팀 전체에 알려진다. 화면이 먼저 묻고(기한조정 F-11), 여기서도 막는다
        if ("팀장에게만".equals(req.scope) && box.team.leaderUid.isEmpty()) { fail(cb, R.string.err_no_leader); return; }
        // 팀장이 "팀장에게만"으로 보내면 받는 사람이 자기 자신뿐이다. 화면이 칩을 숨기고(기한조정 E-8) 여기서도 막는다
        if ("팀장에게만".equals(req.scope) && box.team.leaderUid.equals(currentUid)) { fail(cb, R.string.err_leader_self); return; }
        req.reqId = id();
        req.requesterUid = currentUid;
        req.oldDue = t.dueDate;
        req.reason = req.reason == null ? "" : req.reason;
        req.scope = req.scope == null ? "팀 전체" : req.scope;
        req.audience = "팀장에게만".equals(req.scope) ? "leader" : "team";
        req.acks = new ArrayList<>();
        req.createdAt = Timestamp.now();
        box.delays.put(req.reqId, req);
        t.dueDate = req.newDue;
        // 기다리는 내 수정 요청이 옛 기한을 들고 있으면 승인 때 되돌아간다. 실제 저장소와 같이 함께 맞춘다 (11/24)
        TaskEdit pending = box.taskEdits.get(req.taskId);
        if (pending != null && currentUid.equals(pending.requesterUid) && !pending.isRelease()) pending.dueDate = req.newDue;
        String target = "팀장에게만".equals(req.scope) ? box.team.leaderUid : "";
        Notice sent = notice(box, "지연요청", target, nameOf(box, currentUid) + "님이 " + t.title + " 기한 조정을 요청했어요");
        sent.refId = req.reqId;
        req.noticeId = sent.noticeId;
        ok(cb, null);
    }

    public void ackDelayRequest(String teamId, String reqId, RepoCallback<Void> cb) {
        if (real != null) { real.ackDelayRequest(teamId, reqId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        DelayRequest r = box == null ? null : box.delays.get(reqId);
        if (r == null || !box.members.containsKey(currentUid())) { fail(cb, R.string.err_request_missing); return; }
        if ("팀장에게만".equals(r.scope) && !currentUid().equals(r.requesterUid)
                && !currentUid().equals(box.team.leaderUid)) { fail(cb, R.string.err_request_missing); return; }
        if (!r.acks.contains(currentUid)) r.acks.add(currentUid);
        ok(cb, null);
        changed("notices:" + teamId);
    }

    // ───────────────────────── 대화와 소식 ─────────────────────────

    public void loadMessages(String teamId, RepoCallback<List<Message>> cb) {
        if (real != null) { real.loadMessages(teamId, cb); return; }
        TeamBox box = teams.get(teamId);
        ok(cb, box == null ? new ArrayList<>() : new ArrayList<>(box.messages));
    }

    public Subscription listenMessages(String teamId, RepoCallback<List<Message>> cb) {
        if (real != null) return real.listenMessages(teamId, cb);
        return listen("messages:" + teamId, cb, () -> loadMessages(teamId, cb));
    }

    public void sendMessage(String teamId, String body, RepoCallback<Message> cb) {
        if (real != null) { real.sendMessage(teamId, currentUid(), body.trim(), cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        Message m = message(box, currentUid, body.trim(), Timestamp.now());
        ok(cb, m);
        changed("messages:" + teamId);
    }

    // ───────────────────────── 채팅방 (11/16) ─────────────────────────
    // "전체" 방은 위의 loadMessages · listenMessages · sendMessage 를 그대로 쓴다. 아래는 그 밖의 방이다.

    /** "전체"를 뺀 방은 프로젝트마다 이만큼까지 */
    public static final int MAX_ROOMS = 5;
    /** 방 이름 글자 수. 방 줄의 칩 하나에 들어가는 길이 */
    public static final int ROOM_NAME_MAX = 20;

    /** 목록은 즉시 그리되 방 부재·삭제 판단은 서버 확인 뒤에만 하려는 화면용 콜백이다. */
    public interface RoomsCallback extends RepoCallback<List<ChatRoom>> {
        void onRoomsResult(List<ChatRoom> rooms, boolean serverConfirmed);
        @Override default void onResult(List<ChatRoom> rooms) { onRoomsResult(rooms, true); }
    }

    /** 지워지지 않은 방을 만든 순서로. "전체"는 들어 있지 않다 */
    public Subscription listenRooms(String teamId, RepoCallback<List<ChatRoom>> cb) {
        if (real != null) return real.listenRooms(teamId, currentUid(), cb);
        return listen("rooms:" + teamId, cb, () -> {
            TeamBox box = teams.get(teamId);
            List<ChatRoom> out = new ArrayList<>();
            if (box != null) for (ChatRoom r : box.rooms.values()) out.add(copyRoom(r));
            ok(cb, out);
        });
    }

    /** 팀원 누구나. 만든 사람은 바로 들어간 것으로 한다. 다섯 개가 차 있으면 onError */
    public void createRoom(String teamId, String name, RepoCallback<ChatRoom> cb) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > ROOM_NAME_MAX) { fail(cb, R.string.err_room_name); return; }
        if (real != null) { real.createRoom(teamId, clean, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null || !box.members.containsKey(currentUid)) { fail(cb, R.string.err_room_not_member); return; }
        if (box.rooms.size() >= MAX_ROOMS) { fail(cb, R.string.err_room_full); return; }
        ChatRoom r = new ChatRoom();
        r.roomId = id();
        r.name = clean;
        r.creatorUid = currentUid;
        r.participantUids.add(currentUid);
        r.createdAt = Timestamp.now();
        box.rooms.put(r.roomId, r);
        ok(cb, copyRoom(r));
        changed("rooms:" + teamId);
    }

    /** 누구나 언제든. 이미 들어와 있어도 성공이다. 나가기는 없다 */
    public void joinRoom(String teamId, String roomId, RepoCallback<Void> cb) {
        if (real != null) { real.joinRoom(teamId, roomId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null || !box.members.containsKey(currentUid)) { fail(cb, R.string.err_room_not_member); return; }
        ChatRoom r = box.rooms.get(roomId);
        if (r == null) { fail(cb, R.string.err_room_missing); return; }
        if (!r.participantUids.contains(currentUid)) r.participantUids.add(currentUid);
        ok(cb, null);
        changed("rooms:" + teamId);
    }

    /** 만든 사람만. 그 방의 글도 함께 지운다 */
    public void deleteRoom(String teamId, String roomId, RepoCallback<Void> cb) {
        if (real != null) { real.deleteRoom(teamId, roomId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        ChatRoom r = box == null ? null : box.rooms.get(roomId);
        if (r == null) { fail(cb, R.string.err_room_missing); return; }
        if (!box.members.containsKey(currentUid)) { fail(cb, R.string.err_room_not_member); return; }
        if (!currentUid.equals(r.creatorUid)) { fail(cb, R.string.err_room_not_creator); return; }
        box.rooms.remove(roomId);
        box.roomMessages.remove(roomId);
        ok(cb, null);
        changed("rooms:" + teamId);
        changed("roomMessages:" + teamId + ":" + roomId);
    }

    /** 들어가지 않은 사람도 읽을 수 있다 */
    public Subscription listenRoomMessages(String teamId, String roomId, RepoCallback<List<Message>> cb) {
        if (real != null) return real.listenRoomMessages(teamId, roomId, cb);
        return listen("roomMessages:" + teamId + ":" + roomId, cb, () -> {
            TeamBox box = teams.get(teamId);
            List<Message> list = box == null ? null : box.roomMessages.get(roomId);
            ok(cb, list == null ? new ArrayList<>() : new ArrayList<>(list));
        });
    }

    /** 들어온 사람만. 안 들어왔거나 방이 지워졌으면 onError */
    public void sendRoomMessage(String teamId, String roomId, String body, RepoCallback<Message> cb) {
        if (real != null) { real.sendRoomMessage(teamId, roomId, currentUid(), body.trim(), cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null || !box.members.containsKey(currentUid)) { fail(cb, R.string.err_room_not_member); return; }
        ChatRoom r = box.rooms.get(roomId);
        if (r == null) { fail(cb, R.string.err_room_missing); return; }
        if (!r.participantUids.contains(currentUid)) { fail(cb, R.string.err_room_need_join); return; }
        Message m = new Message();
        m.msgId = id();
        m.senderUid = currentUid;
        m.body = body.trim();
        m.createdAt = Timestamp.now();
        List<Message> list = box.roomMessages.get(roomId);
        if (list == null) { list = new ArrayList<>(); box.roomMessages.put(roomId, list); }
        list.add(m);
        ok(cb, m);
        changed("roomMessages:" + teamId + ":" + roomId);
    }

    // 화면이 받은 방을 고쳐도 저장소 값이 바뀌지 않게 한다 (실제 Firestore 는 늘 새 객체를 준다)
    private static ChatRoom copyRoom(ChatRoom r) {
        ChatRoom c = new ChatRoom();
        c.roomId = r.roomId;
        c.name = r.name;
        c.creatorUid = r.creatorUid;
        c.participantUids = new ArrayList<>(r.participantUids);
        c.createdAt = r.createdAt;
        c.deletedAt = r.deletedAt;
        return c;
    }

    public void loadNotices(String teamId, RepoCallback<List<Notice>> cb) {
        if (real != null) { real.loadNotices(teamId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        List<Notice> out = new ArrayList<>();
        if (box != null && box.members.containsKey(currentUid())) {
            for (Notice n : box.notices.values()) {
                if ("지연요청".equals(n.type) && !n.targetUid.isEmpty()) {
                    if (currentUid().equals(n.senderUid) || currentUid().equals(box.team.leaderUid)) out.add(n);
                } else if (n.targetUid.isEmpty() || n.targetUid.equals(currentUid)) out.add(n);
            }
        }
        ok(cb, out);
    }

    public Subscription listenNotices(String teamId, RepoCallback<List<Notice>> cb) {
        if (real != null) return real.listenNotices(teamId, currentUid(), cb);
        return listen("notices:" + teamId, cb, () -> loadNotices(teamId, cb));
    }

    public void loadMyNotices(RepoCallback<List<Notice>> cb) {
        if (real != null) {
            User mine = users.get(currentUid());
            real.loadMyNotices(currentUid(), mine == null ? new ArrayList<String>() : mine.teamIds, cb);
            return;
        }
        List<Notice> out = new ArrayList<>();
        User me = users.get(currentUid);
        if (me != null) {
            for (String id : me.teamIds) {
                TeamBox box = teams.get(id);
                if (box == null || !box.members.containsKey(currentUid())) continue;
                for (Notice n : box.notices.values()) {
                    if ("지연요청".equals(n.type) && !n.targetUid.isEmpty()) {
                        if (currentUid().equals(n.senderUid) || currentUid().equals(box.team.leaderUid)) out.add(n);
                    } else if (n.targetUid.isEmpty() || n.targetUid.equals(currentUid)) out.add(n);
                }
            }
        }
        Collections.sort(out, (a, b) -> b.createdAt.compareTo(a.createdAt));
        ok(cb, out);
    }

    public void addNotice(String teamId, Notice notice, RepoCallback<Void> cb) {
        if (real != null) { real.addNotice(teamId, notice, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        Notice saved = notice(box, notice.type, notice.targetUid == null ? "" : notice.targetUid, notice.body);
        if (notice.refId != null) saved.refId = notice.refId;
        saved.senderUid = currentUid();
        ok(cb, null);
    }

    public void markNoticeRead(String teamId, String noticeId, RepoCallback<Void> cb) {
        if (real != null) { real.markNoticeRead(teamId, noticeId, currentUid(), cb); return; }
        TeamBox box = teams.get(teamId);
        Notice n = box == null ? null : box.notices.get(noticeId);
        if (n == null || !box.members.containsKey(currentUid())) { fail(cb, R.string.err_notice_missing); return; }
        if ("지연요청".equals(n.type) && !n.targetUid.isEmpty() && !currentUid().equals(n.senderUid)
                && !currentUid().equals(box.team.leaderUid)) { fail(cb, R.string.err_notice_missing); return; }
        if (!n.readBy.contains(currentUid)) n.readBy.add(currentUid);
        ok(cb, null);
    }

    public void bumpCondition(String teamId, String week, String level, RepoCallback<Void> cb) {
        if (real != null) { real.bumpCondition(teamId, week, level, cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        Condition c = conditionOf(box, week);
        Integer n = c.counts.get(level);
        c.counts.put(level, n == null ? 1 : n + 1);
        ok(cb, null);
    }

    public void loadCondition(String teamId, String week, RepoCallback<Condition> cb) {
        if (real != null) { real.loadCondition(teamId, week, cb); return; }
        TeamBox box = teams.get(teamId);
        if (box == null) { fail(cb, R.string.err_project_missing); return; }
        ok(cb, conditionOf(box, week));
    }

    // ───────────────────────── 가짜 저장소 안쪽 ─────────────────────────
    // DemoData도 같은 메서드로 샘플을 쌓는다. 화면은 여기를 부르지 않는다.

    User newUser(String name, String email) {
        User u = new User();
        u.uid = id();
        u.name = name;
        u.email = email;
        u.color = AVATAR_COLORS[users.size() % AVATAR_COLORS.length];
        u.createdAt = Timestamp.now();
        u.teamIds = new ArrayList<>();
        users.put(u.uid, u);
        return u;
    }

    TeamBox newTeam(String name, String template, Timestamp due) {
        TeamBox box = new TeamBox();
        Team t = new Team();
        t.teamId = id();
        t.name = name;
        t.leaderUid = "";
        t.inviteCode = newInviteCode();
        t.dueDate = due;
        t.template = template;
        t.phases = new ArrayList<>();
        Collections.addAll(t.phases, Templates.phases(template));
        box.team = t;
        teams.put(t.teamId, box);
        return box;
    }

    /** users.teamIds와 members를 함께 고친다 — 한쪽만 고치면 홈 목록이 틀어진다 (마스터 8.4) */
    void addMember(TeamBox box, User u, String role) {
        Member m = new Member();
        m.uid = u.uid;
        m.role = role;
        m.weeklyHours = 8;
        m.roleName = "";
        m.roleDetail = "";
        m.name = u.name;
        m.color = u.color;
        box.members.put(u.uid, m);
        // 실제 모드의 거울은 일부 멤버만 담을 수 있다. 메모리 모드에서만 목록으로 인원을 맞춘다.
        if (real == null) box.team.memberCount = box.members.size();
        if (!u.teamIds.contains(box.team.teamId)) u.teamIds.add(box.team.teamId);
    }

    Task newTask(TeamBox box, String title, String phase, int hours, String priority) {
        Task t = new Task();
        t.taskId = id();
        t.title = title;
        t.phase = phase;
        t.estHours = hours;
        t.priority = priority;
        t.assigneeUid = "";
        t.status = "대기";
        t.dependsOn = new ArrayList<>();
        box.tasks.put(t.taskId, t);
        return t;
    }

    Slot newSlot(TeamBox box, String title, String phase, int order) {
        Slot s = new Slot();
        s.slotId = id();
        s.title = title;
        s.phase = phase;
        s.order = order;
        s.assigneeUid = "";
        s.fileId = "";
        s.linkUrl = "";
        s.taskId = "";
        box.slots.put(s.slotId, s);
        return s;
    }

    Message message(TeamBox box, String senderUid, String body, Timestamp at) {
        Message m = new Message();
        m.msgId = id();
        m.senderUid = senderUid;
        m.body = body;
        m.createdAt = at;
        box.messages.add(m);
        return m;
    }

    Notice notice(TeamBox box, String type, String targetUid, String body) {
        return notice(box, type, targetUid, body, Timestamp.now());
    }

    Notice notice(TeamBox box, String type, String targetUid, String body, Timestamp at) {
        Notice n = new Notice();
        n.noticeId = id();
        n.teamId = box.team.teamId;
        n.type = type;
        n.targetUid = targetUid;
        n.senderUid = currentUid;
        n.refId = "";
        n.readBy = new ArrayList<>();
        n.body = body;
        n.createdAt = at;
        n.audience = "지연요청".equals(type) && targetUid != null && !targetUid.isEmpty() ? "leader" : "team";
        box.notices.put(n.noticeId, n);
        changed("notices:" + box.team.teamId);
        return n;
    }

    User userByEmail(String email) {
        for (User u : users.values()) if (u.email.equals(email)) return u;
        return null;
    }

    /**
     * 템플릿 업무의 기한 — 오늘부터 팀 마감까지를 단계 수로 나눠 단계마다 끝날 날을 준다.
     * 기한이 없으면 기한 조정 · 이번 주 마감 · 늦어짐 · D-day 가 전부 동작하지 않는다. 팀 마감이 없으면 업무 기한도 비워 둔다.
     */
    static Timestamp phaseDue(Timestamp teamDue, int index, int count) {
        if (teamDue == null) return null;
        long now = System.currentTimeMillis();
        long end = teamDue.toDate().getTime();
        if (end <= now) return teamDue;
        return new Timestamp(new Date(now + (end - now) * (index + 1) / count));
    }

    static Timestamp daysFromNow(int days) {
        return new Timestamp(new Date(System.currentTimeMillis() + days * 24L * 60 * 60 * 1000));
    }

    // colors.xml 의 avatar_1~5 와 같은 값. Member.color 는 Firestore 에 문자열로 저장되고 저장소에는 Context 가 없어서 여기 따로 둔다
    private static final String[] AVATAR_COLORS = {"#1E9E6A", "#7C4DFF", "#E8851A", "#2F80ED", "#D9467A"};

    // 0 O 1 I L은 서로 헷갈려서 쓰지 않는다 (마스터 8.2)
    private static final String CODE_CHARS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private final SecureRandom random = new SecureRandom();

    private String newInviteCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        return sb.toString();
    }

    // 소식 본문은 데이터로 저장되는 글이라 strings.xml 이 아니라 여기서 만든다. 받침에 따라 을/를을 고른다
    static String withObjectParticle(String word) {
        if (word == null || word.isEmpty()) return "";
        char last = word.charAt(word.length() - 1);
        if (last < 0xAC00 || last > 0xD7A3) return word + "을(를)";
        return word + (((last - 0xAC00) % 28) == 0 ? "를" : "을");
    }

    private static String id() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private Task task(String teamId, String taskId) {
        TeamBox box = teams.get(teamId);
        return box == null ? null : box.tasks.get(taskId);
    }

    private Slot slot(String teamId, String slotId) {
        TeamBox box = teams.get(teamId);
        return box == null ? null : box.slots.get(slotId);
    }

    private int countUnplaced(TeamBox box) {
        int n = 0;
        for (Slot s : box.slots.values()) if (s.phase.isEmpty()) n++;
        return n;
    }

    private String nameOf(TeamBox box, String uid) {
        Member m = box == null ? null : box.members.get(uid);
        return m == null ? "누군가" : m.name;
    }

    private Condition conditionOf(TeamBox box, String week) {
        Condition c = box.conditions.get(week);
        if (c == null) {
            c = new Condition();
            c.week = week;
            c.counts = new LinkedHashMap<>();
            for (String k : new String[]{"여유", "괜찮음", "빠듯", "버거움"}) c.counts.put(k, 0);
            box.conditions.put(week, c);
        }
        return c;
    }

    private Map<String, List<String>> copyVotes(TeamBox box) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (box != null) for (Map.Entry<String, List<String>> e : box.votes.entrySet()) {
            out.put(e.getKey(), new ArrayList<>(e.getValue()));
        }
        return out;
    }

    private <T> void ok(RepoCallback<T> cb, T data) {
        main.post(() -> cb.onResult(data));
    }

    private <T> void fail(RepoCallback<T> cb, @StringRes int message) {
        main.post(() -> cb.onError(new RepoException(message)));
    }

    private <T> Subscription listen(String key, RepoCallback<T> cb, Runnable reload) {
        Listener<T> l = new Listener<>(cb, reload);
        List<Listener<?>> list = listeners.get(key);
        if (list == null) { list = new ArrayList<>(); listeners.put(key, list); }
        list.add(l);
        reload.run();
        final List<Listener<?>> owner = list;
        return () -> owner.remove(l);
    }

    private void changed(String key) {
        List<Listener<?>> list = listeners.get(key);
        if (list == null) return;
        for (Listener<?> l : new ArrayList<>(list)) l.reload.run();
    }

    // 출시용 계정 기능은 AccountOps에 두어 기존 저장소 구현과 수정 범위를 나눈다 (11/23).
    public void sendPasswordReset(String email, RepoCallback<Void> cb) {
        AccountOps.sendPasswordReset(email, cb);
    }

    public void loadAccountDeleteCheck(RepoCallback<com.kookmin.happyproject.model.AccountDeleteCheck> cb) {
        AccountOps.loadAccountDeleteCheck(cb);
    }

    public void deleteAccount(String password, RepoCallback<Void> cb) {
        String uid = currentUid();
        AccountOps.deleteAccount(password, new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                // 메모리 구현의 노트는 팀을 이미 나간 경우까지 소유자 기준으로 지운다.
                fakeNotes.keySet().removeIf(key -> key.endsWith("/" + uid));
                cb.onResult(null);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    public boolean isEmailVerified() {
        return AccountOps.isEmailVerified();
    }

    public void resendEmailVerification(RepoCallback<Void> cb) {
        AccountOps.resendEmailVerification(cb);
    }

    public void refreshEmailVerification(RepoCallback<Boolean> cb) {
        AccountOps.refreshEmailVerification(cb);
    }

    public void signInForAccount(String email, String password, RepoCallback<User> cb) {
        AccountOps.signIn(email, password, cb);
    }

    public void signUpWithConsent(String name, String email, String password, String termsVersion, RepoCallback<User> cb) {
        AccountOps.signUp(name, email, password, termsVersion, cb);
    }

    public void changeAccountPassword(String currentPassword, String newPassword, RepoCallback<Void> cb) {
        AccountOps.changePassword(currentPassword, newPassword, cb);
    }


    public void clearAccountLocalCache(RepoCallback<Void> cb) {
        AccountOps.clearLocalCache(new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                // 종료된 Firestore 인스턴스를 다음 로그인에서 다시 쓰지 않도록 저장소도 새로 만든다.
                if (Backend.REAL) {
                    users.clear(); teams.clear(); photos.clear(); fakeNotes.clear(); listeners.clear();
                    instance = null;
                }
                cb.onResult(null);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }


    public void prepareAccountStartup() {
        AccountOps.prepareStartup();
    }

    /** 서버가 이 계정을 살아 있다고 답한 지 얼마 안 됐는가(10분). 화면에 들어올 때마다 다시 묻지 않으려고 쓴다 */
    public boolean accountCheckedRecently() {
        return !Backend.REAL || AccountOps.recentlyActive(currentUid());
    }

    /** 마지막 loadMyTeams 결과가 서버에서 확인된 목록인가. false 면 빠진 프로젝트가 있을 수 있으니 고른 프로젝트를 바꾸지 않는다 */
    public boolean myTeamsConfirmed() {
        return real == null || real.myTeamsConfirmed();
    }

    /**
     * 서버에서 내 계정을 다시 확인한다. 다른 기기에서 탈퇴를 마쳤으면 account_delete_resume 오류가 온다.
     * 연결이 없으면 이 기기에 남은 정보로 성공을 돌려주므로, 화면은 오류가 "탈퇴"일 때만 로그인으로 보낸다.
     */
    public void refreshAccount(RepoCallback<User> cb) {
        String uid = currentUid();
        if (uid.isEmpty()) { fail(cb, R.string.err_need_login); return; }
        if (!Backend.REAL) { ok(cb, users.get(uid)); return; }
        AccountOps.loadActiveUser(uid, currentEmail(), cb);
    }

}
