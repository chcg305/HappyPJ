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
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.model.User;

import java.util.ArrayList;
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
    }

    String uid() {
        FirebaseUser u = auth.getCurrentUser();
        return u == null ? "" : u.getUid();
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
                    // 인증 계정만 만들어지고 users 문서 쓰기가 실패하면 다음 로그인 때 문서를 다시 만든다 (signIn)
                    db.collection("users").document(u.uid).set(u)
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
    }

    /** users 문서를 읽는다. 없으면(가입 직후 쓰기 실패 등) 이름 없이 새로 만들어 둔다 */
    private void loadMe(String uid, String emailIfNew, RepoCallback<User> cb) {
        db.collection("users").document(uid).get()
                .addOnSuccessListener(doc -> {
                    User u = doc.toObject(User.class);
                    if (u == null) {
                        u = new User();
                        u.uid = uid;
                        u.name = emailIfNew.substring(0, emailIfNew.indexOf('@'));
                        u.email = emailIfNew;
                        u.color = FirestoreRepo.avatarColor(repo.users.size());
                        u.createdAt = Timestamp.now();
                        u.teamIds = new ArrayList<>();
                        db.collection("users").document(uid).set(u);
                    }
                    if (u.teamIds == null) u.teamIds = new ArrayList<>();
                    u.uid = uid;
                    mirrorUser(u);
                    cb.onResult(u);
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    /** 내 사용자 문서가 필요한데 아직 안 읽었으면 읽고 이어간다 (앱을 다시 켠 직후 등) */
    private void withMe(RepoCallback<?> cb, MeTask task) {
        String uid = uid();
        if (uid.isEmpty()) { cb.onError(new RepoException(R.string.err_need_login)); return; }
        User me = repo.users.get(uid);
        if (me != null) { task.run(me); return; }
        FirebaseUser fu = auth.getCurrentUser();
        loadMe(uid, fu == null || fu.getEmail() == null ? "user@unknown" : fu.getEmail(), new RepoCallback<User>() {
            @Override public void onResult(User u) { task.run(u); }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    private interface MeTask { void run(User me); }

    // ───────────────────────── 팀 ─────────────────────────

    /** 가짜 쪽에서 팀 틀(box)을 만들어 준 것을 Firestore에 쓴다. 팀 · 팀원 · 내 teamIds를 한 묶음(batch)으로 쓴다 (마스터 8.4) */
    void saveNewTeam(FirestoreRepo.TeamBox box, User me, RepoCallback<Team> cb) {
        Team team = box.team;
        Member m = box.members.get(me.uid);
        WriteBatch b = db.batch();
        b.set(db.collection("teams").document(team.teamId), team);
        b.set(db.collection("teams").document(team.teamId).collection("members").document(me.uid), m);
        b.update(db.collection("users").document(me.uid), "teamIds", FieldValue.arrayUnion(team.teamId));
        b.commit()
                .addOnSuccessListener(v -> cb.onResult(team))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void findTeamByCode(String code, RepoCallback<Team> cb) {
        db.collection("teams").whereEqualTo("inviteCode", code).limit(1).get()
                .addOnSuccessListener(snap -> {
                    if (snap.isEmpty()) { cb.onResult(null); return; }
                    cb.onResult(mirrorTeam(snap.getDocuments().get(0)));
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void joinTeam(String code, RepoCallback<Team> cb) {
        withMe(cb, me -> findTeamByCode(code, new RepoCallback<Team>() {
            @Override public void onResult(Team team) {
                if (team == null) { cb.onError(new RepoException(R.string.err_wrong_code)); return; }
                addMeToTeam(team, me, cb);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        }));
    }

    private void addMeToTeam(Team team, User me, RepoCallback<Team> cb) {
        DocumentReference memberRef =
                db.collection("teams").document(team.teamId).collection("members").document(me.uid);
        memberRef.get().addOnSuccessListener(existing -> {
            if (existing.exists()) { cb.onResult(team); return; }   // 이미 팀원이면 역할을 덮어쓰지 않는다
            Member m = new Member();
            m.uid = me.uid;
            m.role = "팀원";
            m.roleName = "";
            m.weeklyHours = 8;
            m.name = me.name;
            m.color = me.color;
            WriteBatch b = db.batch();
            b.set(memberRef, m);
            b.update(db.collection("users").document(me.uid), "teamIds", FieldValue.arrayUnion(team.teamId));
            b.commit()
                    .addOnSuccessListener(v -> {
                        FirestoreRepo.TeamBox box = repo.teams.get(team.teamId);
                        if (box != null) repo.addMember(box, me, "팀원");
                        cb.onResult(team);
                    })
                    .addOnFailureListener(e -> cb.onError(asRepo(e)));
        }).addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadMyTeams(RepoCallback<List<Team>> cb) {
        withMe(cb, me -> {
            // 서버에 있는 최신 teamIds를 쓰려고 users 문서를 다시 읽는다
            db.collection("users").document(me.uid).get().addOnSuccessListener(doc -> {
                User fresh = doc.toObject(User.class);
                final List<String> ids = fresh == null || fresh.teamIds == null ? new ArrayList<String>() : fresh.teamIds;
                me.teamIds = new ArrayList<>(ids);
                if (ids.isEmpty()) { cb.onResult(new ArrayList<>()); return; }
                loadTeamsByIds(ids, cb);
            }).addOnFailureListener(e -> cb.onError(asRepo(e)));
        });
    }

    private void loadTeamsByIds(List<String> ids, RepoCallback<List<Team>> cb) {
        // whereIn 은 한 번에 열 개까지만 받는다
        final List<Team> out = new ArrayList<>();
        final int[] pending = {0};
        final boolean[] failed = {false};
        for (int i = 0; i < ids.size(); i += 10) pending[0]++;
        for (int i = 0; i < ids.size(); i += 10) {
            List<String> chunk = ids.subList(i, Math.min(i + 10, ids.size()));
            db.collection("teams").whereIn(FieldPath.documentId(), chunk).get()
                    .addOnSuccessListener((QuerySnapshot snap) -> {
                        for (DocumentSnapshot d : snap.getDocuments()) out.add(mirrorTeam(d));
                        if (--pending[0] == 0 && !failed[0]) {
                            // 가입한 순서(teamIds 순서)를 지킨다
                            List<Team> sorted = new ArrayList<>();
                            for (String id : ids) for (Team t : out) if (t.teamId.equals(id)) sorted.add(t);
                            cb.onResult(sorted);
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (!failed[0]) { failed[0] = true; cb.onError(asRepo(e)); }
                    });
        }
    }

    void loadTeam(String teamId, RepoCallback<Team> cb) {
        db.collection("teams").document(teamId).get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) { cb.onError(new RepoException(R.string.err_project_missing)); return; }
                    cb.onResult(mirrorTeam(doc));
                })
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void loadMembers(String teamId, RepoCallback<List<Member>> cb) {
        db.collection("teams").document(teamId).collection("members").get()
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
    void leaveTeam(String teamId, boolean wasLeader, RepoCallback<Void> cb) {
        String uid = uid();
        WriteBatch b = db.batch();
        b.delete(db.collection("teams").document(teamId).collection("members").document(uid));
        b.update(db.collection("users").document(uid), "teamIds", FieldValue.arrayRemove(teamId));
        if (wasLeader) b.update(db.collection("teams").document(teamId), "leaderUid", "");
        b.commit()
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    void addPhase(String teamId, String phase, RepoCallback<Void> cb) {
        db.collection("teams").document(teamId).update("phases", FieldValue.arrayUnion(phase))
                .addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> cb.onError(asRepo(e)));
    }

    // ───────────────────────── 거울과 오류 ─────────────────────────

    private void mirrorUser(User u) {
        repo.users.put(u.uid, u);
    }

    /**
     * Firestore에서 읽은 팀을 가짜 쪽에도 둔다. 없으면 새로 만들고(업무 틀은 이 폰에서만 보인다 — ③을 옮기면 사라질 임시),
     * 있으면 팀 정보만 갱신한다. 팀장은 ⑤를 옮길 때까지 가짜 쪽에서만 바뀌므로 서버 값이 비어 있으면 로컬 값을 지킨다.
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
            if (t.leaderUid.isEmpty()) t.leaderUid = box.team.leaderUid;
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
        return e instanceof RepoException ? e : new RepoException(R.string.err_unknown);
    }
}
