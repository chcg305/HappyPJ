package com.kookmin.happyproject.data;

import android.os.Handler;
import android.os.Looper;
import android.util.Patterns;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Source;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.model.AccountDeleteCheck;
import com.kookmin.happyproject.model.Team;
import com.kookmin.happyproject.model.User;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 기존 저장소 구현과 충돌하지 않도록 출시용 계정 작업을 분리한다. 화면은 FirestoreRepo만 부른다. */
final class AccountOps {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean deleting, authenticating;
    private static long nextVerificationAt;
    private static String verificationUid = "";
    private static FirebaseFirestore clearingCache;
    private static final List<RepoCallback<Void>> cleanupCallbacks = new ArrayList<>();

    private AccountOps() {}
    private static FirestoreRepo repo() { return FirestoreRepo.get(); }
    private static FirebaseFirestore db() { return FirebaseFirestore.getInstance(); }
    private static FirebaseAuth auth() {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        // 인증/재설정 메일의 템플릿 언어는 기기 언어와 관계없이 한국어로 맞춘다 (A-4).
        auth.setLanguageCode("ko");
        return auth;
    }
    private static <T> void ok(RepoCallback<T> cb, T value) { MAIN.post(() -> cb.onResult(value)); }
    private static void fail(RepoCallback<?> cb, int res) { MAIN.post(() -> cb.onError(new RepoException(res))); }

    static Exception error(Exception e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause())
            if (cause instanceof RepoException) return (RepoException) cause;
        int res = R.string.err_unknown;
        if (e instanceof FirebaseTooManyRequestsException) res = R.string.account_too_many;
        else if (e instanceof FirebaseNetworkException) res = R.string.account_network_error;
        else if (e instanceof FirebaseAuthWeakPasswordException) res = R.string.account_password_rule;
        else if (e instanceof FirebaseAuthUserCollisionException) res = R.string.err_email_taken;
        else if (e instanceof FirebaseAuthInvalidCredentialsException || e instanceof FirebaseAuthInvalidUserException)
            res = R.string.account_login_wrong;
        else if (e instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
            if (code == FirebaseFirestoreException.Code.UNAVAILABLE || code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED)
                res = R.string.account_network_error;
        }
        return new RepoException(res);
    }

    static void sendPasswordReset(String email, RepoCallback<Void> cb) {
        String value = email == null ? "" : email.trim();
        if (value.isEmpty()) { fail(cb, R.string.account_email_empty); return; }
        if (!Patterns.EMAIL_ADDRESS.matcher(value).matches()) { fail(cb, R.string.account_email_invalid); return; }
        if (!Backend.REAL) { ok(cb, null); return; }
        auth().sendPasswordResetEmail(value).addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> {
                    // 가입 여부를 UI에서 추측할 수 없게 없는 사용자도 같은 성공으로 돌려준다.
                    if (e instanceof FirebaseAuthException && "ERROR_USER_NOT_FOUND".equals(((FirebaseAuthException) e).getErrorCode()))
                        cb.onResult(null);
                    else cb.onError(error(e));
                });
    }

    private static android.content.SharedPreferences signupPrefs() {
        return com.google.firebase.FirebaseApp.getInstance().getApplicationContext()
                .getSharedPreferences("account_signup", android.content.Context.MODE_PRIVATE);
    }

    private static android.content.SharedPreferences deletionPrefs() {
        // 화면의 캐시 정리 표시와 분리해 로그아웃·정리 완료 뒤에도 같은 UID를 되살리지 않는다.
        return com.google.firebase.FirebaseApp.getInstance().getApplicationContext()
                .getSharedPreferences("account_deleted_users", android.content.Context.MODE_PRIVATE);
    }

    static boolean cleanupStarted(String uid) {
        return Backend.REAL && deletionPrefs().getBoolean(uid, false);
    }

    static boolean deletingAccount() { return deleting; }

    static void prepareStartup() {
        // 동의 저장 전에 앱이 종료됐다면 인증 세션만으로 홈에 들어가지 않도록 한다.
        if (!Backend.REAL) return;
        String pending = signupPrefs().getString("email", "");
        FirebaseUser current = auth().getCurrentUser();
        if (!pending.isEmpty() && current != null && pending.equalsIgnoreCase(current.getEmail())) auth().signOut();
    }

    private static void signupFailed(RepoCallback<User> cb, Exception e) {
        auth().signOut();
        cb.onError(error(e));
    }

    private static RepoCallback<User> authResult(RepoCallback<User> callback) {
        authenticating = true;
        return new RepoCallback<User>() {
            @Override public void onResult(User user) { authenticating = false; callback.onResult(user); }
            @Override public void onError(Exception e) { authenticating = false; callback.onError(e); }
        };
    }

    static void signIn(String email, String password, RepoCallback<User> callback) {
        if (authenticating || deleting) { fail(callback, R.string.account_processing); return; }
        RepoCallback<User> cb = authResult(callback);
        if (!Backend.REAL) { repo().signIn(email, password, cb); return; }
        if (email.trim().equalsIgnoreCase(signupPrefs().getString("email", ""))) {
            fail(cb, R.string.account_signup_resume); return;
        }
        // 기존 RealBackend.authError는 요청 과다 정보를 버리므로 계정 화면의 인증은 여기서 구분한다.
        auth().signInWithEmailAndPassword(email.trim(), password).addOnSuccessListener(result -> {
            FirebaseUser fu = result.getUser();
            db().collection("users").document(fu.getUid()).get(Source.SERVER).addOnSuccessListener(doc -> {
                User user = doc.toObject(User.class);
                if (user == null) {
                    // 탈퇴의 마지막 Auth 삭제만 실패한 경우에는 users 문서를 다시 만들지 않는다.
                    user = new User();
                    user.email = fu.getEmail();
                    user.name = "";
                }
                user.uid = fu.getUid();
                if (user.teamIds == null) user.teamIds = new ArrayList<>();
                repo().users.put(user.uid, user);
                cb.onResult(user);
            }).addOnFailureListener(e -> cb.onError(error(e)));
        }).addOnFailureListener(e -> cb.onError(error(e)));
    }

    static void signUp(String name, String email, String password, String version, RepoCallback<User> callback) {
        if (authenticating || deleting) { fail(callback, R.string.account_processing); return; }
        RepoCallback<User> cb = authResult(callback);
        if (!AccountPolicy.validNewPassword(password)) { fail(cb, R.string.account_password_rule); return; }
        if (version == null || version.trim().isEmpty() || version.length() > 40) { fail(cb, R.string.account_consent_needed); return; }
        String key = email.trim().toLowerCase(Locale.ROOT);
        boolean resume = Backend.REAL && key.equals(signupPrefs().getString("email", ""));
        if (Backend.REAL && !signupPrefs().edit().putString("email", key).commit()) {
            fail(cb, R.string.err_unknown); return;
        }
        // Auth 생성 뒤 동의 기록 쓰기만 실패했다면 같은 계정을 재인증하고 이어서 저장한다.
        if (Backend.REAL) {
            FirebaseUser current = auth().getCurrentUser();
            if (current != null && key.equalsIgnoreCase(current.getEmail())) {
                current.reauthenticate(EmailAuthProvider.getCredential(key, password))
                        .addOnSuccessListener(v -> completeSignup(current.getUid(), name, key, version, cb))
                        .addOnFailureListener(e -> signupFailed(cb, e));
                return;
            }
        }
        repo().signUp(name, key, password, new RepoCallback<User>() {
            @Override public void onResult(User user) {
                if (!Backend.REAL) {
                    user.agreedAt = Timestamp.now(); user.termsVersion = version; user.over14 = true;
                    ok(cb, user);
                } else completeSignup(user.uid, name, key, version, cb);
            }
            @Override public void onError(Exception e) {
                // RealBackend.signUp의 최초 users 쓰기가 실패해도 Auth 계정을 중복 생성하지 않는다.
                FirebaseUser current = Backend.REAL ? auth().getCurrentUser() : null;
                if (current != null && key.equalsIgnoreCase(current.getEmail()))
                    completeSignup(current.getUid(), name, key, version, cb);
                else if (Backend.REAL && resume && e instanceof RepoException
                        && ((RepoException) e).messageRes == R.string.err_email_taken) {
                    // 지난 가입의 응답이 끊겨도 비밀번호를 다시 검증한 본인만 같은 계정을 이어 쓴다.
                    auth().signInWithEmailAndPassword(key, password)
                            .addOnSuccessListener(r -> completeSignup(r.getUser().getUid(), name, key, version, cb))
                            .addOnFailureListener(x -> signupFailed(cb, x));
                } else {
                    if (Backend.REAL) {
                        if (e instanceof RepoException && ((RepoException) e).messageRes == R.string.err_email_taken)
                            signupPrefs().edit().clear().commit();
                        auth().signOut();
                    }
                    cb.onError(e);
                }
            }
        });
    }

    private static void completeSignup(String uid, String name, String email, String version, RepoCallback<User> cb) {
        if (cleanupStarted(uid)) {
            // 가입 재개 표시는 지워야 로그인해서 남은 Auth 삭제를 다시 시도할 수 있다.
            boolean cleared = signupPrefs().edit().clear().commit();
            signupFailed(cb, new RepoException(cleared ? R.string.account_delete_retry : R.string.account_delete_local_retry));
            return;
        }
        DocumentReference ref = db().collection("users").document(uid);
        ref.get(Source.SERVER).addOnSuccessListener(doc -> {
            User user = doc.toObject(User.class);
            Map<String, Object> fields = new HashMap<>();
            if (user == null) {
                user = new User(); user.uid = uid; user.name = name.trim(); user.email = email;
                user.teamIds = new ArrayList<>(); user.createdAt = Timestamp.now();
                user.color = FirestoreRepo.avatarColor(0);
                fields.put("uid", uid); fields.put("name", user.name); fields.put("email", email);
                fields.put("teamIds", user.teamIds); fields.put("createdAt", user.createdAt); fields.put("color", user.color);
            }
            if (user.agreedAt == null) {
                user.agreedAt = Timestamp.now(); user.termsVersion = version; user.over14 = true;
                fields.put("agreedAt", FieldValue.serverTimestamp());
                fields.put("termsVersion", version); fields.put("over14", true);
            }
            final User saved = user;
            ref.set(fields, SetOptions.merge()).addOnSuccessListener(v -> {
                if (!signupPrefs().edit().clear().commit()) { signupFailed(cb, new RepoException(R.string.err_unknown)); return; }
                saved.uid = uid;
                repo().users.put(uid, saved);
                // 메일 발송 실패는 가입을 취소하지 않는다. 마이페이지에서 재전송할 수 있다.
                resendEmailVerification(new RepoCallback<Void>() {
                    @Override public void onResult(Void ignored) { cb.onResult(saved); }
                    @Override public void onError(Exception e) { cb.onResult(saved); }
                });
            }).addOnFailureListener(e -> signupFailed(cb, e));
        }).addOnFailureListener(e -> signupFailed(cb, e));
    }

    static boolean isEmailVerified() {
        if (!Backend.REAL) return false;
        FirebaseUser user = auth().getCurrentUser();
        return user != null && user.isEmailVerified();
    }

    static void refreshEmailVerification(RepoCallback<Boolean> cb) {
        if (!Backend.REAL) { ok(cb, false); return; }
        FirebaseUser user = auth().getCurrentUser();
        if (user == null) { fail(cb, R.string.err_need_login); return; }
        user.reload().addOnSuccessListener(v -> cb.onResult(isEmailVerified())).addOnFailureListener(e -> cb.onError(error(e)));
    }

    static void resendEmailVerification(RepoCallback<Void> cb) {
        String uid = repo().currentUid();
        if (uid.isEmpty()) { fail(cb, R.string.err_need_login); return; }
        long now = android.os.SystemClock.elapsedRealtime();
        if (uid.equals(verificationUid) && now < nextVerificationAt) { fail(cb, R.string.account_too_many); return; }
        verificationUid = uid; nextVerificationAt = now + 60_000;
        if (!Backend.REAL) { ok(cb, null); return; }
        FirebaseUser user = auth().getCurrentUser();
        if (user == null) { fail(cb, R.string.err_need_login); return; }
        user.sendEmailVerification().addOnSuccessListener(v -> cb.onResult(null)).addOnFailureListener(e -> cb.onError(error(e)));
    }

    static void clearLocalCache(RepoCallback<Void> cb) {
        if (!repo().currentUid().isEmpty()) { fail(cb, R.string.account_delete_busy); return; }
        if (!Backend.REAL) { ok(cb, null); return; }
        cleanupCallbacks.add(cb);
        if (cleanupCallbacks.size() > 1) return;
        // 이전 화면을 종료한 로그인 화면에서만 호출한다. 켜진 Firestore는 디스크 캐시를 지울 수 없다.
        if (clearingCache == null) clearingCache = db();
        FirebaseFirestore old = clearingCache;
        old.terminate().addOnSuccessListener(v -> old.clearPersistence().addOnSuccessListener(x -> {
            clearingCache = null; finishCleanup(null);
        }).addOnFailureListener(AccountOps::finishCleanup)).addOnFailureListener(AccountOps::finishCleanup);
    }

    private static void finishCleanup(Exception error) {
        List<RepoCallback<Void>> callbacks = new ArrayList<>(cleanupCallbacks);
        cleanupCallbacks.clear();
        for (RepoCallback<Void> callback : callbacks) {
            if (error == null) callback.onResult(null);
            else callback.onError(error(error));
        }
    }

    static void changePassword(String now, String next, RepoCallback<Void> cb) {
        if (!AccountPolicy.validNewPassword(next)) { fail(cb, R.string.account_password_rule); return; }
        reauthenticate(now, new RepoCallback<Void>() {
            @Override public void onResult(Void v) {
                if (!Backend.REAL) { repo().passwords.put(repo().currentEmail(), next); ok(cb, null); return; }
                auth().getCurrentUser().updatePassword(next).addOnSuccessListener(x -> cb.onResult(null))
                        .addOnFailureListener(e -> cb.onError(error(e)));
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    private static void reauthenticate(String password, RepoCallback<Void> cb) {
        if (password == null || password.isEmpty()) { fail(cb, R.string.account_password_wrong); return; }
        if (!Backend.REAL) {
            if (repo().currentUid().isEmpty()) { fail(cb, R.string.err_need_login); return; }
            if (!password.equals(repo().passwords.get(repo().currentEmail()))) { fail(cb, R.string.account_password_wrong); return; }
            ok(cb, null); return;
        }
        FirebaseUser user = auth().getCurrentUser();
        if (user == null || user.getEmail() == null) { fail(cb, R.string.err_need_login); return; }
        user.reauthenticate(EmailAuthProvider.getCredential(user.getEmail(), password)).addOnSuccessListener(v -> cb.onResult(null))
                .addOnFailureListener(e -> {
                    if (e instanceof FirebaseAuthInvalidCredentialsException) fail(cb, R.string.account_password_wrong);
                    else cb.onError(error(e));
                });
    }

    private static final class Membership {
        String id, name, memberName;
        boolean solo, leader, missing;
    }

    private static void memberships(RepoCallback<List<Membership>> cb) {
        String uid = repo().currentUid();
        if (uid.isEmpty()) { fail(cb, R.string.err_need_login); return; }
        if (!Backend.REAL) {
            List<Membership> result = new ArrayList<>();
            User user = repo().users.get(uid);
            if (user != null && user.teamIds != null) for (String id : new ArrayList<>(user.teamIds)) {
                FirestoreRepo.TeamBox box = repo().teams.get(id);
                Membership m = new Membership(); m.id = id; m.missing = box == null;
                if (box != null) {
                    if (!box.members.containsKey(uid) || box.team.memberCount != box.members.size()) {
                        fail(cb, R.string.account_delete_check_changed); return;
                    }
                    m.memberName = box.members.containsKey(uid) ? box.members.get(uid).name : null;
                    m.name = box.team.name; m.leader = uid.equals(box.team.leaderUid);
                    m.solo = box.members.size() == 1 && box.members.containsKey(uid);
                }
                result.add(m);
            }
            ok(cb, result); return;
        }
        DocumentReference me = db().collection("users").document(uid);
        // 연속 탈퇴 처리마다 서버의 소속 목록을 다시 확인한다.
        db().runTransaction(tx -> tx.get(me)).addOnSuccessListener(doc -> {
            User user = doc.toObject(User.class);
            List<String> ids = user == null || user.teamIds == null ? new ArrayList<>() : new ArrayList<>(user.teamIds);
            readMemberships(uid, ids, 0, new ArrayList<>(), cb);
        }).addOnFailureListener(e -> cb.onError(error(e)));
    }

    private static void readMemberships(String uid, List<String> ids, int index, List<Membership> result,
                                        RepoCallback<List<Membership>> cb) {
        if (index == ids.size()) { cb.onResult(result); return; }
        String id = ids.get(index);
        DocumentReference ref = db().collection("teams").document(id);
        ref.get(Source.SERVER).addOnSuccessListener(doc -> {
            Membership m = new Membership(); m.id = id; m.missing = !doc.exists();
            if (m.missing) { result.add(m); readMemberships(uid, ids, index + 1, result, cb); return; }
            m.name = doc.getString("name"); m.leader = uid.equals(doc.getString("leaderUid"));
            ref.collection("members").get(Source.SERVER).addOnSuccessListener(members -> {
                boolean containsSelf = false;
                for (DocumentSnapshot member : members.getDocuments()) {
                    if (uid.equals(member.getId())) { containsSelf = true; m.memberName = member.getString("name"); }
                }
                // 소속 목록만 남은 비정상 데이터에서 인원을 다시 감소시키지 않는다.
                Long count = doc.getLong("memberCount");
                if (!containsSelf || count == null || count != members.size()) { fail(cb, R.string.account_delete_check_changed); return; }
                m.solo = members.size() == 1 && uid.equals(members.getDocuments().get(0).getId());
                result.add(m);
                // 기존 leaveTeam이 참조하는 거울도 서버에서 읽은 팀장으로 맞춘다.
                Team team = doc.toObject(Team.class);
                if (team != null) { team.teamId = id; repo().mirrorNewTeam(team); }
                readMemberships(uid, ids, index + 1, result, cb);
            }).addOnFailureListener(e -> cb.onError(error(e)));
        }).addOnFailureListener(e -> cb.onError(error(e)));
    }

    static void loadAccountDeleteCheck(RepoCallback<AccountDeleteCheck> cb) {
        memberships(new RepoCallback<List<Membership>>() {
            @Override public void onResult(List<Membership> all) {
                AccountDeleteCheck check = new AccountDeleteCheck();
                for (Membership m : all) {
                    if (m.missing) continue;
                    if (m.leader && !m.solo) check.transferProjectNames.add(m.name == null ? "" : m.name);
                    if (m.solo) check.soloProjectNames.add(m.name == null ? "" : m.name);
                }
                cb.onResult(check);
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    static void deleteAccount(String password, RepoCallback<Void> cb) {
        if (deleting || authenticating) { fail(cb, R.string.account_delete_busy); return; }
        deleting = true;
        RepoCallback<Void> done = new RepoCallback<Void>() {
            @Override public void onResult(Void v) { deleting = false; cb.onResult(null); }
            @Override public void onError(Exception e) { deleting = false; cb.onError(error(e)); }
        };
        // 삭제 대상 조회보다도 재인증이 먼저다. 비밀번호가 틀리면 어떤 데이터도 지우지 않는다 (D-13).
        reauthenticate(password, new RepoCallback<Void>() {
            @Override public void onResult(Void v) { deleteNextTeam(repo().currentUid(), done); }
            @Override public void onError(Exception e) { done.onError(e); }
        });
    }

    private static void deleteNextTeam(String uid, RepoCallback<Void> cb) {
        if (!uid.equals(repo().currentUid())) { fail(cb, R.string.err_need_login); return; }
        // 매 단계마다 최신 전체 참여 목록을 다시 읽어 다른 기기의 팀장 변경도 확인한다.
        memberships(new RepoCallback<List<Membership>>() {
            @Override public void onResult(List<Membership> all) {
                for (Membership m : all) if (m.leader && !m.solo) {
                    fail(cb, R.string.account_delete_check_changed); return;
                }
                // 재인증·팀장 확인을 통과한 뒤, 첫 파괴적 쓰기보다 먼저 재시도 근거를 기기에 남긴다.
                if (Backend.REAL && !deletionPrefs().edit().putBoolean(uid, true).commit()) {
                    fail(cb, R.string.account_delete_local_retry); return;
                }
                if (all.isEmpty()) { deleteProfileAndUser(uid, cb); return; }
                Membership m = all.get(0);
                RepoCallback<Void> next = new RepoCallback<Void>() {
                    @Override public void onResult(Void v) { deleteNextTeam(uid, cb); }
                    @Override public void onError(Exception e) { cb.onError(e); }
                };
                if (!Backend.REAL) {
                    if (m.missing) { repo().users.get(uid).teamIds.remove(m.id); ok(next, null); }
                    else if (m.solo) {
                        deleteSoloTeam(m, uid, next);
                    } else {
                        for (com.kookmin.happyproject.model.Notice notice : repo().teams.get(m.id).notices.values()) {
                            if ("팀장확정".equals(notice.type) && !"team".equals(notice.audience)) continue;
                            String fixed = anonymizedBody(notice.body, notice.type, uid.equals(notice.senderUid), m.memberName);
                            if (fixed != null) notice.body = fixed;
                        }
                        repo().leaveTeam(m.id, next);
                    }
                    return;
                }
                DocumentReference team = db().collection("teams").document(m.id);
                if (m.missing) {
                    // 팀이 없으면 노트 권한도 없다. 서버에서 확인한 소속 ID만 정리한다.
                    db().collection("users").document(uid).update("teamIds", FieldValue.arrayRemove(m.id))
                            .addOnSuccessListener(x -> next.onResult(null))
                            .addOnFailureListener(e -> cb.onError(error(e)));
                } else if (m.solo) {
                    deleteSoloTeam(m, uid, next);
                } else {
                    // 노트·색인·소속·인원은 leaveTeam의 한 트랜잭션이 정리한다.
                    anonymizeNotices(team, uid, m.memberName, new RepoCallback<Void>() {
                        @Override public void onResult(Void ignored) { repo().leaveTeam(m.id, next); }
                        @Override public void onError(Exception e) { cb.onError(e); }
                    });
                }
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    private static void deleteSoloTeam(Membership membership, String uid, RepoCallback<Void> cb) {
        if (!membership.leader) {
            // 공석 맡기는 기존 leaderTransition 묶음으로 끝내고, 삭제 표시는 별도 트랜잭션으로 쓴다.
            repo().setLeader(membership.id, uid, new RepoCallback<Void>() {
                @Override public void onResult(Void ignored) {
                    membership.leader = true;
                    deleteSoloTeam(membership, uid, cb);
                }
                @Override public void onError(Exception e) { cb.onError(e); }
            });
            return;
        }
        if (!Backend.REAL) {
            FirestoreRepo.TeamBox box = repo().teams.get(membership.id);
            if (box == null || box.team.memberCount != 1 || box.members.size() != 1
                    || !box.members.containsKey(uid) || !uid.equals(box.team.leaderUid)) {
                fail(cb, R.string.account_delete_check_changed); return;
            }
            box.team.deleting = true;
            repo().deleteTeam(membership.id, cb);
            return;
        }
        DocumentReference team = db().collection("teams").document(membership.id);
        // 참여도 같은 팀 문서의 인원을 쓰므로 엇갈리면 트랜잭션이 다시 읽어 1인 여부를 재검사한다.
        db().runTransaction(tx -> {
            DocumentSnapshot current = tx.get(team);
            DocumentSnapshot self = tx.get(team.collection("members").document(uid));
            Long count = current.getLong("memberCount");
            if (!current.exists() || !self.exists() || count == null || count != 1 || !uid.equals(current.getString("leaderUid")))
                throw new FirebaseFirestoreException("account state changed", FirebaseFirestoreException.Code.ABORTED,
                        new RepoException(R.string.account_delete_check_changed));
            tx.update(team, "deleting", true);
            return null;
        }).addOnSuccessListener(v -> repo().deleteTeam(membership.id, cb)).addOnFailureListener(e -> cb.onError(error(e)));
    }

    // 사용자 작성 대화는 보존하고, 앱이 자동으로 넣은 발신자 이름만 제거한다.
    static String anonymizedBody(String body, String type, boolean mine, String name) {
        if (body == null || body.startsWith("__account_deleted__")) return null;
        boolean known = "수정요청".equals(type) || "지연요청".equals(type) || "문서등록".equals(type);
        if (known && mine) {
            int end = body.indexOf("님이 ");
            return end > 0 ? "__account_deleted__" + body.substring(end) : null;
        }
        if ("팀장확정".equals(type) && name != null && !name.isEmpty()
                && body.equals(name + "님이 팀장이 되었어요"))
            return "__account_deleted__" + body.substring(name.length());
        return null;
    }

    private static void anonymizeNotices(DocumentReference team, String uid, String name, RepoCallback<Void> cb) {
        // 팀장 확정은 확정한 사람이 senderUid여서 이름도 따로 비교한다.
        com.google.android.gms.tasks.Task<com.google.firebase.firestore.QuerySnapshot> own =
                team.collection("notices").whereEqualTo("senderUid", uid).get(Source.SERVER);
        com.google.android.gms.tasks.Task<com.google.firebase.firestore.QuerySnapshot> leaders =
                team.collection("notices").whereEqualTo("audience", "team").whereEqualTo("type", "팀장확정").get(Source.SERVER);
        com.google.android.gms.tasks.Tasks.whenAllSuccess(own, leaders).addOnSuccessListener(results -> {
            Map<DocumentReference, String> changes = new java.util.LinkedHashMap<>();
            for (Object result : results) for (DocumentSnapshot doc : ((com.google.firebase.firestore.QuerySnapshot) result).getDocuments()) {
                if ("팀장확정".equals(doc.getString("type")) && !"team".equals(doc.getString("audience"))) continue;
                String body = anonymizedBody(doc.getString("body"), doc.getString("type"), uid.equals(doc.getString("senderUid")), name);
                if (body != null) changes.put(doc.getReference(), body);
            }
            anonymizeChunk(new ArrayList<>(changes.entrySet()), 0, cb);
        }).addOnFailureListener(e -> cb.onError(error(e)));
    }

    private static void anonymizeChunk(List<Map.Entry<DocumentReference, String>> changes, int from, RepoCallback<Void> cb) {
        if (from >= changes.size()) { cb.onResult(null); return; }
        int to = Math.min(changes.size(), from + 400);
        com.google.firebase.firestore.WriteBatch batch = db().batch();
        for (int i = from; i < to; i++) batch.update(changes.get(i).getKey(), "body", changes.get(i).getValue());
        batch.commit().addOnSuccessListener(v -> anonymizeChunk(changes, to, cb)).addOnFailureListener(e -> cb.onError(error(e)));
    }

    private static void deleteProfileAndUser(String uid, RepoCallback<Void> cb) {
        if (!Backend.REAL) {
            User current = repo().users.get(uid);
            if (current != null && current.teamIds != null && !current.teamIds.isEmpty()) {
                fail(cb, R.string.account_delete_check_changed); return;
            }
            String email = repo().currentEmail();
            repo().photos.remove(uid); repo().passwords.remove(email); repo().users.remove(uid);
            repo().signOut(); ok(cb, null); return;
        }
        FirebaseUser user = auth().getCurrentUser();
        if (user == null || !uid.equals(user.getUid())) { fail(cb, R.string.err_need_login); return; }
        db().collection("profilePhotos").document(uid).delete().addOnSuccessListener(v -> {
            // 마지막 users 삭제는 최신 teamIds가 빈 경우에만 허용한다. 동시에 가입한 팀을 버리지 않는다.
            DocumentReference ref = db().collection("users").document(uid);
            db().runTransaction(tx -> {
                DocumentSnapshot current = tx.get(ref);
                Object ids = current.get("teamIds");
                if (ids instanceof List && !((List<?>) ids).isEmpty()) throw new FirebaseFirestoreException("account state changed", FirebaseFirestoreException.Code.ABORTED,
                                    new RepoException(R.string.account_delete_check_changed));
                tx.delete(ref);
                return null;
            }).addOnSuccessListener(x -> user.delete().addOnSuccessListener(y -> {
                repo().users.remove(uid); repo().photos.remove(uid); repo().signOut(); cb.onResult(null);
            }).addOnFailureListener(e -> cb.onError(error(e)))).addOnFailureListener(e -> cb.onError(error(e)));
        }).addOnFailureListener(e -> cb.onError(error(e)));
    }
}
