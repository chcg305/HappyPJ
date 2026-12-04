package com.kookmin.happyproject.data;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.Filter;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.firestore.WriteBatch;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.ChatRoom;
import com.kookmin.happyproject.model.Condition;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.MeetingPoll;
import com.kookmin.happyproject.model.Message;
import com.kookmin.happyproject.model.Member;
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
import java.util.Map;
import java.util.function.Function;
import java.util.List;

/**
 * 진짜 Firebase로 옮긴 메서드(① 로그인 · 팀)의 안쪽. 화면은 이 클래스를 모르고 FirestoreRepo만 부른다.
 *
 * 아직 안 옮긴 메서드(업무 · 대화 등)는 FirestoreRepo의 앱 메모리를 쓰므로, 여기서 가져온 팀 · 사용자 · 팀원을
 * FirestoreRepo 쪽에도 같이 넣어 둔다("거울"). 그래야 옮기지 않은 탭도 진짜 팀 ID로 동작한다.
 * ②~⑥을 옮기면 거울은 필요 없어진다.
 *
 * Firestore 콜백은 원래 메인 스레드로 오므로 가짜처럼 따로 post 하지 않는다.
 */
final class RealBackend {

    private final FirestoreRepo repo;
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    RealBackend(FirestoreRepo repo) {
        this.repo = repo;
        // 보안 규칙 시험용. 다른 Firestore 호출보다 먼저 한 번만 걸어야 한다 (Backend.EMULATOR)
        if (Backend.EMULATOR) {
            auth.useEmulator(Backend.EMULATOR_HOST, 9099);
            db.useEmulator(Backend.EMULATOR_HOST, 8080);
        }
    }

    String uid() {
        FirebaseUser u = auth.getCurrentUser();
        return u == null ? "" : u.getUid();
    }

    /** 인증에 남아 있는 값이라 users 문서를 읽기 전에도 바로 안다 */
    String email() {
        FirebaseUser u = auth.getCurrentUser();
        return u == null || u.getEmail() == null ? "" : u.getEmail();
    }

    // ───────────────────────── 계정 ─────────────────────────

    void signUp(String name, String email, String password, RepoCallback<User> cb) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(r -> {
                    User u = new User();
                    u.uid = r.getUser().getUid();
                    u.name = name;
                    u.email = email;
                    u.color = FirestoreRepo.avatarColor(repo.users.size());
                    u.createdAt = Timestamp.now();
                    u.teamIds = new ArrayList<>();
                    // 최초 쓰기는 동의 없는 User이며 AccountOps가 서버 시각 동의를 저장한 뒤 가입을 완료한다.
                    db.collection("users").document(docId(u.uid)).set(u)
                            .addOnSuccessListener(v -> { mirrorUser(u); cb.onResult(u); })
                            .addOnFailureListener(e -> cb.onError(asRepo(e)));
                })
                .addOnFailureListener(e -> cb.onError(authError(e)));
    }

    void signIn(String email, String password, RepoCallback<User> cb) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(r -> loadMe(r.getUser().getUid(), email, cb))
                .addOnFailureListener(e -> cb.onError(authError(e)));
    }

    void signOut() {
        auth.signOut();
        // 같은 계정으로 다시 로그인해도 지난 확인 시각을 이어 쓰지 않는다
        AccountOps.forgetActive();
        teamsConfirmed = false;
    }

    private void loadMe(String uid, String emailIfNew, RepoCallback<User> cb) {
        AccountOps.loadActiveUser(uid, emailIfNew, cb);
    }

    /**
     * 내 사용자 정보가 필요한 작업의 시작. 서버에서 확인한 지 10분이 안 된 메모리 사본이 있으면 그것을 쓰고,
     * 아니면 서버에서 다시 읽는다(다른 기기에서 탈퇴했는지도 이때 확인한다). 호출마다 서버 트랜잭션으로 확인하면
     * 읽기가 늘고 오프라인에서는 저장된 목록도 열 수 없다. 연결이 없을 때는 loadMe 가 기기에 남은 정보로 이어 준다.
     * 탈퇴한 계정의 쓰기는 서버 규칙이 막는다.
     */
    private void withMe(RepoCallback<?> cb, MeTask task) {
        String uid = uid();
        if (uid.isEmpty()) { cb.onError(new RepoException(R.string.err_need_login)); return; }
        User me = repo.users.get(uid);
        if (me != null && AccountOps.recentlyActive(uid)) { task.run(me); return; }
        loadMe(uid, email(), new RepoCallback<User>() {
            @Override public void onResult(User u) { task.run(u); }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    private interface MeTask { void run(User me); }

    // ───────────────────────── 팀 ─────────────────────────

    /** 팀을 만들기 전에 한도를 서버 값으로 확인한다 (data/Limits). 이름이 너무 길어도 막는다 */
    void checkCanCreate(String name, RepoCallback<Void> cb) {
        Limits lim = Limits.of(null);
        if (name.trim().length() > lim.maxNameChars) { cb.onError(new RepoException(R.string.err_limit_text)); return; }
        String uid = uid();
        if (uid.isEmpty()) { cb.onError(new RepoException(R.string.err_need_login)); return; }
        db.collection("users").document(docId(uid)).get().addOnSuccessListener(doc -> {
            User u = doc.toObject(User.class);
            int joined = u == null || u.teamIds == null ? 0 : u.teamIds.size();
            if (joined >= lim.maxJoined) cb.onError(new RepoException(R.string.err_limit_joined));
            else cb.onResult(null);
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 가짜 쪽에서 팀 틀(box)을 만들어 준 것을 Firestore에 쓴다. 팀 · 팀원 · 내 teamIds를 한 묶음(batch)으로 쓴다 (마스터 8.4) */
    void saveNewTeam(FirestoreRepo.TeamBox box, User me, RepoCallback<Team> cb) {
        Team team = box.team;
        Member m = box.members.get(me.uid);
        team.plan = Limits.FREE_PLAN;
        team.memberCount = 1;
        team.invitePublished = true;
        // 같은 계정의 여러 기기에서 동시에 만들어도 합계 5개를 넘지 않게 한다.
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            DocumentReference userRef = db.collection("users").document(docId(me.uid));
            User fresh = tx.get(userRef).toObject(User.class);
            if (fresh != null && fresh.teamIds != null && fresh.teamIds.size() >= Limits.of(null).maxJoined)
                return R.string.err_limit_joined;
            tx.set(db.collection("teams").document(docId(team.teamId)), team);
            tx.set(db.collection("teams").document(docId(team.teamId)).collection("members").document(docId(me.uid)), m);
            // 팀원이 아닌 사람이 코드로 볼 수 있는 것은 이 안내 문서 하나뿐이다 (보안 규칙)
            tx.set(db.collection("inviteCodes").document(docId(team.inviteCode)), invitePreview(team));
                tx.update(db.collection("users").document(docId(me.uid)), "teamIds", FieldValue.arrayUnion(team.teamId));
            // 템플릿 업무 · 제출 칸도 같은 묶음에 넣는다. 팀만 생기고 업무가 없는 어긋남을 막는다
            for (Task t : box.tasks.values()) tx.set(tasks(team.teamId).document(docId(t.taskId)), t);
            for (Slot sl : box.slots.values()) tx.set(slots(team.teamId).document(docId(sl.slotId)), sl);
            return 0;
        })
                .addOnSuccessListener(error -> {
                    if (error == 0) refreshMyCache(me.uid, () -> cb.onResult(team));
                    else cb.onError(new RepoException(error));
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /**
     * 프로젝트 만들기 · 나가기 · 삭제는 트랜잭션으로 내 소속 목록을 고치는데, 트랜잭션으로 쓴 값은 기기 캐시에 남지 않는다.
     * 그대로 두면 연결 없이 앱을 새로 켰을 때 홈 목록이 예전 소속으로 보인다. 한 번 받아 캐시를 맞춘 다음에 이어 간다.
     * 받기가 실패해도(직후에 연결이 끊긴 경우 등) 이미 끝난 서버 작업은 성공이므로 그대로 이어 간다.
     * 받는 도중 앱이 꺼지면 캐시는 예전 값으로 남는다. 그때도 화면은 확인 안 된 목록으로 고른 프로젝트를 바꾸지 않는다.
     */
    private void refreshMyCache(String uid, Runnable then) {
        if (uid.isEmpty()) { then.run(); return; }
        db.collection("users").document(docId(uid)).get(Source.SERVER).addOnCompleteListener(done -> then.run());
    }

    /** 초대 코드로 팀을 찾을 때 팀원이 아닌 사람에게 보이는 안내 문서. 이름 · 마감 · 템플릿 · 단계만 담는다 */
    private static Map<String, Object> invitePreview(Team team) {
        Map<String, Object> m = new HashMap<>();
        m.put("teamId", team.teamId);
        m.put("name", team.name);
        m.put("template", team.template);
        m.put("dueDate", team.dueDate);
        m.put("phases", team.phases == null ? new ArrayList<String>() : new ArrayList<>(team.phases));
        return m;
    }

    /**
     * 코드로 찾는다. 팀원이 아니면 팀 문서를 읽을 수 없으므로 inviteCodes 안내 문서로 미리보기용 Team 을 만든다.
     * 팀원 아바타는 참여한 뒤부터 보인다 (보안 규칙으로 팀원 목록은 팀원만 읽는다).
     */
    @SuppressWarnings("unchecked")
    void findTeamByCode(String code, RepoCallback<Team> cb) {
        db.collection("inviteCodes").document(docId(code)).get()
                .addOnSuccessListener(d -> {
                    if (!d.exists() || d.getString("teamId") == null) { cb.onResult(null); return; }
                    Team t = new Team();
                    t.teamId = d.getString("teamId");
                    t.name = d.getString("name") == null ? "" : d.getString("name");
                    t.template = d.getString("template");
                    t.dueDate = d.getTimestamp("dueDate");
                    t.inviteCode = code;
                    t.leaderUid = "";
                    Object ph = d.get("phases");
                    t.phases = ph instanceof List ? new ArrayList<>((List<String>) ph) : new ArrayList<String>();
                    cb.onResult(t);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void joinTeam(String code, RepoCallback<Team> cb) {
        withMe(cb, me -> findTeamByCode(code, new RepoCallback<Team>() {
            @Override public void onResult(Team preview) {
                if (preview == null) { cb.onError(new RepoException(R.string.err_wrong_code)); return; }
                addMeToTeam(preview, code, me, cb);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        }));
    }

    private void addMeToTeam(Team preview, String code, User me, RepoCallback<Team> cb) {
        DocumentReference memberRef =
                db.collection("teams").document(docId(preview.teamId)).collection("members").document(docId(me.uid));
        // 내 팀원 문서는 팀원이 아니어도 읽을 수 있다(없다는 답을 받으려고). 이미 팀원이면 역할을 덮어쓰지 않는다
        memberRef.get().addOnSuccessListener(existing -> {
            if (existing.exists()) { loadJoinedTeam(preview.teamId, me, cb); return; }
            checkCanJoin(me.uid, new RepoCallback<Void>() {
                @Override public void onResult(Void ok) { writeJoin(preview, code, me, memberRef, cb); }
                @Override public void onError(Exception e) { cb.onError(e); }
            });
        }).addOnFailureListener(e -> cb.onError(joinError(e)));
    }

    /** 내가 참여한 프로젝트 수를 서버 값으로 확인한다 (data/Limits). 인원은 서버 규칙이 확인한다 */
    private void checkCanJoin(String uid, RepoCallback<Void> cb) {
        Limits lim = Limits.of(null);
        db.collection("users").document(docId(uid)).get().addOnSuccessListener(doc -> {
            User u = doc.toObject(User.class);
            int joined = u == null || u.teamIds == null ? 0 : u.teamIds.size();
            if (joined >= lim.maxJoined) cb.onError(new RepoException(R.string.err_limit_joined));
            else cb.onResult(null);
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /**
     * 팀원 문서 · 내 teamIds · 인원 수를 한 묶음으로 쓴다. 팀원이 아니면 팀 문서를 읽을 수 없어 읽기 없이 쓰기만 한다.
     * 코드가 맞고 인원 · 참여 한도 안일 때만 서버 규칙이 받아 준다. 거절되면 이유를 구분할 수 없어 한 문구로 알린다.
     */
    private void writeJoin(Team preview, String code, User me, DocumentReference memberRef, RepoCallback<Team> cb) {
        Member m = new Member();
        m.uid = me.uid;
        m.role = "팀원";
        m.roleName = "";
        m.roleDetail = "";
        m.weeklyHours = 8;
        m.name = me.name;
        m.color = me.color;
        m.joinCode = code;
        WriteBatch b = db.batch();
        b.set(memberRef, m);
        b.update(db.collection("users").document(docId(me.uid)), "teamIds", FieldValue.arrayUnion(preview.teamId));
        b.update(db.collection("teams").document(docId(preview.teamId)), "memberCount", FieldValue.increment(1));
        b.commit()
                .addOnSuccessListener(v -> loadJoinedTeam(preview.teamId, me, cb))
                .addOnFailureListener(e -> {
                    if (!isDenied(e)) { cb.onError(joinError(e)); return; }
                    // 권한 오류가 나더라도 참여가 반영됐을 수 있어 같은 서버 검증 경로로 확인한다.
                    loadJoinedTeam(preview.teamId, me, cb);
                });
    }

    /** 이미 참여한 경로도 소속 목록과 멤버 문서가 일치할 때만 성공으로 처리한다. */
    private void loadJoinedTeam(String teamId, User me, RepoCallback<Team> cb) {
        if (!me.uid.equals(uid())) { cb.onError(new RepoException(R.string.err_join_denied)); return; }
        db.runTransaction(tx -> {
            DocumentSnapshot user = tx.get(db.collection("users").document(docId(me.uid)));
            DocumentSnapshot membership = tx.get(memberRef(teamId, me.uid));
            Object ids = user.get("teamIds");
            if (!user.exists() || !(ids instanceof List) || !((List<?>) ids).contains(teamId)
                    || !membership.exists()) return null;
            DocumentSnapshot joined = tx.get(team(teamId));
            return joined.exists() ? joined : null;
        }).addOnSuccessListener(doc -> {
            if (doc == null || !me.uid.equals(uid())) {
                cb.onError(new RepoException(R.string.err_join_denied)); return;
            }
            Team team = mirrorTeam(doc);
            FirestoreRepo.TeamBox box = repo.teams.get(team.teamId);
            if (box != null && !box.members.containsKey(me.uid)) repo.addMember(box, me, "팀원");
            cb.onResult(team);
        }).addOnFailureListener(e -> cb.onError(joinError(e)));
    }

    /** 서버 규칙이 거절한 것은 인원이 찼거나 코드가 맞지 않은 경우다 */
    private Exception joinError(Exception e) {
        if (e instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) e).getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED)
            return new RepoException(R.string.err_join_denied);
        return asRepo(e);
    }

    /**
     * 마지막으로 돌려준 내 프로젝트 목록이 서버에서 확인된 것인가. 연결 없이 기기 사본으로 만든 목록은 빠진 프로젝트가
     * 있을 수 있어서, 화면은 이 값이 true 일 때만 "목록에 없다"를 근거로 고른 프로젝트를 바꾼다.
     */
    private boolean teamsConfirmed;
    boolean myTeamsConfirmed() { return teamsConfirmed; }

    void loadMyTeams(RepoCallback<List<Team>> cb) {
        withMe(cb, me -> {
            List<String> ids = new ArrayList<>(me.teamIds);
            if (ids.isEmpty()) {
                teamsConfirmed = AccountOps.recentlyActive(me.uid);
                cb.onResult(new ArrayList<>());
            } else loadTeamsByIds(me.uid, ids, cb);
        });
    }

    private void loadTeamsByIds(String myUid, List<String> ids, RepoCallback<List<Team>> cb) {
        // whereIn 은 한 번에 열 개까지만 받는다
        final List<Team> out = new ArrayList<>();
        final int[] pending = {0};
        final boolean[] failed = {false};
        // 캐시에서 온 답은 "없다"의 근거가 못 된다 — 오프라인에서 멀쩡한 팀을 내 목록에서 빼지 않으려고 따로 적어 둔다
        final boolean[] fromServer = {true};
        for (int i = 0; i < ids.size(); i += 10) pending[0]++;
        for (int i = 0; i < ids.size(); i += 10) {
            List<String> chunk = new ArrayList<>(ids.subList(i, Math.min(i + 10, ids.size())));
            loadChunk(chunk, (docs, fromCache) -> {
                if (fromCache) fromServer[0] = false;
                for (DocumentSnapshot d : docs) out.add(mirrorTeam(d));
                if (--pending[0] == 0 && !failed[0]) {
                    // 가입한 순서(teamIds 순서)를 지킨다
                    List<Team> sorted = new ArrayList<>();
                    for (String id : ids) for (Team t : out) if (t.teamId.equals(id)) sorted.add(t);
                    if (fromServer[0]) forgetDeletedTeams(myUid, ids, sorted);
                    publishInviteDocs(myUid, sorted);
                    teamsConfirmed = fromServer[0] && AccountOps.recentlyActive(myUid);
                    cb.onResult(sorted);
                }
            }, e -> {
                if (!failed[0]) { failed[0] = true; cb.onError(e); }
            });
        }
    }

    /**
     * 팀 문서 열 개 이하를 읽는다. 보안 규칙은 목록 조회에서 한 곳이라도 못 읽으면 전부 거절하므로,
     * 지워졌거나 내가 더는 팀원이 아닌 팀이 끼어 있으면 한 문서씩 다시 읽는다. 읽지 못한 팀은 "내가 볼 수 없는 팀"으로 빼고,
     * 권한 거절이 아닌 실패(오프라인 등)는 "없다"의 근거가 못 되므로 캐시 응답처럼 취급해 내 목록을 정리하지 않게 한다.
     */
    private void loadChunk(List<String> chunk, java.util.function.BiConsumer<List<DocumentSnapshot>, Boolean> done,
                           java.util.function.Consumer<Exception> fail) {
        db.collection("teams").whereIn(FieldPath.documentId(), chunk).get()
                .addOnSuccessListener((QuerySnapshot snap) -> done.accept(snap.getDocuments(), snap.getMetadata().isFromCache()))
                .addOnFailureListener(e -> {
                    if (!isDenied(e)) { fail.accept(asRepo(e)); return; }
                    final List<DocumentSnapshot> docs = new ArrayList<>();
                    final int[] left = {chunk.size()};
                    final boolean[] unsure = {false};
                    for (String id : chunk) {
                        db.collection("teams").document(docId(id)).get().addOnCompleteListener(task -> {
                            if (task.isSuccessful()) {
                                DocumentSnapshot d = task.getResult();
                                if (d.exists()) docs.add(d);
                                if (d.getMetadata().isFromCache()) unsure[0] = true;
                            } else if (!isDenied(task.getException())) {
                                unsure[0] = true;
                            }
                            if (--left[0] == 0) done.accept(docs, unsure[0]);
                        });
                    }
                });
    }

    private static boolean isDenied(Exception e) {
        return e instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) e).getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED;
    }

    /**
     * 안내 문서(inviteCodes)가 없던 옛 팀을 팀장이 한 번만 채운다. 새로 만든 팀은 만들 때 이미 만들어져 invitePublished 가 true 다.
     * 실패해도 목록을 막지 않는다 — 다음에 읽을 때 다시 한다.
     */
    private void publishInviteDocs(String myUid, List<Team> teams) {
        if (myUid.isEmpty() || !myUid.equals(uid())) return;
        for (Team t : teams) {
            if (!myUid.equals(t.leaderUid) || t.invitePublished || t.inviteCode == null || t.inviteCode.isEmpty()) continue;
            DocumentReference code = db.collection("inviteCodes").document(docId(t.inviteCode));
            db.runTransaction(tx -> {
                DocumentSnapshot existing = tx.get(code);
                if (existing.exists() && !t.teamId.equals(existing.getString("teamId")))
                    return false;
                if (!existing.exists()) tx.set(code, invitePreview(t));
                tx.update(team(t.teamId), "invitePublished", true);
                return true;
            }).addOnSuccessListener(published -> { if (published) t.invitePublished = true; });
        }
    }

    /**
     * 삭제 재시도나 과거 데이터에 남은 프로젝트를 내 목록에서 걷어 내는 안전망이다.
     * 모든 팀원의 teamIds는 deleteTeam에서 정리하며, 서버가 "그 팀 문서는 없다"고 답한 것만 뺀다.
     * 내 문서 정리는 덧붙이는 일이라 실패해도 목록을 막지 않는다 — 다음에 읽을 때 다시 한다.
     */
    private void forgetDeletedTeams(String myUid, List<String> ids, List<Team> found) {
        // 목록을 읽기 시작한 계정으로 끝까지 간다. 기다리는 사이 로그아웃하면 uid() 가 빈 글자라 문서 경로가 깨지고,
        // 다른 계정으로 바뀌었으면 앞 계정의 목록으로 새 계정을 정리하게 된다 — 그때는 아무것도 하지 않는다
        if (myUid.isEmpty() || !myUid.equals(uid())) return;
        List<String> gone = new ArrayList<>();
        for (String id : ids) {
            boolean has = false;
            for (Team t : found) if (t.teamId.equals(id)) has = true;
            if (!has) gone.add(id);
        }
        if (gone.isEmpty()) return;
        forgetDeletedTeam(myUid, gone, 0);
    }

    private void forgetDeletedTeam(String myUid, List<String> gone, int index) {
        if (index >= gone.size() || !myUid.equals(uid())) return;
        String id = gone.get(index);
        // 권한 거절만으로는 부재를 증명할 수 없다. 서버의 exists=false 응답만 정리한다.
        team(id).get(Source.SERVER).addOnSuccessListener(doc -> {
            if (doc.exists()) { forgetDeletedTeam(myUid, gone, index + 1); return; }
            db.collection("users").document(docId(myUid)).update("teamIds", FieldValue.arrayRemove(id))
                    .addOnSuccessListener(v -> {
                        repo.teams.remove(id);
                        User me = repo.users.get(myUid);
                        if (me != null && me.teamIds != null) me.teamIds.remove(id);
                        forgetDeletedTeam(myUid, gone, index + 1);
                    });
        });
    }

    void loadTeam(String teamId, RepoCallback<Team> cb) {
        team(teamId).get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) { cb.onError(new RepoException(R.string.err_project_missing)); return; }
                    cb.onResult(mirrorTeam(doc));
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadMembers(String teamId, RepoCallback<List<Member>> callback) {
        RepoCallback<List<Member>> cb = Usage.counting(teamId, callback);
        team(teamId).collection("members").get()
                .addOnSuccessListener(snap -> {
                    List<Member> out = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        Member m = d.toObject(Member.class);
                        if (m == null) continue;
                        m.uid = d.getId();
                        out.add(m);
                    }
                    FirestoreRepo.TeamBox box = repo.teams.get(teamId);
                    if (box != null) {
                        box.members.clear();
                        for (Member m : out) box.members.put(m.uid, m);
                    }
                    cb.onResult(out);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** members 와 users.teamIds를 한 묶음으로 고친다. 내가 팀장이면 팀장 자리도 비운다 */
    /**
     * 나가기. 내가 마지막 한 명이면 그냥 나가지 않는다 — 나가면 아무도 열 수 없는 프로젝트와 초대 코드가 서버에 남는다 (11/24 화면 확인).
     * deleteIfLast 가 false 면 err_leave_last 로 돌려보내 화면이 "프로젝트가 지워진다"를 먼저 알리게 하고,
     * true 면 탈퇴할 때 혼자 남은 프로젝트를 지우는 것과 같은 길(AccountOps.deleteSoloTeam)로 지운다.
     */
    void leaveTeam(String teamId, boolean wasLeader, boolean deleteIfLast, RepoCallback<Void> cb) {
        leaveChecked(teamId, deleteIfLast, true, cb);
    }

    /** mayRecheck: 나가는 도중 마지막 한 명이 된 것을 알았을 때 처음부터 한 번만 다시 가린다 (돌고 도는 것을 막는다) */
    private void leaveChecked(String teamId, boolean deleteIfLast, boolean mayRecheck, RepoCallback<Void> cb) {
        String uid = uid();
        DocumentReference teamRef = team(teamId);
        // 혼자인지는 서버의 팀원 문서로만 본다. 인원 수까지 1 로 맞을 때만 마지막 한 명으로 친다 — 어긋난 자료에서 남이 있는 프로젝트를 지우지 않는다
        teamRef.get(Source.SERVER).addOnSuccessListener(doc ->
                teamRef.collection("members").get(Source.SERVER).addOnSuccessListener(members -> {
                    Long count = doc.getLong("memberCount");
                    boolean last = doc.exists() && count != null && count == 1 && members.size() == 1
                            && uid.equals(members.getDocuments().get(0).getId());
                    if (!last) {
                        leaveAmongOthers(teamId, uid, new RepoCallback<Void>() {
                            @Override public void onResult(Void v) { cb.onResult(null); }
                            @Override public void onError(Exception e) {
                                // 위에서 확인한 뒤 다른 팀원이 먼저 나가 내가 마지막이 된 경우 (두 사람이 동시에 나가기).
                                // 지워진다는 안내를 이미 본 사람이면 삭제 길로 다시 들어가고, 아니면 화면이 안내하도록 그대로 돌려준다
                                if (deleteIfLast && mayRecheck && isLeaveLast(e)) leaveChecked(teamId, true, false, cb);
                                else cb.onError(e);
                            }
                        });
                        return;
                    }
                    if (!deleteIfLast) { cb.onError(new RepoException(R.string.err_leave_last)); return; }
                    AccountOps.deleteSoloTeam(teamId, uid.equals(doc.getString("leaderUid")), uid, new RepoCallback<Void>() {
                        @Override public void onResult(Void v) { cb.onResult(null); }
                        @Override public void onError(Exception e) {
                            // 확인과 삭제 사이에 다른 사람이 들어왔으면 지우지 않고 평소처럼 나간다
                            if (e instanceof RepoException
                                    && ((RepoException) e).messageRes == R.string.account_delete_check_changed) {
                                leaveAmongOthers(teamId, uid, cb);
                            } else cb.onError(e);
                        }
                    });
                }).addOnFailureListener(e -> leftAlready(teamId, uid, e, cb))
        ).addOnFailureListener(e -> leftAlready(teamId, uid, e, cb));
    }

    private static boolean isLeaveLast(Exception e) {
        return AccountOps.error(e).messageRes == R.string.err_leave_last;
    }

    /** 다른 팀원이 남아 있는 프로젝트에서 나간다 */
    private void leaveAmongOthers(String teamId, String uid, RepoCallback<Void> cb) {
        tasks(teamId).whereEqualTo("assigneeUid", uid).get(Source.SERVER).addOnSuccessListener(owned -> {
            // 업무 200개 한도 안에서 담당 해제와 탈퇴를 한 묶음으로 쓴다. 공통 멤버 전후 검사는 규칙 캐시를 재사용한다.
            db.runTransaction(tx -> {
                DocumentSnapshot current = tx.get(team(teamId));
                // 소식 익명화 중 다른 기기에서 팀장이 됐다면 다른 팀원을 남긴 채 탈퇴하지 않는다.
                Long count = current.getLong("memberCount");
                if (AccountOps.deletingAccount() && uid.equals(leaderOf(current)) && count != null && count > 1)
                    throw new FirebaseFirestoreException("account state changed", FirebaseFirestoreException.Code.ABORTED,
                            new RepoException(R.string.account_delete_check_changed));
                // 사전 확인과 이 트랜잭션 사이에 다른 팀원이 먼저 나갔으면 내가 마지막이다. 그대로 줄이면 0명 프로젝트가 남으므로
                // 멈추고 "혼자 남았다"로 돌려보낸다 (규칙도 1 → 0 으로 줄이는 나가기를 거절한다)
                if (count != null && count <= 1)
                    throw new FirebaseFirestoreException("last member", FirebaseFirestoreException.Code.ABORTED,
                            new RepoException(R.string.err_leave_last));
                List<DocumentSnapshot> fresh = new ArrayList<>();
                for (DocumentSnapshot doc : owned.getDocuments()) fresh.add(tx.get(doc.getReference()));
                for (DocumentSnapshot task : fresh) {
                    if (task.exists() && uid.equals(task.getString("assigneeUid")))
                        tx.update(task.getReference(), "assigneeUid", "", "status", "완료".equals(task.getString("status")) ? "완료" : "대기");
                }
                tx.delete(memberRef(teamId, uid));
                tx.delete(noteRef(teamId, uid));
                tx.delete(team(teamId).collection("noteOwners").document(docId(uid)));
                tx.update(db.collection("users").document(docId(uid)), "teamIds", FieldValue.arrayRemove(teamId));
                tx.update(team(teamId), "memberCount", FieldValue.increment(-1));
                if (uid.equals(leaderOf(current))) tx.update(team(teamId), "leaderUid", "");
                return null;
            }).addOnSuccessListener(v -> refreshMyCache(uid, () -> cb.onResult(null))).addOnFailureListener(e -> leftAlready(teamId, uid, e, cb));
        }).addOnFailureListener(e -> leftAlready(teamId, uid, e, cb));
    }

    /** 권한 오류만으로 성공을 추측하지 않고 소속과 본인 멤버 문서의 서버 상태를 함께 확인한다. */
    private void leftAlready(String teamId, String uid, Exception cause, RepoCallback<Void> cb) {
        if (!isDenied(cause) || !uid.equals(uid())) { cb.onError(asRepo(cause)); return; }
        DocumentReference me = db.collection("users").document(docId(uid));
        db.runTransaction(tx -> {
            DocumentSnapshot user = tx.get(me);
            DocumentSnapshot membership = tx.get(memberRef(teamId, uid));
            Object ids = user.get("teamIds");
            // 누락되거나 잘못된 목록은 탈퇴의 증거가 아니다. 두 문서가 함께 정리된 경우만 복구한다.
            return user.exists() && ids instanceof List && !((List<?>) ids).contains(teamId)
                    && !membership.exists();
        }).addOnSuccessListener(left -> {
            if (uid.equals(uid()) && left) refreshMyCache(uid, () -> cb.onResult(null));
            else cb.onError(asRepo(cause));
        }).addOnFailureListener(e -> cb.onError(asRepo(cause)));
    }

    // ───────────────────────── 프로젝트 삭제 (v1.9) ─────────────────────────

    /** 쓰기 개수보다 규칙의 서로 다른 문서 접근 한도(20회)를 먼저 고려한다. */
    private static final int BATCH_LIMIT = 8;
    // 사람마다 users · members의 전후 검사가 생긴다. 3명씩 처리해 묶음당 20회 접근 한도에 여유를 둔다.
    private static final int MEMBER_DELETE_CHUNK = 3;

    /**
     * 팀 문서 바로 아래 하위 컬렉션 (마스터 8.1). Firestore 는 팀 문서를 지워도 이것들을 지워 주지 않아 deleteTeam 이 하나씩 비운다.
     * 팀 아래에 새 하위 컬렉션을 만들면 **여기에 이름 한 줄을 더한다.** members 는 지우는 순서가 달라 따로 다룬다.
     */
    static final String[] TEAM_SUBCOLLECTIONS = {
            "tasks", "slots", "messages", "notices", "delays", "files",
            "taskEdits", "taskEditLogs", "noteOwners", "leaderVotes", "conditions", "chatMeta", "usage"};

    /**
     * 한 단계 더 내려가는 것 — {부모 컬렉션, 그 문서마다 달린 자식 컬렉션}. 자식을 먼저 지우고 부모를 지운다.
     * 채팅방을 합치면 {"rooms", "〈방 안 글 컬렉션 이름〉"} 한 줄을 더한다.
     */
    static final String[][] TEAM_NESTED_SUBCOLLECTIONS = {
            {"polls", "votes"}, {"rooms", "messages"}};

    /**
     * 팀장만. 프로젝트를 통째로 지운다 (v1.9). 하위 문서 수에 끝이 없어 한 트랜잭션으로 묶지 못하고 배치를 나눠 커밋한다.
     * 순서: ① 삭제 시작 표시 ② 하위 문서(자식 → 부모) ③ 일반 팀원 3명씩 ④ 팀장과 팀 문서.
     * 팀장의 소속과 팀 문서를 맨 끝에 지워야, 중간에 실패해도 팀장 홈에 카드가 남아 다시 [삭제]를 누를 수 있다. 어느 단계든 다시 돌려도 안전하다.
     * 모든 팀원의 users.teamIds도 팀원 문서와 같은 트랜잭션에서 정리한다.
     * 이미 지워진 팀이면 내 teamIds 만 정리하고 성공으로 돌려준다(응답을 못 받고 다시 누른 경우).
     */
    void deleteTeam(String teamId, String uid, RepoCallback<Void> cb) {
        if (uid.isEmpty()) { cb.onError(new RepoException(R.string.err_need_login)); return; }
        DocumentReference teamRef = team(teamId);
        // 팀장인지는 서버 값으로만 본다. 캐시가 낡았으면 이미 팀장을 넘긴 사람이 지우게 된다
        teamRef.get(Source.SERVER).addOnSuccessListener(team -> {
            if (!team.exists()) {
                db.collection("users").document(docId(uid)).update("teamIds", FieldValue.arrayRemove(teamId))
                        .addOnSuccessListener(v -> cb.onResult(null))
                        .addOnFailureListener(e -> cb.onError(asRepo(e)));
                return;
            }
            if (!uid.equals(team.getString("leaderUid"))) { cb.onError(new RepoException(R.string.err_delete_needs_leader)); return; }
            // 팀장에게 남의 방·노트 삭제를 허용하는 근거는 프로젝트 삭제 시작 표시뿐이다.
            teamRef.update("deleting", true)
                    .addOnSuccessListener(v -> sweepTeam(teamRef, uid, DELETE_SWEEPS, cb))
                    .addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /**
     * 서버 규칙은 deleting 표시 이후 일반 쓰기를 차단한다. 분할 삭제를 재개할 때도 서버에서
     * 남은 문서를 확인한 뒤 팀과 ID 재사용 방지 표식을 마지막 트랜잭션으로 처리한다.
     */
    private static final int DELETE_SWEEPS = 3;

    /** ① 하위 문서(자식 → 부모)를 찾아 지운다 */
    private void sweepTeam(DocumentReference teamRef, String uid, int sweepsLeft, RepoCallback<Void> cb) {
        // 지울 문서를 찾는 읽기도 서버로만 한다. 캐시만 보고 지우면 다른 기기가 만든 문서가 남는다
        List<com.google.android.gms.tasks.Task<QuerySnapshot>> reads = new ArrayList<>();
        for (String sub : TEAM_SUBCOLLECTIONS) reads.add(teamRef.collection(sub).get(Source.SERVER));
        for (String[] nested : TEAM_NESTED_SUBCOLLECTIONS) reads.add(teamRef.collection(nested[0]).get(Source.SERVER));
        com.google.android.gms.tasks.Tasks.whenAllSuccess(reads).addOnSuccessListener(subs -> {
            List<com.google.android.gms.tasks.Task<QuerySnapshot>> childReads = new ArrayList<>();
            for (int i = 0; i < TEAM_NESTED_SUBCOLLECTIONS.length; i++) {
                QuerySnapshot parents = (QuerySnapshot) subs.get(TEAM_SUBCOLLECTIONS.length + i);
                for (DocumentSnapshot p : parents.getDocuments()) {
                    childReads.add(p.getReference().collection(TEAM_NESTED_SUBCOLLECTIONS[i][1]).get(Source.SERVER));
                }
            }
            com.google.android.gms.tasks.Tasks.whenAllSuccess(childReads).addOnSuccessListener(children -> {
                List<DocumentReference> refs = new ArrayList<>();
                // 자식을 부모보다 먼저 지운다. 부모가 먼저 사라지면 다음 시도에서 자식을 찾을 길이 없다
                for (Object snap : children) for (DocumentSnapshot d : ((QuerySnapshot) snap).getDocuments()) refs.add(d.getReference());
                for (Object snap : subs) for (DocumentSnapshot d : ((QuerySnapshot) snap).getDocuments()) {
                    // 노트 본문을 읽지 않고 UID 색인으로 경로만 만든다. 색인보다 본문을 먼저 지워 재시도 길을 남긴다.
                    if ("noteOwners".equals(d.getReference().getParent().getId()))
                        refs.add(teamRef.collection("notes").document(d.getId()));
                    refs.add(d.getReference());
                }
                if (refs.isEmpty()) {
                    deleteTeamLast(teamRef, uid, cb);
                } else if (sweepsLeft <= 1) {
                    cb.onError(new RepoException(R.string.err_project_delete_busy));
                } else {
                    deleteChunks(refs, 0, cb, () -> sweepTeam(teamRef, uid, sweepsLeft - 1, cb));
                }
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 팀원 목록을 남겨 두어 중간 실패 뒤에도 남은 사람부터 다시 정리할 수 있다. */
    private void deleteTeamLast(DocumentReference teamRef, String uid, RepoCallback<Void> cb) {
        teamRef.collection("members").get(Source.SERVER).addOnSuccessListener(members -> {
            List<String> ids = new ArrayList<>();
            for (DocumentSnapshot m : members.getDocuments()) if (!uid.equals(m.getId())) ids.add(m.getId());
            ids.add(uid); // 팀장의 소속은 마지막까지 남겨 재시도할 수 있게 한다.
            deleteMemberChunks(teamRef, uid, ids, 0, cb);
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    private void deleteMemberChunks(DocumentReference teamRef, String uid, List<String> ids,
                                    int from, RepoCallback<Void> cb) {
        int to = Math.min(ids.size(), from + MEMBER_DELETE_CHUNK);
        boolean last = to == ids.size();
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            DocumentSnapshot current = tx.get(teamRef);
            if (!current.exists()) return TX_MISSING;
            if (!uid.equals(current.getString("leaderUid"))) return R.string.err_delete_needs_leader;
            // 다른 사람의 프로필 읽기 권한을 요구하지 않고 teamIds 한 필드만 제거한다.
            // 사용자 문서가 없는 비정상 데이터는 실패로 남겨 회원 정보가 복구된 뒤 재시도한다.
            for (int i = from; i < to; i++) {
                // removedFrom 은 보안 규칙이 "팀장이 이 팀을 지우며 teamIds 에서 뺀 것"임을 확인하는 표시다
                tx.update(db.collection("users").document(ids.get(i)),
                        "teamIds", FieldValue.arrayRemove(teamRef.getId()), "removedFrom", teamRef.getId());
                tx.delete(teamRef.collection("members").document(ids.get(i)));
            }
            if (last) {
                String inviteCode = current.getString("inviteCode");
                if (inviteCode != null && !inviteCode.isEmpty()) tx.delete(db.collection("inviteCodes").document(docId(inviteCode)));
                tx.set(db.collection("deletedTeams").document(teamRef.getId()), java.util.Collections.emptyMap());
                tx.delete(teamRef);
            }
            return 0;
        }).addOnSuccessListener(error -> {
            if (error == TX_MISSING) { deleteTeam(teamRef.getId(), uid, cb); return; }
            if (error != 0) { cb.onError(new RepoException(error)); return; }
            if (last) refreshMyCache(uid, () -> cb.onResult(null));
            else deleteMemberChunks(teamRef, uid, ids, to, cb);
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    Subscription listenTeam(String teamId, RepoCallback<Team> cb) {
        ListenerRegistration registration = team(teamId)
                .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE, (doc, error) -> {
                    if (error != null) { cb.onError(asRepo(error)); return; }
                    // 로컬 삭제 예정이나 오프라인 캐시를 서버 삭제로 오인하지 않는다.
                    if (doc == null || doc.getMetadata().isFromCache() || doc.getMetadata().hasPendingWrites()) return;
                    Usage.snap(teamId, doc);
                    cb.onResult(doc.exists() ? mirrorTeam(doc) : null);
                });
        return registration::remove;
    }

    /** 문서를 BATCH_LIMIT 건씩 차례로 지운다. 한 묶음이 실패하면 거기서 멈추고 오류를 돌려준다 */
    private void deleteChunks(List<DocumentReference> refs, int from, RepoCallback<?> cb, Runnable done) {
        if (from >= refs.size()) { done.run(); return; }
        int to = Math.min(refs.size(), from + BATCH_LIMIT);
        WriteBatch b = db.batch();
        for (int i = from; i < to; i++) b.delete(refs.get(i));
        b.commit().addOnSuccessListener(v -> deleteChunks(refs, to, cb, done))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void addPhase(String teamId, String phase, RepoCallback<Void> cb) {
        team(teamId).update("phases", FieldValue.arrayUnion(phase))
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void deletePhase(String teamId, String phase, RepoCallback<Void> cb) {
        changePhase(teamId, phase, null, cb);
    }

    void renamePhase(String teamId, String phase, String name, RepoCallback<Void> cb) {
        changePhase(teamId, phase, name, cb);
    }

    private void changePhase(String teamId, String phase, String name, RepoCallback<Void> cb) {
        team(teamId).get(Source.SERVER).addOnSuccessListener(snapshot -> {
            try { checkPhase(snapshot, phase, name); }
            catch (RepoException e) { cb.onError(e); return; }
            collectPhaseDocuments(teamId, phase, name, 0, new ArrayList<>(), cb);
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    private void checkPhase(DocumentSnapshot snapshot, String phase, String name) throws RepoException {
        if (!snapshot.exists()) throw new RepoException(R.string.err_project_missing);
        if (uid().isEmpty() || !uid().equals(snapshot.getString("leaderUid")))
            throw new RepoException(R.string.err_edit_needs_leader);
        List<?> phases = (List<?>) snapshot.get("phases");
        if (phase == null || phase.isEmpty() || phases == null || !phases.contains(phase))
            throw new RepoException(R.string.role_phase_missing);
        if (name != null && (name.isEmpty() || phases.contains(name)))
            throw new RepoException(R.string.role_phase_invalid);
    }

    private static final String[] PHASE_COLLECTIONS = {"tasks", "slots", "delays", "taskEdits", "taskEditLogs", "notices"};

    private void collectPhaseDocuments(String teamId, String phase, String name, int index,
                                       List<DocumentSnapshot> documents, RepoCallback<Void> cb) {
        if (index < PHASE_COLLECTIONS.length) {
            team(teamId).collection(PHASE_COLLECTIONS[index]).get(Source.SERVER).addOnSuccessListener(snap -> {
                documents.addAll(snap.getDocuments());
                collectPhaseDocuments(teamId, phase, name, index + 1, documents, cb);
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
            return;
        }
        // 참조를 먼저 모아 미배치 문서 칸과 요청 소식도 빠짐없이 정리한다.
        java.util.Set<String> taskIds = new java.util.HashSet<>(), refs = new java.util.HashSet<>();
        for (DocumentSnapshot d : documents)
            if ("tasks".equals(d.getReference().getParent().getId()) && phase.equals(d.getString("phase"))) taskIds.add(d.getId());
        refs.addAll(taskIds);
        for (DocumentSnapshot d : documents) {
            String collection = d.getReference().getParent().getId();
            if (("slots".equals(collection) && (phase.equals(d.getString("phase")) || taskIds.contains(d.getString("taskId"))))
                    || ("delays".equals(collection) && taskIds.contains(d.getString("taskId")))) refs.add(d.getId());
        }
        List<DocumentSnapshot> affected = new ArrayList<>();
        Map<String, Map<String, Object>> updates = new HashMap<>();
        for (DocumentSnapshot d : documents) {
            String collection = d.getReference().getParent().getId();
            Map<String, Object> fields = new HashMap<>();
            boolean remove = name == null && (
                    ("tasks".equals(collection) && taskIds.contains(d.getId()))
                    || ("slots".equals(collection) && refs.contains(d.getId()))
                    || (("delays".equals(collection) || "taskEdits".equals(collection) || "taskEditLogs".equals(collection)) && taskIds.contains(d.getString("taskId")))
                    || ("notices".equals(collection) && refs.contains(d.getString("refId"))));
            if (!remove && ("tasks".equals(collection) || "slots".equals(collection) || "taskEdits".equals(collection))
                    && phase.equals(d.getString("phase"))) fields.put("phase", name == null ? "" : name);
            if (!remove && name == null && "tasks".equals(collection) && d.get("dependsOn") instanceof List) {
                List<?> dependencies = new ArrayList<>((List<?>) d.get("dependsOn"));
                if (dependencies.removeAll(taskIds)) fields.put("dependsOn", dependencies);
            }
            if (remove || !fields.isEmpty()) {
                affected.add(d);
                if (!remove) updates.put(d.getReference().getPath(), fields);
            }
        }
        // 업무를 마지막에 지워야 중간 실패 뒤 재시도할 때 연결된 기록을 다시 찾을 수 있다.
        affected.sort((a, b) -> Integer.compare(phaseCleanupOrder(a, updates), phaseCleanupOrder(b, updates)));
        writePhaseChunks(teamId, phase, name, affected, updates, 0, cb);
    }

    private int phaseCleanupOrder(DocumentSnapshot doc, Map<String, Map<String, Object>> updates) {
        String collection = doc.getReference().getParent().getId();
        // 소식의 refId를 찾는 데 필요한 칸·요청은 소식을 지운 뒤에 지운다.
        if ("notices".equals(collection)) return 0;
        if ("tasks".equals(collection) && !updates.containsKey(doc.getReference().getPath())) return 2;
        return 1;
    }

    private void writePhaseChunks(String teamId, String phase, String name, List<DocumentSnapshot> docs,
                                  Map<String, Map<String, Object>> updates, int offset, RepoCallback<Void> cb) {
        int end = Math.min(offset + BATCH_LIMIT, docs.size());
        db.runTransaction(tx -> {
            DocumentSnapshot snapshot = tx.get(team(teamId));
            try { checkPhase(snapshot, phase, name); }
            catch (RepoException e) { return e.messageRes; }
            // 조회 뒤 다른 사람이 고친 기록을 낡은 값으로 덮어쓰지 않는다.
            for (int i = offset; i < end; i++) {
                DocumentSnapshot current = tx.get(docs.get(i).getReference());
                if (!java.util.Objects.equals(current.getData(), docs.get(i).getData()))
                    return R.string.role_phase_retry;
            }
            for (int i = offset; i < end; i++) {
                DocumentReference ref = docs.get(i).getReference();
                if (updates.containsKey(ref.getPath())) tx.update(ref, updates.get(ref.getPath()));
                else tx.delete(ref);
            }
            if (end == docs.size()) {
                List<String> phases = new ArrayList<>((List<String>) snapshot.get("phases"));
                if (name == null) phases.remove(phase); else phases.set(phases.indexOf(phase), name);
                tx.update(team(teamId), "phases", phases);
            }
            return 0;
        }).addOnSuccessListener(error -> {
            if (error != 0) { cb.onError(new RepoException(error)); return; }
            if (end < docs.size()) writePhaseChunks(teamId, phase, name, docs, updates, end, cb);
            else cb.onResult(null);
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    // ───────────────────────── 업무와 제출 칸 (②) ─────────────────────────

    private com.google.firebase.firestore.CollectionReference tasks(String teamId) {
        return team(teamId).collection("tasks");
    }

    private com.google.firebase.firestore.CollectionReference slots(String teamId) {
        return team(teamId).collection("slots");
    }

    private static Task toTask(DocumentSnapshot d) {
        Task t = d.toObject(Task.class);
        if (t == null) return null;
        t.taskId = d.getId();
        if (t.dependsOn == null) t.dependsOn = new ArrayList<>();
        if (t.assigneeUid == null) t.assigneeUid = "";
        return t;
    }

    private static Slot toSlot(DocumentSnapshot d) {
        Slot s = d.toObject(Slot.class);
        if (s == null) return null;
        s.slotId = d.getId();
        if (s.phase == null) s.phase = "";
        if (s.assigneeUid == null) s.assigneeUid = "";
        if (s.linkUrl == null) s.linkUrl = "";
        if (s.taskId == null) s.taskId = "";
        if (s.fileId == null) s.fileId = "";
        return s;
    }

    void loadTasks(String teamId, RepoCallback<List<Task>> callback) {
        RepoCallback<List<Task>> cb = Usage.counting(teamId, callback);
        tasks(teamId).get()
                .addOnSuccessListener(snap -> {
                    List<Task> out = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        Task t = toTask(d);
                        if (t != null) out.add(t);
                    }
                    cb.onResult(out);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadMyTasks(String teamId, String uid, RepoCallback<List<Task>> cb) {
        tasks(teamId).whereEqualTo("assigneeUid", uid).get()
                .addOnSuccessListener(snap -> {
                    List<Task> out = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        Task t = toTask(d);
                        if (t != null && !"완료".equals(t.status)) out.add(t);
                    }
                    cb.onResult(out);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadTask(String teamId, String taskId, RepoCallback<Task> cb) {
        tasks(teamId).document(docId(taskId)).get()
                .addOnSuccessListener(d -> {
                    Task t = d.exists() ? toTask(d) : null;
                    if (t == null) cb.onError(new RepoException(R.string.err_task_missing));
                    else cb.onResult(t);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 업무와 "미배치" 빈 칸을 한 묶음으로 만든다 — 만들기와 제출이 한 흐름이다 (v1.3) */
    void createTask(String teamId, Task task, String uid, RepoCallback<Task> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        Limits lim = Limits.of(repo.teams.get(teamId) == null ? null : repo.teams.get(teamId).team.plan);
        if ((task.title != null && task.title.length() > lim.maxTitleChars)
                || (task.detail != null && task.detail.length() > lim.maxDetailChars)) {
            cb.onError(new RepoException(R.string.err_limit_text));
            return;
        }
        slots(teamId).get().addOnSuccessListener(snap -> {
            // 업무마다 칸이 하나씩 생기므로 칸 수로 업무 수를 가늠한다 (읽기를 더 쓰지 않으려고)
            if (snap.size() >= lim.maxTasks) { cb.onError(new RepoException(R.string.err_limit_tasks)); return; }
            int unplaced = 0;
            for (DocumentSnapshot d : snap.getDocuments()) {
                String phase = d.getString("phase");
                if (phase == null || phase.isEmpty()) unplaced++;
            }
            Task t = new Task();
            t.taskId = tasks(teamId).document().getId();
            t.title = task.title;
            t.phase = task.phase;
            t.estHours = task.estHours;
            t.priority = task.priority == null ? "보통" : task.priority;
            t.assigneeUid = task.assigneeUid == null ? "" : task.assigneeUid;
            t.status = "대기";
            t.dueDate = task.dueDate;
            t.detail = task.detail;
            t.dependsOn = new ArrayList<>();
            t.createdByUid = uid;
            t.difficulty = FirestoreRepo.cleanDifficulty(task.difficulty);
            if (t.difficulty != null) t.difficultyByUid = uid;
            Slot s = new Slot();
            s.slotId = slots(teamId).document().getId();
            s.title = t.title;
            s.phase = "";
            s.order = unplaced;
            s.assigneeUid = "";
            s.fileId = "";
            s.linkUrl = "";
            s.taskId = t.taskId;
            DocumentReference teamRef = team(teamId), noticeRef = notices(teamId).document();
            // 난이도를 바로 확정할지는 만든 사람이 팀장인지에 달렸다 (v1.8). 팀장을 읽는 것과 업무를 쓰는 것을
            // 트랜잭션 하나로 묶어, 그 사이 팀장이 바뀌어도 옛 팀장의 난이도가 승인 없이 확정되지 않게 한다
            db.runTransaction((Transaction.Function<Integer>) tx -> {
                DocumentSnapshot team = tx.get(teamRef);
                if (!team.exists()) return TX_MISSING;
                String leader = leaderOf(team);
                t.difficultyApproved = t.difficulty != null && uid.equals(leader);
                tx.set(tasks(teamId).document(docId(t.taskId)), t);
                tx.set(slots(teamId).document(docId(s.slotId)), s);
                if (t.difficulty != null && !t.difficultyApproved && !leader.isEmpty()) {
                    // 팀장이 아닌 사람이 적은 난이도는 승인을 기다린다. 업무와 함께 팀장에게 알린다
                    Notice n = newNotice(teamId, "수정요청", leader, FirestoreRepo.difficultyAskBody(t.title, t.difficulty), uid, t.taskId);
                    n.noticeId = noticeRef.getId();
                    tx.set(noticeRef, n);
                }
                return TX_OK;
            }).addOnSuccessListener(code -> {
                if (code == TX_OK) cb.onResult(t);
                else cb.onError(new RepoException(R.string.err_project_missing));
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    private static final int TX_OK = 0, TX_MISSING = 1, TX_REFUSED = 2, TX_CONFIRMED = 3, TX_STALE = 4, TX_SAME = 5;

    /**
     * 주인 없는 업무를 가져간다. 읽고 → 확인하고 → 쓰는 것을 트랜잭션 하나로 묶어,
     * 두 사람이 동시에 눌러도 한 사람만 성공하고 나머지는 "이미 가져갔어요"를 받는다 (역할 스펙 E-10).
     */
    void assignTask(String teamId, String taskId, String uid, RepoCallback<Void> cb) {
        com.google.firebase.firestore.DocumentReference ref = tasks(teamId).document(docId(taskId));
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            DocumentSnapshot d = tx.get(ref);
            if (!d.exists()) return TX_MISSING;
            String owner = d.getString("assigneeUid");
            if (owner != null && !owner.isEmpty()) return TX_REFUSED;
            String status = d.getString("status");
            // 담당과 상태를 한 번에 바꾼다. 따로 쓰면 사이에서 실패할 때 둘이 어긋난다
            tx.update(ref, "assigneeUid", uid, "status", "대기".equals(status) ? "진행" : status);
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK) cb.onResult(null);
            else cb.onError(new RepoException(code == TX_MISSING ? R.string.err_task_missing : R.string.err_task_taken));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 내 업무만 내려놓을 수 있다. 확인과 쓰기를 한 묶음으로 한다 */
    void releaseTask(String teamId, String taskId, String uid, RepoCallback<Void> cb) {
        com.google.firebase.firestore.DocumentReference ref = tasks(teamId).document(docId(taskId));
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            DocumentSnapshot d = tx.get(ref);
            if (!d.exists() || !uid.equals(d.getString("assigneeUid"))) return TX_REFUSED;
            if (Boolean.TRUE.equals(d.getBoolean("confirmed"))) return TX_CONFIRMED;   // 확정된 업무는 되돌릴 수 없다 (v1.7)
            tx.update(ref, "assigneeUid", "", "status", "대기");
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK) cb.onResult(null);
            else cb.onError(new RepoException(code == TX_CONFIRMED ? R.string.err_task_confirmed : R.string.err_not_my_task));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void updateTaskStatus(String teamId, String taskId, String status, RepoCallback<Void> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        tasks(teamId).document(docId(taskId)).update("status", status)
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(missingOr(e, R.string.err_task_missing)));
    }

    // ───────────────────────── 업무 고치기 · 수정 요청 (v1.6) ─────────────────────────

    private com.google.firebase.firestore.CollectionReference taskEdits(String teamId) {
        return team(teamId).collection("taskEdits");
    }

    private com.google.firebase.firestore.CollectionReference taskEditLogs(String teamId) {
        return team(teamId).collection("taskEditLogs");
    }

    // 고치기 전의 업무 값과 견줘 기록을 만든다. 승인이면 업무를 고치는 묶음에 함께 넣는다
    private static TaskEditLog logOf(DocumentSnapshot task, TaskEdit e, String taskId, String deciderUid, String result) {
        Long hours = task.getLong("estHours");
        String title = task.getString("title");
        TaskEditLog l = new TaskEditLog();
        l.taskId = taskId;
        l.taskTitle = title == null ? e.title : title;
        l.requesterUid = e.requesterUid;
        l.deciderUid = deciderUid;
        l.result = result;
        l.changes = FirestoreRepo.editSummary(title, task.getString("phase"), hours == null ? 0 : hours.intValue(),
                task.getString("priority"), task.getTimestamp("dueDate"), task.getString("detail"), difficultyOf(task), e);
        l.requestedAt = e.createdAt;
        l.decidedAt = Timestamp.now();
        return l;
    }

    void loadTaskEditLogs(String teamId, RepoCallback<List<TaskEditLog>> cb) {
        taskEditLogs(teamId).get()
                .addOnSuccessListener(snap -> {
                    List<TaskEditLog> out = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        TaskEditLog l = d.toObject(TaskEditLog.class);
                        if (l == null || l.decidedAt == null) continue;
                        l.logId = d.getId();
                        out.add(l);
                    }
                    Collections.sort(out, (a, b) -> b.decidedAt.compareTo(a.decidedAt));   // 최근 것부터
                    cb.onResult(out);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 팀장만. 담당 풀기 · 기다리던 요청 지우기 · 맡았던 사람에게 가는 "담당해제" 소식을 한 묶음으로 쓴다 */
    void unassignTask(String teamId, String taskId, String uid, RepoCallback<Void> cb) {
        team(teamId).get().addOnSuccessListener(team -> {
            if (!uid.equals(leaderOf(team))) { cb.onError(new RepoException(R.string.err_edit_needs_leader)); return; }
            tasks(teamId).document(docId(taskId)).get().addOnSuccessListener(task -> {
                if (!task.exists()) { cb.onError(new RepoException(R.string.err_task_missing)); return; }
                String owner = task.getString("assigneeUid");
                String title = task.getString("title");
                WriteBatch b = db.batch();
                b.update(tasks(teamId).document(docId(taskId)), "assigneeUid", "", "status", "대기", "confirmed", false);
                b.delete(taskEdits(teamId).document(docId(taskId)));
                if (owner != null && !owner.isEmpty() && !owner.equals(uid)) {
                    Notice n = newNotice(teamId, "담당해제", owner, "팀장이 " + (title == null ? "업무" : title) + " 담당을 풀었어요", uid, taskId);
                    b.set(notices(teamId).document(docId(n.noticeId)), n);
                }
                b.commit()
                        .addOnSuccessListener(v -> cb.onResult(null))
                        .addOnFailureListener(e -> cb.onError(asRepo(e)));
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 팀장만. 맡은 업무를 확정하거나 확정을 푼다. 확정되면 맡은 사람의 [되돌리기]가 서버에서도 막힌다 (v1.7) */
    void confirmTask(String teamId, String taskId, boolean confirmed, String uid, RepoCallback<Void> cb) {
        team(teamId).get().addOnSuccessListener(team -> {
            if (!uid.equals(leaderOf(team))) { cb.onError(new RepoException(R.string.err_edit_needs_leader)); return; }
            tasks(teamId).document(docId(taskId)).get().addOnSuccessListener(task -> {
                if (!task.exists()) { cb.onError(new RepoException(R.string.err_task_missing)); return; }
                String owner = task.getString("assigneeUid");
                if (owner == null || owner.isEmpty()) { cb.onError(new RepoException(R.string.err_confirm_no_owner)); return; }
                String title = task.getString("title");
                WriteBatch b = db.batch();
                b.update(tasks(teamId).document(docId(taskId)), "confirmed", confirmed);
                if (confirmed && !owner.equals(uid)) {
                    Notice n = newNotice(teamId, "업무확정", owner, "팀장이 " + (title == null ? "업무" : title) + "을(를) 확정했어요", uid, taskId);
                    b.set(notices(teamId).document(docId(n.noticeId)), n);
                }
                b.commit()
                        .addOnSuccessListener(v -> cb.onResult(null))
                        .addOnFailureListener(e -> cb.onError(asRepo(e)));
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    // ───────────────────────── 나의 업무노트 (v1.7) ─────────────────────────

    private DocumentReference noteRef(String teamId, String uid) {
        return team(teamId).collection("notes").document(docId(uid));
    }

    void loadMyNote(String teamId, String uid, RepoCallback<com.kookmin.happyproject.model.WorkNote> cb) {
        noteRef(teamId, uid).get()
                .addOnSuccessListener(d -> {
                    com.kookmin.happyproject.model.WorkNote n = d.exists() ? d.toObject(com.kookmin.happyproject.model.WorkNote.class) : null;
                    cb.onResult((n == null ? new com.kookmin.happyproject.model.WorkNote() : n).normalized());
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void saveMyNote(String teamId, String uid, com.kookmin.happyproject.model.WorkNote note, RepoCallback<Void> cb) {
        note.normalized();
        note.updatedAt = Timestamp.now();
        WriteBatch batch = db.batch();
        batch.set(noteRef(teamId, uid), note);
        batch.set(team(teamId).collection("noteOwners").document(docId(uid)), Collections.singletonMap("uid", uid));
        batch.commit()
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 팀 문서 자리. 팀 ID 를 받는 메서드는 전부 여기를 거친다 (빈 ID 는 docId 가 막는다) */
    private DocumentReference team(String teamId) {
        return db.collection("teams").document(docId(teamId));
    }

    /**
     * 문서 ID 로 쓸 수 있는 값으로 바꾼다. 문서 경로를 만드는 곳은 모두 여기를 거친다.
     * 비었거나 "/" 가 든 값으로 경로를 만들면 Firestore 가 그 자리에서 예외를 던져 앱이 꺼진다 — 고른 프로젝트가 없을 때의 팀 ID,
     * 로그아웃 직후에 도착한 구독 응답이 쓰는 내 ID 가 그랬다 (11/24: 프로젝트 없이 문서 탭, 대화 탭에서 로그아웃).
     * 있을 수 없는 ID 로 바꿔 평소의 "찾지 못했어요" · 권한 오류 길로 보낸다. 앱이 만드는 ID 는 8자 이상이라 이 값과 겹치지 않는다.
     */
    static String docId(String raw) {
        return raw == null || raw.isEmpty() || raw.contains("/") || ".".equals(raw) || "..".equals(raw) ? NO_ID : raw;
    }

    private static final String NO_ID = "-";

    /** 업무 문서의 난이도. 없거나 1 · 2 · 3 이 아니면 null (v1.8) */
    private static Integer difficultyOf(DocumentSnapshot task) {
        Object raw = task.get("difficulty");
        return raw instanceof Number ? FirestoreRepo.cleanDifficulty(((Number) raw).intValue()) : null;
    }

    private static String leaderOf(DocumentSnapshot team) {
        String leader = team.getString("leaderUid");
        return leader == null ? "" : leader;
    }

    /** 업무 문서에 덮어쓸 값. 난이도를 건드리지 않는 수정이면 difficultyFields 는 null */
    private static Map<String, Object> editFields(String title, String phase, int estHours, String priority, Timestamp dueDate,
                                                  String detail, Map<String, Object> difficultyFields) {
        Map<String, Object> f = new HashMap<>();
        f.put("title", title);
        f.put("detail", detail);
        f.put("phase", phase);
        f.put("estHours", estHours);
        f.put("priority", priority == null ? "보통" : priority);
        f.put("dueDate", dueDate);
        if (difficultyFields != null) f.putAll(difficultyFields);
        return f;
    }

    private static Map<String, Object> difficultyFields(Integer difficulty, boolean approved, String byUid) {
        Map<String, Object> f = new HashMap<>();
        f.put("difficulty", difficulty);
        f.put("difficultyApproved", approved);
        f.put("difficultyByUid", byUid);
        return f;
    }

    /**
     * 주인 없는 업무는 누구나, 주인 있는 업무는 팀장만 바로 고친다.
     * 팀장 · 담당 · 지금 난이도를 읽는 것과 쓰는 것을 트랜잭션 하나로 묶는다 (v1.8) — 난이도를 바로 확정할지가
     * 팀장 여부에 달려 있어서, 읽고 나서 쓰기 전에 팀장이나 난이도가 바뀌면 낡은 판단으로 덮어쓰게 된다.
     * 업무 값 · 이어진 문서 칸 이름 · 기다리던 요청 지우기도 함께 쓴다 (칸 이름만 옛 이름으로 남는 어긋남을 막는다).
     */
    void updateTask(String teamId, Task edited, String uid, RepoCallback<Void> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        // 트랜잭션 안에서는 쿼리를 못 하므로 이어진 칸은 먼저 찾는다. 칸은 이름만 맞추면 돼서 그 사이 생긴 칸은 다음 수정 때 따라온다
        slots(teamId).whereEqualTo("taskId", edited.taskId).get().addOnSuccessListener(linked -> {
            DocumentReference teamRef = team(teamId), taskRef = tasks(teamId).document(docId(edited.taskId));
            DocumentReference noticeRef = notices(teamId).document();
            db.runTransaction((Transaction.Function<Integer>) tx -> {
                DocumentSnapshot team = tx.get(teamRef);
                DocumentSnapshot task = tx.get(taskRef);
                if (!task.exists()) return TX_MISSING;
                String owner = task.getString("assigneeUid");
                String leader = leaderOf(team);
                boolean byLeader = uid.equals(leader);
                if (!byLeader && ((owner != null && !owner.isEmpty()) || Boolean.TRUE.equals(task.getBoolean("confirmed")))) return TX_REFUSED;
                // 난이도 — null 이면 건드리지 않는다. 팀장이 적으면 바로 확정, 팀원이 바꾸면 다시 승인을 기다린다
                Integer d = FirestoreRepo.cleanDifficulty(edited.difficulty);
                boolean ask = d != null && !byLeader && !d.equals(difficultyOf(task));
                Map<String, Object> diff = d != null && (byLeader || ask) ? difficultyFields(d, byLeader, uid) : null;
                tx.update(taskRef, editFields(edited.title, edited.phase, edited.estHours, edited.priority, edited.dueDate, edited.detail, diff));
                for (DocumentSnapshot sl : linked.getDocuments()) tx.update(sl.getReference(), "title", edited.title);
                if (byLeader) tx.delete(taskEdits(teamId).document(docId(edited.taskId)));   // 남의 요청 정리는 팀장만 한다
                if (ask && !leader.isEmpty()) {
                    Notice n = newNotice(teamId, "수정요청", leader, FirestoreRepo.difficultyAskBody(edited.title, d), uid, edited.taskId);
                    n.noticeId = noticeRef.getId();
                    tx.set(noticeRef, n);
                }
                return TX_OK;
            }).addOnSuccessListener(code -> {
                if (code == TX_OK) cb.onResult(null);
                else cb.onError(new RepoException(code == TX_MISSING ? R.string.err_task_missing : R.string.err_edit_needs_leader));
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 요청 기록과 팀장에게 가는 "수정요청" 소식을 한 묶음으로 쓴다. 업무는 건드리지 않는다 */
    void requestTaskEdit(String teamId, TaskEdit edit, String uid, RepoCallback<Void> cb) {
        tasks(teamId).document(docId(edit.taskId)).get().addOnSuccessListener(task -> {
            if (!task.exists()) { cb.onError(new RepoException(R.string.err_task_missing)); return; }
            if (!uid.equals(task.getString("assigneeUid"))) { cb.onError(new RepoException(R.string.err_edit_not_mine)); return; }
            team(teamId).get().addOnSuccessListener(team -> {
                String leader = leaderOf(team);
                if (leader.isEmpty()) { cb.onError(new RepoException(R.string.err_edit_no_leader)); return; }
                team(teamId).collection("members").document(docId(uid)).get().addOnSuccessListener(me -> {
                    String name = me.getString("name");
                    String title = task.getString("title");
                    edit.requesterUid = uid;
                    edit.createdAt = Timestamp.now();
                    WriteBatch b = db.batch();
                    b.set(taskEdits(teamId).document(docId(edit.taskId)), edit);
                    Notice n = newNotice(teamId, "수정요청", leader,
                            (name == null ? "누군가" : name) + "님이 " + (title == null ? "" : title) + (edit.isRelease() ? " 되돌리기를 요청했어요" : " 수정을 요청했어요"), uid, edit.taskId);
                    b.set(notices(teamId).document(docId(n.noticeId)), n);
                    b.commit()
                            .addOnSuccessListener(v -> cb.onResult(null))
                            .addOnFailureListener(e -> cb.onError(asRepo(e)));
                }).addOnFailureListener(e -> cb.onError(asRepo(e)));
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadTaskEdits(String teamId, RepoCallback<List<TaskEdit>> cb) {
        taskEdits(teamId).get()
                .addOnSuccessListener(snap -> {
                    List<TaskEdit> out = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        TaskEdit e = d.toObject(TaskEdit.class);
                        if (e == null) continue;
                        e.taskId = d.getId();
                        if (e.requesterUid == null) e.requesterUid = "";
                        out.add(e);
                    }
                    cb.onResult(out);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /**
     * 팀장만 승인한다. 업무 반영 · 요청 지우기 · 기록 · 요청한 사람에게 가는 "수정승인" 소식을 트랜잭션 하나로 쓴다.
     * 요청 · 팀 · 업무를 트랜잭션 안에서 읽으므로(v1.8), 반영하는 요청과 지우는 요청이 늘 같은 것이고
     * 그 사이 끝난 난이도 승인 · 거절을 낡은 값으로 덮지 않는다.
     */
    void approveTaskEdit(String teamId, String taskId, String uid, RepoCallback<Void> cb) {
        slots(teamId).whereEqualTo("taskId", taskId).get().addOnSuccessListener(linked -> {
            DocumentReference reqRef = taskEdits(teamId).document(docId(taskId)), taskRef = tasks(teamId).document(docId(taskId));
            DocumentReference teamRef = team(teamId), logRef = taskEditLogs(teamId).document(), noticeRef = notices(teamId).document();
            db.runTransaction((Transaction.Function<Integer>) tx -> {
                DocumentSnapshot req = tx.get(reqRef);
                DocumentSnapshot team = tx.get(teamRef);
                DocumentSnapshot task = tx.get(taskRef);
                TaskEdit e = req.exists() ? req.toObject(TaskEdit.class) : null;
                if (e == null) return TX_STALE;
                if (!uid.equals(leaderOf(team))) return TX_REFUSED;
                if (!task.exists()) {
                    tx.delete(reqRef);   // 그 사이 업무가 없어졌으면 요청만 치운다
                    return TX_MISSING;
                }
                String body;
                if (e.isRelease()) {
                    // 되돌리기 요청을 승인하면 업무가 주인 없는 업무로 돌아간다 (v1.7)
                    String t0 = task.getString("title");
                    tx.update(taskRef, "assigneeUid", "", "status", "대기", "confirmed", false);
                    body = (t0 == null ? "업무" : t0) + " 되돌리기가 승인됐어요";
                } else {
                    // 요청에 난이도가 담겨 있고 지금과 다르면, 팀장이 승인한 값이므로 바로 확정한다 (v1.8)
                    Integer d = FirestoreRepo.cleanDifficulty(e.difficulty);
                    Map<String, Object> diff = d != null && !d.equals(difficultyOf(task))
                            ? difficultyFields(d, true, e.requesterUid) : null;
                    tx.update(taskRef, editFields(e.title, e.phase, e.estHours, e.priority, e.dueDate, e.detail, diff));
                    for (DocumentSnapshot sl : linked.getDocuments()) tx.update(sl.getReference(), "title", e.title);
                    body = e.title + " 수정이 승인됐어요";
                }
                tx.delete(reqRef);
                tx.set(logRef, logOf(task, e, taskId, uid, "승인"));
                Notice n = newNotice(teamId, "수정승인", e.requesterUid, body, uid, taskId);
                n.noticeId = noticeRef.getId();
                tx.set(noticeRef, n);
                return TX_OK;
            }).addOnSuccessListener(code -> {
                if (code == TX_OK) { cb.onResult(null); return; }
                cb.onError(new RepoException(code == TX_STALE ? R.string.err_edit_missing
                        : code == TX_REFUSED ? R.string.err_edit_needs_leader : R.string.err_task_missing));
            }).addOnFailureListener(x -> cb.onError(asRepo(x)));
        }).addOnFailureListener(x -> cb.onError(asRepo(x)));
    }

    /** 팀장이 거절하거나 요청한 사람이 거둔다. 팀장이 거절했을 때만 요청한 사람에게 알린다 */
    void rejectTaskEdit(String teamId, String taskId, String uid, RepoCallback<Void> cb) {
        taskEdits(teamId).document(docId(taskId)).get().addOnSuccessListener(req -> {
            if (!req.exists()) { cb.onError(new RepoException(R.string.err_edit_missing)); return; }
            String requester = req.getString("requesterUid");
            TaskEdit asked = req.toObject(TaskEdit.class);
            team(teamId).get().addOnSuccessListener(team -> {
                boolean leader = uid.equals(leaderOf(team));
                boolean mine = uid.equals(requester);
                if (!leader && !mine) { cb.onError(new RepoException(R.string.err_edit_needs_leader)); return; }
                tasks(teamId).document(docId(taskId)).get().addOnSuccessListener(task -> {
                    String title = task.getString("title");
                    WriteBatch b = db.batch();
                    b.delete(taskEdits(teamId).document(docId(taskId)));
                    if (!mine) {
                        if (asked != null && task.exists()) b.set(taskEditLogs(teamId).document(), logOf(task, asked, taskId, uid, "거절"));
                        Notice n = newNotice(teamId, "수정거절", requester,
                                (title == null ? "업무" : title) + " 수정 요청이 거절됐어요", uid, taskId);
                        b.set(notices(teamId).document(docId(n.noticeId)), n);
                    }
                    b.commit()
                            .addOnSuccessListener(v -> cb.onResult(null))
                            .addOnFailureListener(x -> cb.onError(asRepo(x)));
                }).addOnFailureListener(x -> cb.onError(asRepo(x)));
            }).addOnFailureListener(x -> cb.onError(asRepo(x)));
        }).addOnFailureListener(x -> cb.onError(asRepo(x)));
    }

    // ───────────────────────── 기여도 양식 · 난이도 승인 (v1.8) ─────────────────────────

    /**
     * 팀장인지 · 화면이 읽은 양식이 아직 그대로인지 확인하고, 양식과 "양식변경" 소식을 트랜잭션 하나로 쓴다.
     * 확인과 쓰기 사이에 팀장이 바뀌거나 다른 기기가 양식을 바꿔도 낡은 값이 덮어쓰지 않는다.
     */
    @SuppressWarnings("unchecked")
    void updateCreditForm(String teamId, List<String> fields, long expectedRevision, String uid, RepoCallback<Void> cb) {
        DocumentReference teamRef = team(teamId);
        Notice n = newNotice(teamId, "양식변경", "", FirestoreRepo.creditFormBody(fields), uid, "");
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            DocumentSnapshot team = tx.get(teamRef);
            if (!team.exists()) return TX_MISSING;
            if (!uid.equals(leaderOf(team))) return TX_REFUSED;
            Long rev = team.getLong("creditFormRevision");
            long current = rev == null ? 0 : rev;
            if (current != expectedRevision) return TX_STALE;
            Object raw = team.get("creditFields");
            if (FirestoreRepo.sameCreditForm(raw instanceof List ? (List<String>) raw : null, fields)) return TX_SAME;
            tx.update(teamRef, "creditFields", fields, "creditFormRevision", current + 1);
            tx.set(notices(teamId).document(docId(n.noticeId)), n);
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK || code == TX_SAME) { cb.onResult(null); return; }
            cb.onError(new RepoException(code == TX_MISSING ? R.string.err_project_missing
                    : code == TX_REFUSED ? R.string.err_form_needs_leader : R.string.err_form_stale));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /**
     * 팀장이 기다리는 난이도를 승인(그 값으로 확정)하거나 거절("중"으로 확정)한다.
     * 팀장 확인 · 아직 기다리는 중인지 확인 · 업무 고치기 · 기록 · 소식을 트랜잭션 하나로 묶어,
     * seen 은 팀장이 카드에서 본 난이도 — 두 번 누르거나 그 사이 난이도가 다른 값으로 바뀌었으면 처리하지 않는다.
     */
    void decideDifficulty(String teamId, String taskId, int seen, boolean approve, String uid, RepoCallback<Void> cb) {
        DocumentReference teamRef = team(teamId), taskRef = tasks(teamId).document(docId(taskId));
        DocumentReference logRef = taskEditLogs(teamId).document();
        DocumentReference noticeRef = notices(teamId).document();
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            DocumentSnapshot team = tx.get(teamRef);
            DocumentSnapshot task = tx.get(taskRef);
            if (!uid.equals(leaderOf(team))) return TX_REFUSED;
            if (!task.exists()) return TX_MISSING;
            Integer asked = difficultyOf(task);
            if (asked == null || asked != seen || Boolean.TRUE.equals(task.getBoolean("difficultyApproved"))) return TX_STALE;
            tx.update(taskRef, "difficulty", approve ? asked : Task.DIFFICULTY_MID, "difficultyApproved", true);
            String title = task.getString("title");
            String who = task.getString("difficultyByUid");
            Timestamp now = Timestamp.now();
            TaskEditLog l = new TaskEditLog();
            l.taskId = taskId;
            l.taskTitle = title == null ? "" : title;
            l.requesterUid = who == null ? "" : who;
            l.deciderUid = uid;
            l.result = approve ? "승인" : "거절";
            l.changes = FirestoreRepo.difficultyLogText(asked, approve);
            l.requestedAt = now;
            l.decidedAt = now;
            tx.set(logRef, l);
            if (who != null && !who.isEmpty() && !who.equals(uid)) {
                Notice n = newNotice(teamId, approve ? "수정승인" : "수정거절", who,
                        FirestoreRepo.difficultyDecidedBody(title, asked, approve), uid, taskId);
                n.noticeId = noticeRef.getId();
                tx.set(noticeRef, n);
            }
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK) { cb.onResult(null); return; }
            cb.onError(new RepoException(code == TX_REFUSED ? R.string.err_edit_needs_leader
                    : code == TX_MISSING ? R.string.err_task_missing : R.string.err_difficulty_missing));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadSlots(String teamId, List<String> phaseOrder, RepoCallback<List<Slot>> callback) {
        RepoCallback<List<Slot>> cb = Usage.counting(teamId, callback);
        slots(teamId).get()
                .addOnSuccessListener(snap -> {
                    List<Slot> out = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        Slot s = toSlot(d);
                        if (s != null) out.add(s);
                    }
                    // 미배치("")가 맨 앞, 그다음 단계 순서, 같은 단계 안에서는 order
                    Collections.sort(out, (a, b) -> {
                        int pa = a.phase.isEmpty() ? -1 : phaseOrder.indexOf(a.phase);
                        int pb = b.phase.isEmpty() ? -1 : phaseOrder.indexOf(b.phase);
                        return pa != pb ? Integer.compare(pa, pb) : Integer.compare(a.order, b.order);
                    });
                    cb.onResult(out);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void placeSlot(String teamId, String slotId, String phase, int order, RepoCallback<Void> cb) {
        slots(teamId).document(docId(slotId)).update("phase", phase, "order", order)
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(missingOr(e, R.string.err_slot_missing)));
    }

    /** 칸을 채우고 "…님이 ○○을 올렸어요" 소식을 한 묶음으로 쓴다. 소식 글은 칸 제목이 있어야 만들 수 있어 body 를 함수로 받는다 */
    void saveSlotLink(String teamId, String slotId, String linkUrl, String uid,
                      Function<String, String> bodyOf, RepoCallback<Void> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        com.google.firebase.firestore.DocumentReference ref = slots(teamId).document(docId(slotId));
        ref.get().addOnSuccessListener(d -> {
            if (!d.exists()) { cb.onError(new RepoException(R.string.err_slot_missing)); return; }
            String title = d.getString("title");
            WriteBatch b = db.batch();
            b.update(ref, "linkUrl", linkUrl, "assigneeUid", uid, "filledAt", Timestamp.now());
            Notice n = newNotice(teamId, "문서등록", "", bodyOf.apply(title == null ? "" : title), uid, "");
            b.set(notices(teamId).document(docId(n.noticeId)), n);
            b.commit()
                    .addOnSuccessListener(v -> cb.onResult(null))
                    .addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 파일 칸과 "…님이 ○○을 올렸어요" 소식을 한 묶음으로 쓴다 (v1.6) */
    void addFileLink(String teamId, Slot slot, String body, RepoCallback<Void> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        WriteBatch b = db.batch();
        b.set(slots(teamId).document(docId(slot.slotId)), slot);
        Notice n = newNotice(teamId, "문서등록", "", body, slot.assigneeUid, "");
        b.set(notices(teamId).document(docId(n.noticeId)), n);
        b.commit()
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 업무와 이어진 칸은 지우면 업무가 칸을 잃으므로 여기서 한 번 더 막는다 (v1.6) */
    void deleteFileSlot(String teamId, String slotId, RepoCallback<Void> cb) {
        com.google.firebase.firestore.DocumentReference ref = slots(teamId).document(docId(slotId));
        ref.get().addOnSuccessListener(d -> {
            String taskId = d.getString("taskId");
            if (!d.exists() || (taskId != null && !taskId.isEmpty())) {
                cb.onError(new RepoException(R.string.err_slot_missing));
                return;
            }
            ref.delete()
                    .addOnSuccessListener(v -> cb.onResult(null))
                    .addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 비운 칸에 옛 사람 · 날짜가 남으면 "누가 채웠다"로 잘못 보이므로 함께 지운다 */
    void clearSlotLink(String teamId, String slotId, RepoCallback<Void> cb) {
        slots(teamId).document(docId(slotId)).update("linkUrl", "", "assigneeUid", "", "filledAt", null)
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(missingOr(e, R.string.err_slot_missing)));
    }

    private Exception missingOr(@NonNull Exception e, @StringRes int missing) {
        if (e instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) e).getCode() == FirebaseFirestoreException.Code.NOT_FOUND) {
            return new RepoException(missing);
        }
        return asRepo(e);
    }

    // ───────────────────────── 회의 · 소식 · 팀장 (③) ─────────────────────────

    private com.google.firebase.firestore.CollectionReference polls(String teamId) {
        return team(teamId).collection("polls");
    }

    private com.google.firebase.firestore.CollectionReference notices(String teamId) {
        return team(teamId).collection("notices");
    }

    private com.google.firebase.firestore.CollectionReference leaderVotes(String teamId) {
        return team(teamId).collection("leaderVotes");
    }

    // 팀에는 회의 투표가 하나뿐이다. 문서 ID를 고정해 두 사람이 동시에 시작해도 하나만 생기게 한다
    private static final String POLL_ID = "main";

    private static MeetingPoll toPoll(DocumentSnapshot d) {
        MeetingPoll p = d.toObject(MeetingPoll.class);
        if (p == null) return null;
        p.pollId = d.getId();
        if (p.confirmedSlot == null) p.confirmedSlot = "";
        return p;
    }

    void loadPoll(String teamId, RepoCallback<MeetingPoll> cb) {
        polls(teamId).document(POLL_ID).get()
                .addOnSuccessListener(d -> cb.onResult(d.exists() ? toPoll(d) : null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 이미 있으면 그것을 돌려준다 */
    void createPoll(String teamId, String title, RepoCallback<MeetingPoll> cb) {
        com.google.firebase.firestore.DocumentReference ref = polls(teamId).document(POLL_ID);
        db.runTransaction((Transaction.Function<MeetingPoll>) tx -> {
            DocumentSnapshot d = tx.get(ref);
            if (d.exists()) return toPoll(d);
            MeetingPoll p = new MeetingPoll();
            p.title = title;
            p.from = Timestamp.now();
            p.to = new Timestamp(new Date(System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000));
            p.minutes = 60;
            p.confirmedSlot = "";
            tx.set(ref, p);
            p.pollId = POLL_ID;
            return p;
        }).addOnSuccessListener(cb::onResult).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    private static Map<String, List<String>> toVotes(QuerySnapshot snap) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (DocumentSnapshot d : snap.getDocuments()) {
            @SuppressWarnings("unchecked")
            List<String> keys = (List<String>) d.get("slotKeys");
            out.put(d.getId(), keys == null ? new ArrayList<String>() : new ArrayList<>(keys));
        }
        return out;
    }

    void loadVotes(String teamId, String pollId, RepoCallback<Map<String, List<String>>> cb) {
        polls(teamId).document(docId(pollId)).collection("votes").get()
                .addOnSuccessListener(snap -> cb.onResult(toVotes(snap)))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 다른 사람이 누르면 바로 내 화면에 반영되도록 스냅샷 리스너를 건다 */
    Subscription listenVotes(String teamId, String pollId, RepoCallback<Map<String, List<String>>> cb) {
        ListenerRegistration reg = polls(teamId).document(docId(pollId)).collection("votes")
                .addSnapshotListener((snap, e) -> {
                    if (e != null) { cb.onError(asRepo(e)); return; }
                    Usage.snap(teamId, snap);
                    if (snap != null) cb.onResult(toVotes(snap));
                });
        return reg::remove;
    }

    /** 내 표를 한 번에 덮어쓴다 ([저장하기]) */
    void saveMySlots(String teamId, String pollId, String uid, List<String> slotKeys, RepoCallback<Void> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        // 빈 ID 를 docId 가 "-" 로 바꾸면 없는 투표 아래에 내 칸이 저장될 수 있다(규칙은 부모 투표가 있는지 보지 않는다). 쓰기 전에 거른다
        if (pollId == null || !docId(pollId).equals(pollId)) { cb.onError(new RepoException(R.string.err_poll_missing)); return; }
        Map<String, Object> data = new HashMap<>();
        data.put("slotKeys", slotKeys);
        polls(teamId).document(docId(pollId)).collection("votes").document(docId(uid)).set(data)
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 팀장만 확정한다. 확정과 "회의확정" 소식을 한 묶음으로 쓴다 */
    void confirmMeeting(String teamId, String pollId, String slotKey, String uid, RepoCallback<Void> cb) {
        team(teamId).get().addOnSuccessListener(team -> {
            if (!uid.equals(team.getString("leaderUid"))) { cb.onError(new RepoException(R.string.err_leader_only)); return; }
            com.google.firebase.firestore.DocumentReference ref = polls(teamId).document(docId(pollId));
            ref.get().addOnSuccessListener(poll -> {
                if (!poll.exists()) { cb.onError(new RepoException(R.string.err_poll_missing)); return; }
                String[] p = slotKey.split("-");
                WriteBatch b = db.batch();
                b.update(ref, "confirmedSlot", slotKey);
                Notice n = newNotice(teamId, "회의확정", "", "회의가 " + p[0] + "요일 " + p[1] + "시로 정해졌어요", uid, "");
                b.set(notices(teamId).document(docId(n.noticeId)), n);
                b.commit()
                        .addOnSuccessListener(v -> cb.onResult(null))
                        .addOnFailureListener(e -> cb.onError(asRepo(e)));
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    private Notice newNotice(String teamId, String type, String targetUid, String body, String senderUid, String refId) {
        Notice n = new Notice();
        n.noticeId = notices(teamId).document().getId();
        n.teamId = teamId;
        n.type = type;
        n.targetUid = targetUid == null ? "" : targetUid;
        n.senderUid = senderUid == null ? "" : senderUid;
        n.refId = refId == null ? "" : refId;
        n.readBy = new ArrayList<>();
        n.body = body;
        n.createdAt = Timestamp.now();
        n.audience = "지연요청".equals(type) && !n.targetUid.isEmpty() ? "leader" : "team";
        return n;
    }

    private static Notice toNotice(DocumentSnapshot d) {
        Notice n = d.toObject(Notice.class);
        if (n == null) return null;
        n.noticeId = d.getId();
        if (n.targetUid == null) n.targetUid = "";
        if (n.senderUid == null) n.senderUid = "";
        if (n.refId == null) n.refId = "";
        if (n.readBy == null) n.readBy = new ArrayList<>();
        return n;
    }

    /** 팀 전체 소식과 나에게 온 소식만 남기고, 오래된 것이 앞에 오게(대화 흐름 순서) 한다 */
    private static List<Notice> visibleNotices(QuerySnapshot snap, String uid) {
        List<Notice> out = new ArrayList<>();
        for (DocumentSnapshot d : snap.getDocuments()) {
            Notice n = toNotice(d);
            if (n != null && n.createdAt != null && (n.targetUid.isEmpty() || n.targetUid.equals(uid) || "leader".equals(n.audience))) out.add(n);
        }
        Collections.sort(out, (a, b) -> a.createdAt.compareTo(b.createdAt));
        return out;
    }

    private Query visibleQuery(String teamId, String collection, String uid, boolean leader) {
        if (leader) return team(teamId).collection(collection);
        String author = "delays".equals(collection) ? "requesterUid" : "senderUid";
        return team(teamId).collection(collection).where(Filter.or(
                Filter.equalTo("audience", "team"), Filter.equalTo(author, uid)));
    }

    private void loadVisible(String teamId, String collection, String uid, RepoCallback<QuerySnapshot> cb) {
        memberRef(teamId, uid).get().addOnSuccessListener(me -> {
            visibleQuery(teamId, collection, uid, "팀장".equals(me.getString("role"))).get()
                    .addOnSuccessListener(cb::onResult).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadNotices(String teamId, String uid, RepoCallback<List<Notice>> callback) {
        RepoCallback<List<Notice>> cb = Usage.counting(teamId, callback);
        loadVisible(teamId, "notices", uid, new RepoCallback<QuerySnapshot>() {
            @Override public void onResult(QuerySnapshot snap) { cb.onResult(visibleNotices(snap, uid)); }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    Subscription listenNotices(String teamId, String uid, RepoCallback<List<Notice>> cb) {
        final ListenerRegistration[] feed = {null};
        final boolean[] stopped = {false};
        final int[] generation = {0};
        final Boolean[] lastLeader = {null};
        ListenerRegistration membership = memberRef(teamId, uid).addSnapshotListener((me, error) -> {
            if (stopped[0]) return;
            boolean isLeader = error == null && me != null && me.exists() && "팀장".equals(me.getString("role"));
            // 이름·역할 설명만 바뀌면 같은 소식 목록을 다시 읽지 않는다.
            if (error == null && me != null && me.exists() && feed[0] != null
                    && Boolean.valueOf(isLeader).equals(lastLeader[0])) return;
            int current = ++generation[0];
            if (feed[0] != null) { feed[0].remove(); feed[0] = null; }
            lastLeader[0] = null;
            // 팀장 교체나 소속 확인 실패 뒤 이전 비공개 목록을 화면에 남기지 않는다.
            cb.onResult(new ArrayList<>());
            if (error != null) { cb.onError(asRepo(error)); return; }
            if (me == null || !me.exists()) return;
            lastLeader[0] = isLeader;
            feed[0] = visibleQuery(teamId, "notices", uid, isLeader)
                    .addSnapshotListener((snap, e) -> {
                        if (stopped[0] || current != generation[0]) return;
                        if (e != null) { cb.onError(asRepo(e)); return; }
                        if (snap != null) cb.onResult(visibleNotices(snap, uid));
                    });
        });
        return () -> { stopped[0] = true; membership.remove(); if (feed[0] != null) feed[0].remove(); };
    }

    /** 내 모든 팀에서 서버가 허용한 소식만 모은다. */
    void loadMyNotices(String uid, List<String> teamIds, RepoCallback<List<Notice>> cb) {
        if (teamIds.isEmpty()) { cb.onResult(new ArrayList<>()); return; }
        final List<Notice> all = new ArrayList<>();
        final int[] pending = {teamIds.size()};
        final boolean[] failed = {false};
        for (String teamId : teamIds) loadNotices(teamId, uid, new RepoCallback<List<Notice>>() {
            @Override public void onResult(List<Notice> notices) {
                all.addAll(notices);
                if (--pending[0] == 0 && !failed[0]) {
                    Collections.sort(all, (a, b) -> b.createdAt.compareTo(a.createdAt));
                    cb.onResult(all);
                }
            }
            @Override public void onError(Exception e) { if (!failed[0]) { failed[0] = true; cb.onError(e); } }
        });
    }

    void addNotice(String teamId, Notice in, String uid, RepoCallback<Void> cb) {
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        Notice n = newNotice(teamId, in.type, in.targetUid, in.body,
                uid, in.refId);
        notices(teamId).document(docId(n.noticeId)).set(n)
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void markNoticeRead(String teamId, String noticeId, String uid, RepoCallback<Void> cb) {
        notices(teamId).document(docId(noticeId)).update("readBy", FieldValue.arrayUnion(uid))
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(missingOr(e, R.string.err_notice_missing)));
    }

    void voteLeader(String teamId, String voterUid, String candidateUid, RepoCallback<Void> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        Map<String, Object> data = new HashMap<>();
        data.put("candidateUid", candidateUid);
        leaderVotes(teamId).document(docId(voterUid)).set(data)
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadLeaderVotes(String teamId, RepoCallback<Map<String, String>> cb) {
        leaderVotes(teamId).get()
                .addOnSuccessListener(snap -> {
                    Map<String, String> out = new HashMap<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        String c = d.getString("candidateUid");
                        if (c != null) out.put(d.getId(), c);
                    }
                    cb.onResult(out);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 재선출 — 표를 모두 지운다. 팀장은 새로 확정될 때까지 그대로 둔다 */
    void resetLeaderVotes(String teamId, RepoCallback<Void> cb) {
        leaderVotes(teamId).get().addOnSuccessListener(snap -> {
            WriteBatch b = db.batch();
            for (DocumentSnapshot d : snap.getDocuments()) b.delete(d.getReference());
            b.commit()
                    .addOnSuccessListener(v -> cb.onResult(null))
                    .addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 팀원 문서 하나의 역할 두 칸만 고친다. 누가 고쳐도 되는지는 부르는 쪽(updateMemberRole)이 확인한다 (v1.5) */
    void updateMyRole(String teamId, String uid, String roleName, String roleDetail, RepoCallback<Void> cb) {
        java.util.Map<String, Object> fields = new java.util.HashMap<>();
        fields.put("roleName", roleName);
        fields.put("roleDetail", roleDetail);
        team(teamId).collection("members").document(docId(uid)).update(fields)
                .addOnSuccessListener(v -> {
                    FirestoreRepo.TeamBox box = repo.teams.get(teamId);
                    Member m = box == null ? null : box.members.get(uid);
                    if (m != null) { m.roleName = roleName; m.roleDetail = roleDetail; }
                    cb.onResult(null);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 내 것은 누구나, 다른 사람 것은 팀장만 고친다. 팀장 여부는 서버의 팀 문서에서 읽는다 (v1.6) */
    void updateMemberRole(String teamId, String uid, String me, String roleName, String roleDetail, RepoCallback<Void> cb) {
        if (uid.equals(me)) { updateMyRole(teamId, uid, roleName, roleDetail, cb); return; }
        team(teamId).get().addOnSuccessListener(team -> {
            if (!me.equals(leaderOf(team))) { cb.onError(new RepoException(R.string.err_role_needs_leader)); return; }
            updateMyRole(teamId, uid, roleName, roleDetail, cb);
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /**
     * 이 프로젝트에서 쓸 내 이름(닉네임)을 고친다. 팀원 문서의 name 한 칸이라 다른 프로젝트 이름은 그대로다.
     * 소식 글은 "〈이름〉님이 …" 로 굳어 저장되므로, 예전 소식의 옛 이름도 같은 묶음에서 새 이름으로 바꾼다.
     * 서버에 저장하므로 다른 팀원 화면에도 새 이름으로 보인다
     */
    void updateMyName(String teamId, String uid, String name, RepoCallback<Void> cb) {
        DocumentReference memberRef = team(teamId).collection("members").document(docId(uid));
        memberRef.get().addOnSuccessListener(me -> {
            if (!me.exists()) { cb.onError(new RepoException(R.string.err_member_missing)); return; }
            String old = me.getString("name");
            notices(teamId).whereEqualTo("senderUid", uid).get().addOnSuccessListener(snap -> {
                WriteBatch b = db.batch();
                b.update(memberRef, "name", name);
                int writes = 1;
                for (DocumentSnapshot d : snap.getDocuments()) {
                    if (writes >= 450) break;   // 한 묶음 500건 제한. 넘는 옛 소식은 옛 이름으로 남는다
                    String fixed = FirestoreRepo.renamedBody(d.getString("body"), d.getString("type"),
                            uid.equals(d.getString("senderUid")), old, name);
                    if (fixed != null) { b.update(d.getReference(), "body", fixed); writes++; }
                }
                b.commit().addOnSuccessListener(v -> {
                    FirestoreRepo.TeamBox box = repo.teams.get(teamId);
                    Member m = box == null ? null : box.members.get(uid);
                    if (m != null) m.name = name;
                    cb.onResult(null);
                }).addOnFailureListener(e -> cb.onError(asRepo(e)));
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** profilePhotos/{uid} 한 문서에 사진을 쓴다. null 이면 문서를 지운다 (마이페이지, 망다흐바야르) */
    void updateMyPhoto(String uid, String photo, RepoCallback<Void> cb) {
        DocumentReference ref = db.collection("profilePhotos").document(docId(uid));
        (photo == null ? ref.delete() : ref.set(java.util.Collections.singletonMap("photo", photo)))
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** profilePhotos/{uid} 의 사진. 문서가 없으면 null (마이페이지, 망다흐바야르) */
    void loadPhoto(String uid, RepoCallback<String> cb) {
        db.collection("profilePhotos").document(docId(uid)).get()
                .addOnSuccessListener(doc -> cb.onResult(doc.exists() ? doc.getString("photo") : null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 팀장 자리 · 모든 팀원의 역할 · "팀장확정" 소식을 한 묶음으로 바꾼다 (한 팀에 팀장은 한 명) */
    void setLeader(String teamId, String uid, String senderUid, RepoCallback<Void> cb) {
        team(teamId).collection("members").get().addOnSuccessListener(snap -> {
            String name = null;
            for (DocumentSnapshot d : snap.getDocuments()) if (d.getId().equals(uid)) name = d.getString("name");
            if (name == null) { cb.onError(new RepoException(R.string.err_member_missing)); return; }
            WriteBatch b = db.batch();
            b.update(team(teamId), "leaderUid", uid);
            for (DocumentSnapshot d : snap.getDocuments()) b.update(d.getReference(), "role", d.getId().equals(uid) ? "팀장" : "팀원");
            Notice n = newNotice(teamId, "팀장확정", "", name + "님이 팀장이 되었어요", senderUid, "");
            b.set(notices(teamId).document(docId(n.noticeId)), n);
            b.commit()
                    .addOnSuccessListener(v -> cb.onResult(null))
                    .addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    // ───────────────────────── 대화 · 기한 조정 · 컨디션 (④) ─────────────────────────

    private com.google.firebase.firestore.CollectionReference messages(String teamId) {
        return team(teamId).collection("messages");
    }

    private com.google.firebase.firestore.CollectionReference delays(String teamId) {
        return team(teamId).collection("delays");
    }

    private static List<Message> toMessages(QuerySnapshot snap) {
        List<Message> out = new ArrayList<>();
        for (DocumentSnapshot d : snap.getDocuments()) {
            Message m = d.toObject(Message.class);
            if (m == null || m.createdAt == null) continue;
            m.msgId = d.getId();
            out.add(m);
        }
        return out;
    }

    /** 최근 것부터 받은 목록을 화면이 쓰는 오래된 것부터 순서로 뒤집는다 */
    private static List<Message> oldestFirst(List<Message> newestFirst) {
        List<Message> out = new ArrayList<>(newestFirst);
        Collections.reverse(out);
        return out;
    }

    void loadMessages(String teamId, RepoCallback<List<Message>> callback) {
        RepoCallback<List<Message>> cb = Usage.counting(teamId, callback);
        messages(teamId).orderBy("createdAt", Query.Direction.DESCENDING).limit(Limits.of(null).chatWindow).get()
                .addOnSuccessListener(snap -> cb.onResult(oldestFirst(toMessages(snap))))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 다른 사람이 보내면 바로 내 화면에 나타나도록 스냅샷 리스너를 건다 */
    Subscription listenMessages(String teamId, RepoCallback<List<Message>> cb) {
        // 최근 메시지만 구독한다. 대화가 길어져도 열 때마다 전부 읽지 않게 하려는 것이다 (data/Limits)
        ListenerRegistration reg = messages(teamId).orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(Limits.of(null).chatWindow)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) { cb.onError(asRepo(e)); return; }
                    Usage.snap(teamId, snap);
                    if (snap != null) cb.onResult(oldestFirst(toMessages(snap)));
                });
        return reg::remove;
    }

    void sendMessage(String teamId, String senderUid, String body, RepoCallback<Message> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        if (body != null && body.length() > Limits.of(null).maxChatChars) {
            cb.onError(new RepoException(R.string.err_limit_text));
            return;
        }
        Message m = new Message();
        m.msgId = messages(teamId).document().getId();
        m.senderUid = senderUid;
        m.body = body;
        // 서버 시각이 올 때까지 createdAt 이 비는 것을 피하려고 보내는 쪽 시각을 쓴다
        m.createdAt = Timestamp.now();
        messages(teamId).document(docId(m.msgId)).set(m)
                .addOnSuccessListener(v -> cb.onResult(m))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadDelayRequests(String teamId, RepoCallback<List<DelayRequest>> cb) {
        loadVisible(teamId, "delays", uid(), new RepoCallback<QuerySnapshot>() {
            @Override public void onResult(QuerySnapshot snap) {
                    List<DelayRequest> out = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        DelayRequest r = d.toObject(DelayRequest.class);
                        if (r == null) continue;
                        r.reqId = d.getId();
                        if (r.acks == null) r.acks = new ArrayList<>();
                        if (r.reason == null) r.reason = "";
                        if (r.scope == null) r.scope = "팀 전체";
                        out.add(r);
                    }
                    cb.onResult(out);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    /**
     * 요청 기록 · 업무 기한 변경 · "지연요청" 소식을 한 묶음으로 쓴다. 기한만 바뀌고 알림이 안 가는 어긋남을 막는다.
     * 팀장 여부는 서버의 팀 문서에서 읽는다 (화면이 가진 값이 낡았을 수 있다).
     */
    void sendDelayRequest(String teamId, DelayRequest req, String uid, String requesterName, RepoCallback<Void> cb) {
        tasks(teamId).document(docId(req.taskId)).get().addOnSuccessListener(task -> {
            if (!task.exists()) { cb.onError(new RepoException(R.string.err_task_missing)); return; }
            if (!uid.equals(task.getString("assigneeUid"))) { cb.onError(new RepoException(R.string.err_not_my_task)); return; }
            team(teamId).get().addOnSuccessListener(team -> {
                String leader = team.getString("leaderUid");
                if (leader == null) leader = "";
                // 화면을 연 뒤에 확정됐을 수 있어 서버에서 읽은 값으로 한 번 더 본다
                if (Boolean.TRUE.equals(task.getBoolean("confirmed")) && !uid.equals(leader)) { cb.onError(new RepoException(R.string.delay_confirmed)); return; }
                boolean onlyLeader = "팀장에게만".equals(req.scope);
                if (onlyLeader && leader.isEmpty()) { cb.onError(new RepoException(R.string.err_no_leader)); return; }
                if (onlyLeader && leader.equals(uid)) { cb.onError(new RepoException(R.string.err_leader_self)); return; }
                req.reqId = delays(teamId).document().getId();
                req.noticeId = req.reqId; // 확인할 때 소식 전체를 읽지 않도록 새 요청은 같은 ID로 소식을 연결한다.
                req.requesterUid = uid;
                req.oldDue = task.getTimestamp("dueDate");
                req.reason = req.reason == null ? "" : req.reason;
                req.scope = req.scope == null ? "팀 전체" : req.scope;
                req.audience = onlyLeader ? "leader" : "team";
                req.acks = new ArrayList<>();
                req.createdAt = Timestamp.now();
                String title = task.getString("title");
                final String leaderUid = leader;
                // 승인을 기다리는 내 수정 요청에는 요청하던 때의 기한이 통째로 담겨 있다. 그대로 두면 팀장이 그 요청을 승인할 때
                // 방금 미룬 기한이 옛 날짜로 되돌아간다 (11/24 화면 확인). 기다리는 요청의 기한도 같은 묶음에서 맞춘다
                DocumentReference pendingRef = taskEdits(teamId).document(docId(req.taskId));
                Notice n = newNotice(teamId, "지연요청", onlyLeader ? leaderUid : "",
                        requesterName + "님이 " + (title == null ? "" : title) + " 기한 조정을 요청했어요", uid, req.reqId);
                n.noticeId = req.noticeId;
                pendingRef.get().addOnSuccessListener(pending -> {
                    boolean withEdit = pending.exists() && uid.equals(pending.getString("requesterUid"))
                            && !TaskEdit.KIND_RELEASE.equals(pending.getString("kind"));
                    delayBatch(teamId, req, n, withEdit ? pendingRef : null).commit()
                            .addOnSuccessListener(v -> cb.onResult(null))
                            .addOnFailureListener(e -> {
                                if (!withEdit) { cb.onError(asRepo(e)); return; }
                                // 조회와 쓰기 사이에 팀장이 그 수정 요청을 승인 · 거절했으면 고칠 문서가 없어 묶음 전체가 거절된다.
                                // 요청이 정말 사라졌을 때만 그 줄을 빼고 한 번 다시 보낸다 (묶음은 통째로 실패했으므로 두 번 쓰이지 않는다)
                                pendingRef.get(Source.SERVER).addOnSuccessListener(now -> {
                                    if (now.exists()) { cb.onError(asRepo(e)); return; }
                                    // 승인됐다면 업무 기한이 그 요청의 값으로 바뀌었을 수 있다. 옛 기한을 그대로 보내면 규칙이 거절하므로 다시 읽는다
                                    tasks(teamId).document(docId(req.taskId)).get(Source.SERVER).addOnSuccessListener(fresh -> {
                                        if (!fresh.exists() || !uid.equals(fresh.getString("assigneeUid"))) { cb.onError(asRepo(e)); return; }
                                        req.oldDue = fresh.getTimestamp("dueDate");
                                        delayBatch(teamId, req, n, null).commit()
                                                .addOnSuccessListener(v -> cb.onResult(null))
                                                .addOnFailureListener(e2 -> cb.onError(asRepo(e2)));
                                    }).addOnFailureListener(e2 -> cb.onError(asRepo(e)));
                                }).addOnFailureListener(e2 -> cb.onError(asRepo(e)));
                            });
                }).addOnFailureListener(e -> cb.onError(asRepo(e)));
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 기한 조정 한 묶음: 요청 기록 · 업무 기한 · (있으면) 기다리는 내 수정 요청의 기한 · 소식 */
    private WriteBatch delayBatch(String teamId, DelayRequest req, Notice n, DocumentReference pendingEdit) {
        WriteBatch b = db.batch();
        b.set(delays(teamId).document(docId(req.reqId)), req);
        b.update(tasks(teamId).document(docId(req.taskId)), "dueDate", req.newDue);
        if (pendingEdit != null) b.update(pendingEdit, "dueDate", req.newDue);
        b.set(notices(teamId).document(docId(n.noticeId)), n);
        return b;
    }

    void ackDelayRequest(String teamId, String reqId, String uid, RepoCallback<Void> cb) {
        DocumentReference ref = delays(teamId).document(docId(reqId));
        db.runTransaction(tx -> {
            DocumentSnapshot request = tx.get(ref);
            if (!request.exists()) return TX_MISSING;
            String noticeId = request.getString("noticeId");
            tx.update(ref, "acks", FieldValue.arrayUnion(uid));
            // 옛 소식의 임의 ID는 배포 전 이행으로 연결한다. 짝 없는 옛 요청도 확인 자체는 저장한다.
            if (noticeId != null && !noticeId.isEmpty())
                tx.update(notices(teamId).document(docId(noticeId)), "updatedAt", FieldValue.serverTimestamp());
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK) cb.onResult(null);
            else cb.onError(new RepoException(R.string.err_request_missing));
        }).addOnFailureListener(e -> cb.onError(missingOr(e, R.string.err_request_missing)));
    }

    private static final String[] LEVELS = {"여유", "괜찮음", "빠듯", "버거움"};

    /** 보낸 사람은 저장하지 않고 숫자만 올린다. 여러 사람이 동시에 눌러도 맞게 늘도록 서버 증가(increment)를 쓴다 */
    void bumpCondition(String teamId, String week, String level, RepoCallback<Void> cb) {
        Map<String, Object> counts = new HashMap<>();
        counts.put(level, FieldValue.increment(1));
        Map<String, Object> data = new HashMap<>();
        data.put("week", week);
        data.put("counts", counts);
        team(teamId).collection("conditions").document(docId(week))
                .set(data, SetOptions.merge())
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadCondition(String teamId, String week, RepoCallback<Condition> cb) {
        team(teamId).collection("conditions").document(docId(week)).get()
                .addOnSuccessListener(d -> {
                    Condition c = new Condition();
                    c.week = week;
                    c.counts = new LinkedHashMap<>();
                    for (String k : LEVELS) {
                        Long n = d.exists() ? d.getLong("counts." + k) : null;
                        c.counts.put(k, n == null ? 0 : n.intValue());
                    }
                    cb.onResult(c);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    // ───────────────────────── 채팅방 (11/16) ─────────────────────────
    // "전체" 방은 위의 messages(teamId) 를 그대로 쓴다. 여기는 그 밖의 방만 다룬다.
    //   teams/{teamId}/chatMeta/rooms            { activeRoomIds: [방 ID …] }  ← 5개 제한을 지키는 문서
    //   teams/{teamId}/rooms/{roomId}            ChatRoom
    //   teams/{teamId}/rooms/{roomId}/messages   Message

    private static final int TX_FULL = 6, TX_NOT_MEMBER = 7, TX_NOT_JOINED = 8;
    // 한 번에 지우는 글 수. 묶음 쓰기 한도(500)보다 작게 잡는다
    private static final int PURGE_PAGE = 400;
    // 같은 방의 글 지우기가 겹쳐 돌지 않게 한다 (지우기 직후와 방 목록 구독이 함께 부를 수 있다)
    private final java.util.Set<String> purging = new java.util.HashSet<>();

    private com.google.firebase.firestore.CollectionReference rooms(String teamId) {
        return team(teamId).collection("rooms");
    }

    private DocumentReference roomMeta(String teamId) {
        return team(teamId).collection("chatMeta").document("rooms");
    }

    private com.google.firebase.firestore.CollectionReference roomMessages(String teamId, String roomId) {
        return rooms(teamId).document(docId(roomId)).collection("messages");
    }

    private DocumentReference memberRef(String teamId, String uid) {
        return team(teamId).collection("members").document(docId(uid));
    }

    private static ChatRoom toRoom(DocumentSnapshot d) {
        ChatRoom r = d.toObject(ChatRoom.class);
        if (r == null) return null;
        r.roomId = d.getId();
        if (r.name == null) r.name = "";
        if (r.creatorUid == null) r.creatorUid = "";
        if (r.participantUids == null) r.participantUids = new ArrayList<>();
        return r;
    }

    @SuppressWarnings("unchecked")
    private static List<String> activeRoomIds(DocumentSnapshot meta) {
        Object raw = meta.exists() ? meta.get("activeRoomIds") : null;
        return raw instanceof List ? new ArrayList<>((List<String>) raw) : new ArrayList<String>();
    }

    private static Map<String, Object> metaOf(List<String> ids) {
        Map<String, Object> m = new HashMap<>();
        m.put("activeRoomIds", ids);
        return m;
    }

    /** 지우는 중인 방은 빼고 만든 순서로 준다. 내가 지우다 만 방이 있으면 남은 글을 마저 지운다 */
    Subscription listenRooms(String teamId, String uid, RepoCallback<List<ChatRoom>> cb) {
        ListenerRegistration reg = rooms(teamId).addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE, (snap, e) -> {
            if (e != null) { cb.onError(asRepo(e)); return; }
            if (snap == null) return;
            Usage.snap(teamId, snap);
            boolean serverConfirmed = !snap.getMetadata().isFromCache() && !snap.getMetadata().hasPendingWrites();
            List<ChatRoom> out = new ArrayList<>();
            for (DocumentSnapshot d : snap.getDocuments()) {
                ChatRoom r = toRoom(d);
                if (r == null) continue;
                if (r.deletedAt != null) {
                    if (serverConfirmed && uid.equals(r.creatorUid)) purgeRoom(teamId, r.roomId);
                    continue;
                }
                out.add(r);
            }
            Collections.sort(out, (a, b) -> {
                if (a.createdAt == null || b.createdAt == null) return a.createdAt == null ? (b.createdAt == null ? 0 : -1) : 1;
                return a.createdAt.compareTo(b.createdAt);
            });
            if (cb instanceof FirestoreRepo.RoomsCallback)
                ((FirestoreRepo.RoomsCallback) cb).onRoomsResult(out, serverConfirmed);
            else cb.onResult(out);
        });
        return reg::remove;
    }

    /**
     * 방 수를 세는 문서(chatMeta/rooms)를 트랜잭션으로 읽고 쓴다. 두 사람이 동시에 다섯째 방을 만들어도
     * 같은 문서를 건드리므로 한쪽이 다시 돌고, 그때는 이미 다 차 있어 막힌다.
     */
    void createRoom(String teamId, String name, String uid, RepoCallback<ChatRoom> cb) {
        ChatRoom r = new ChatRoom();
        r.roomId = rooms(teamId).document().getId();   // 트랜잭션이 다시 돌아도 같은 ID 를 쓰도록 밖에서 정한다
        r.name = name;
        r.creatorUid = uid;
        r.participantUids = new ArrayList<>(Collections.singletonList(uid));   // 만든 사람은 바로 들어간 것으로
        r.createdAt = Timestamp.now();
        DocumentReference metaRef = roomMeta(teamId), roomRef = rooms(teamId).document(docId(r.roomId)), me = memberRef(teamId, uid);
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            if (!tx.get(me).exists()) return TX_NOT_MEMBER;
            List<String> ids = activeRoomIds(tx.get(metaRef));
            if (ids.size() >= FirestoreRepo.MAX_ROOMS) return TX_FULL;
            ids.add(r.roomId);
            tx.set(roomRef, r);
            tx.set(metaRef, metaOf(ids));
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK) cb.onResult(r);
            else cb.onError(new RepoException(code == TX_FULL ? R.string.err_room_full : R.string.err_room_not_member));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 이미 들어와 있어도 성공이다 (arrayUnion). 지워진 방에는 들어갈 수 없다 */
    void joinRoom(String teamId, String roomId, String uid, RepoCallback<Void> cb) {
        DocumentReference roomRef = rooms(teamId).document(docId(roomId)), me = memberRef(teamId, uid);
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            if (!tx.get(me).exists()) return TX_NOT_MEMBER;
            DocumentSnapshot room = tx.get(roomRef);
            if (!room.exists() || room.get("deletedAt") != null) return TX_MISSING;
            tx.update(roomRef, "participantUids", FieldValue.arrayUnion(uid));
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK) cb.onResult(null);
            else cb.onError(new RepoException(code == TX_MISSING ? R.string.err_room_missing : R.string.err_room_not_member));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /**
     * 만든 사람만. 트랜잭션으로 방에 "지우는 중" 표시를 하고 방 수에서 빼면 그 순간부터 목록 · 쓰기에서 사라지고 자리가 난다.
     * Firestore 는 문서를 지워도 그 아래 글이 남으므로, 글과 방 문서는 그 뒤에 나눠서 지운다 (purgeRoom).
     * 중간에 끊기면 만든 사람의 기기가 방 목록을 다시 구독할 때 이어서 지운다.
     */
    void deleteRoom(String teamId, String roomId, String uid, RepoCallback<Void> cb) {
        DocumentReference metaRef = roomMeta(teamId), roomRef = rooms(teamId).document(docId(roomId));
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            if (!tx.get(memberRef(teamId, uid)).exists()) return TX_NOT_MEMBER;
            DocumentSnapshot room = tx.get(roomRef);
            if (!room.exists()) return TX_MISSING;
            if (!uid.equals(room.getString("creatorUid"))) return TX_REFUSED;
            List<String> ids = activeRoomIds(tx.get(metaRef));
            ids.remove(roomId);
            if (room.get("deletedAt") == null) tx.update(roomRef, "deletedAt", Timestamp.now());
            tx.set(metaRef, metaOf(ids));
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK) { cb.onResult(null); purgeRoom(teamId, roomId); return; }
            cb.onError(new RepoException(code == TX_MISSING ? R.string.err_room_missing
                    : code == TX_NOT_MEMBER ? R.string.err_room_not_member : R.string.err_room_not_creator));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 지우는 중인 방의 글을 한 묶음씩 지우고, 다 지우면 방 문서를 지운다. 실패하면 다음 구독 때 다시 한다 */
    private void purgeRoom(String teamId, String roomId) {
        final String key = teamId + "/" + roomId;
        if (!purging.add(key)) return;
        purgePage(teamId, roomId, key);
    }

    private void purgePage(String teamId, String roomId, String key) {
        roomMessages(teamId, roomId).limit(PURGE_PAGE).get(com.google.firebase.firestore.Source.SERVER).addOnSuccessListener(snap -> {
            if (snap.isEmpty()) {
                rooms(teamId).document(docId(roomId)).delete().addOnCompleteListener(t -> purging.remove(key));
                return;
            }
            WriteBatch b = db.batch();
            for (DocumentSnapshot d : snap.getDocuments()) b.delete(d.getReference());
            b.commit()
                    .addOnSuccessListener(v -> purgePage(teamId, roomId, key))
                    .addOnFailureListener(e -> purging.remove(key));
        }).addOnFailureListener(e -> purging.remove(key));
    }

    Subscription listenRoomMessages(String teamId, String roomId, RepoCallback<List<Message>> cb) {
        // 방 안에서도 최근 메시지만 구독한다 (data/Limits 의 chatWindow)
        ListenerRegistration reg = roomMessages(teamId, roomId).orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(Limits.of(null).chatWindow)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) { cb.onError(asRepo(e)); return; }
                    Usage.snap(teamId, snap);
                    if (snap != null) cb.onResult(oldestFirst(toMessages(snap)));
                });
        return reg::remove;
    }

    /**
     * 들어온 사람만 쓴다. 방이 지워지는 것과 겹쳐도 지워진 방에 글이 남지 않도록,
     * 방 문서를 읽는 것과 글을 쓰는 것을 트랜잭션 하나로 묶는다.
     */
    @SuppressWarnings("unchecked")
    void sendRoomMessage(String teamId, String roomId, String senderUid, String body, RepoCallback<Message> cb) {
        if (Usage.blocked(teamId)) { cb.onError(new RepoException(R.string.err_quota_team)); return; }
        Usage.write(teamId);   // 사용량 추정 (data/Usage)
        if (body != null && body.length() > Limits.of(null).maxChatChars) {
            cb.onError(new RepoException(R.string.err_limit_text));
            return;
        }
        Message m = new Message();
        m.msgId = roomMessages(teamId, roomId).document().getId();
        m.senderUid = senderUid;
        m.body = body;
        m.createdAt = Timestamp.now();
        DocumentReference roomRef = rooms(teamId).document(docId(roomId)), me = memberRef(teamId, senderUid);
        DocumentReference msgRef = roomMessages(teamId, roomId).document(docId(m.msgId));
        db.runTransaction((Transaction.Function<Integer>) tx -> {
            if (!tx.get(me).exists()) return TX_NOT_MEMBER;
            DocumentSnapshot room = tx.get(roomRef);
            if (!room.exists() || room.get("deletedAt") != null) return TX_MISSING;
            Object joined = room.get("participantUids");
            if (!(joined instanceof List) || !((List<Object>) joined).contains(senderUid)) return TX_NOT_JOINED;
            tx.set(msgRef, m);
            return TX_OK;
        }).addOnSuccessListener(code -> {
            if (code == TX_OK) { cb.onResult(m); return; }
            cb.onError(new RepoException(code == TX_MISSING ? R.string.err_room_missing
                    : code == TX_NOT_JOINED ? R.string.err_room_need_join : R.string.err_room_not_member));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    // ───────────────────────── 거울과 오류 ─────────────────────────

    private void mirrorUser(User u) {
        repo.users.put(u.uid, u);
    }

    /**
     * Firestore에서 읽은 팀을 가짜 쪽에도 둔다. 없으면 새로 만들고(업무 틀은 이 폰에서만 보인다 — ③을 옮기면 사라질 임시),
     * 있으면 팀 정보만 갱신한다.
     */
    private Team mirrorTeam(DocumentSnapshot doc) {
        Team t = doc.toObject(Team.class);
        t.teamId = doc.getId();
        if (t.phases == null) t.phases = new ArrayList<>();
        if (t.leaderUid == null) t.leaderUid = "";
        FirestoreRepo.TeamBox box = repo.teams.get(t.teamId);
        if (box == null) {
            repo.mirrorNewTeam(t);
        } else {
            box.team = t;
        }
        return t;
    }

    private RepoException authError(Exception e) {
        @StringRes int res;
        if (e instanceof FirebaseAuthUserCollisionException) res = R.string.err_email_taken;
        else if (e instanceof FirebaseAuthWeakPasswordException) res = R.string.err_password_short;
        else if (e instanceof FirebaseAuthInvalidCredentialsException
                || e instanceof FirebaseAuthInvalidUserException) res = R.string.err_wrong_login;
        else res = R.string.err_unknown;
        return new RepoException(res);
    }

    private Exception asRepo(@NonNull Exception e) {
        // 트랜잭션 안에서 던진 RepoException 은 Firestore 예외의 원인으로 감싸져 돌아온다. 원인을 꺼내지 않으면
        // "혼자 남았다" · "프로젝트 정보가 바뀌었다" 같은 안내가 전부 "문제가 생겼어요"로 뭉개진다 (11/24 GPT 검토)
        for (Throwable cause = e; cause != null; cause = cause.getCause())
            if (cause instanceof RepoException) return (RepoException) cause;
        if (quotaExceeded(e)) return new RepoException(R.string.err_quota_exceeded);
        return new RepoException(R.string.err_unknown);
    }

    /** 무료 요금제 하루 사용량이 다 찼다는 서버 답 (data/QuotaReset) */
    static boolean quotaExceeded(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause())
            if (cause instanceof FirebaseFirestoreException
                    && ((FirebaseFirestoreException) cause).getCode() == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED)
                return true;
        return false;
    }
}
