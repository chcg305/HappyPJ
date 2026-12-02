package com.kookmin.happyproject.data;

import android.os.Handler;
import android.os.Looper;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;
import com.kookmin.happyproject.model.Team;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * 프로젝트별 "오늘 서버 사용량" 추정치.  담당 : 백엔드(박재현)
 *
 * Firebase 는 남은 무료 사용량을 앱에 알려 주지 않는다. 그래서 앱이 자주 쓰는 곳(실시간 구독 · 큰 목록 읽기 · 자주 하는 쓰기)만
 * 세어 팀원 휴대폰마다 모았다가 teams/{팀}/usage/{태평양 날짜} 한 문서에 더한다. 이 값을 프로젝트 하루 몫
 * (한 사람 몫 × 인원, Limits.projectDailyOps)과 견주어 홈 카드 · 탭 머리 배터리를 그리고 쓰기를 막는다.
 * - 정확한 값이 아니다. 세지 않는 읽기 · 쓰기가 있고, 보안 규칙이 권한을 보려고 읽는 문서는 요청마다 RULE_READS 로 어림한다.
 * - 올리는 것 자체가 쓰기라 한도를 깎는다. 그래서 FLUSH_OPS 회가 쌓이거나 FLUSH_MS 가 지났을 때만 한 번에 올린다.
 * - 날짜는 한도가 다시 채워지는 미국 태평양 시간으로 끊는다 (QuotaReset 과 같은 기준).
 */
public final class Usage {

    private Usage() {}

    /** 보안 규칙이 요청 하나마다 확인용으로 읽는 문서 수 (팀 안 읽기 = 멤버 · 팀 문서 2개, firebase/README 비용 절) */
    static final int RULE_READS = 2;
    /** 세지 못하는 읽기 · 쓰기가 있어 센 값에 25% 를 더해 본다. 센 값이 하루 몫의 80% 면 100% 로 보고 쓰기를 막는다 */
    private static final int SAFETY_PERCENT = 125;
    private static final int FLUSH_OPS = 40;
    private static final long FLUSH_MS = 3 * 60 * 1000L;
    /** 서버 값을 다시 읽는 간격. 카드를 다시 그릴 때마다 읽으면 그 자체로 사용량이 는다 */
    private static final long REMOTE_TTL_MS = 5 * 60 * 1000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<String, Integer> pending = new HashMap<>();     // 아직 서버에 안 올린 몫
    private static final Map<String, Integer> sent = new HashMap<>();        // 이 기기가 오늘 올린 몫 (서버 값이 낡았을 때 보정)
    private static final Map<String, Integer> remote = new HashMap<>();      // 마지막에 읽은 팀 전체 값
    private static final Map<String, Long> remoteAt = new HashMap<>();
    private static final Map<String, Long> lastFlush = new HashMap<>();
    private static String day = today();
    /** 아직 안 올린 몫은 휴대폰에도 적어 둔다. 메모리에만 두면 앱을 껐다 켤 때 사라져 제한이 풀린다 (12/02 확인) */
    private static boolean restored;

    private static android.content.SharedPreferences prefs() {
        return com.google.firebase.FirebaseApp.getInstance().getApplicationContext()
                .getSharedPreferences("usage_pending", android.content.Context.MODE_PRIVATE);
    }

    private static synchronized void restore() {
        if (restored || !Backend.REAL) return;
        restored = true;
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            String[] key = e.getKey().split("\\|", 2);   // 날짜|팀
            if (key.length == 2 && key[0].equals(day) && e.getValue() instanceof Integer) pending.put(key[1], (Integer) e.getValue());
        }
    }

    private static void save(String teamId) {
        if (!Backend.REAL) return;
        Integer n = pending.get(teamId);
        android.content.SharedPreferences.Editor ed = prefs().edit();
        if (n == null) ed.remove(day + "|" + teamId); else ed.putInt(day + "|" + teamId, n);
        ed.apply();
    }

    static String today() {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("America/Los_Angeles"));
        return f.format(new Date());
    }

    /** 날짜가 바뀌면(한도 초기화) 쌓인 값을 비운다. 어제 몫은 어제 문서로 이미 올렸거나 버려도 되는 추정치다 */
    private static synchronized void rollDay() {
        String now = today();
        if (now.equals(day)) { restore(); return; }
        day = now;
        restored = true;
        if (Backend.REAL) prefs().edit().clear().apply();
        pending.clear(); sent.clear(); remote.clear(); remoteAt.clear(); lastFlush.clear();
    }

    // ───────────────────────── 세기 ─────────────────────────

    /** 문서 n 개를 읽은 요청 한 번 */
    static void read(String teamId, int docs) { add(teamId, Math.max(1, docs) + RULE_READS); }

    /** 쓰기 요청 한 번 (보안 규칙의 확인용 읽기를 함께 어림한다) */
    static void write(String teamId) { add(teamId, 1 + RULE_READS); }

    /** 실시간 구독이 서버에서 받은 변경만 센다. 캐시에서 다시 그린 것은 요금이 없다 */
    static void snap(String teamId, QuerySnapshot s) {
        if (s == null || s.getMetadata().isFromCache()) return;
        add(teamId, Math.max(1, s.getDocumentChanges().size()));
    }

    static void snap(String teamId, DocumentSnapshot d) {
        if (d == null || d.getMetadata().isFromCache()) return;
        add(teamId, 1);
    }

    /** 목록을 돌려주는 콜백에 끼워 받은 개수를 센다 */
    static <T> RepoCallback<List<T>> counting(String teamId, RepoCallback<List<T>> cb) {
        return new RepoCallback<List<T>>() {
            @Override public void onResult(List<T> v) { read(teamId, v == null ? 0 : v.size()); cb.onResult(v); }
            @Override public void onError(Exception e) { cb.onError(e); }
        };
    }

    private static synchronized void add(String teamId, int n) {
        if (teamId == null || teamId.isEmpty() || n <= 0) return;
        rollDay();
        int now = pending.containsKey(teamId) ? pending.get(teamId) + n : n;
        pending.put(teamId, now);
        save(teamId);
        long last = lastFlush.containsKey(teamId) ? lastFlush.get(teamId) : 0L;
        if (now >= FLUSH_OPS || System.currentTimeMillis() - last >= FLUSH_MS) flush(teamId);
    }

    /** 쌓인 몫을 increment 한 번으로 올린다. 실패하면 다시 쌓아 두고 다음에 올린다 */
    private static synchronized void flush(String teamId) {
        Integer n = pending.remove(teamId);
        save(teamId);
        lastFlush.put(teamId, System.currentTimeMillis());
        if (n == null || n <= 0) return;
        if (!Backend.REAL) { sent.put(teamId, sentOf(teamId) + n); return; }   // 데모는 이 기기 안에서만 센다
        String flushDay = day;
        Map<String, Object> inc = Collections.singletonMap("ops", (Object) FieldValue.increment(n));
        FirebaseFirestore.getInstance().collection("teams").document(RealBackend.docId(teamId))
                .collection("usage").document(flushDay).set(inc, SetOptions.merge())
                .addOnSuccessListener(v -> { synchronized (Usage.class) { if (flushDay.equals(day)) sent.put(teamId, sentOf(teamId) + n); } })
                .addOnFailureListener(e -> { synchronized (Usage.class) {
                    if (flushDay.equals(day)) { pending.put(teamId, (pending.containsKey(teamId) ? pending.get(teamId) : 0) + n); save(teamId); }
                } });
    }

    private static int sentOf(String teamId) { return sent.containsKey(teamId) ? sent.get(teamId) : 0; }

    // ───────────────────────── 읽기 ─────────────────────────

    /** 오늘 이 팀의 추정 사용량(회). 서버 값은 REMOTE_TTL_MS 동안 다시 읽지 않는다 */
    static void load(String teamId, RepoCallback<Integer> cb) {
        rollDay();
        long at;
        synchronized (Usage.class) { at = remoteAt.containsKey(teamId) ? remoteAt.get(teamId) : 0L; }
        if (!Backend.REAL || System.currentTimeMillis() - at < REMOTE_TTL_MS) {
            MAIN.post(() -> cb.onResult(judged(teamId)));
            return;
        }
        String loadDay = day;
        FirebaseFirestore.getInstance().collection("teams").document(RealBackend.docId(teamId))
                .collection("usage").document(loadDay).get()
                .addOnSuccessListener(doc -> {
                    Long ops = doc.getLong("ops");
                    synchronized (Usage.class) {
                        if (loadDay.equals(day)) {
                            remote.put(teamId, ops == null ? 0 : (int) Math.min(Integer.MAX_VALUE, ops));
                            remoteAt.put(teamId, System.currentTimeMillis());
                            sent.put(teamId, 0);   // 방금 읽은 값에 이 기기가 올린 몫이 들어 있다
                        }
                    }
                    read(teamId, 1);
                    cb.onResult(judged(teamId));
                })
                .addOnFailureListener(e -> {
                    // 못 읽으면(규칙 미게시 · 오프라인) 아는 만큼만 보인다. 실패도 잠시 기억해 판정 때마다 다시 읽지 않게 한다
                    synchronized (Usage.class) { remoteAt.put(teamId, System.currentTimeMillis()); }
                    cb.onResult(judged(teamId));
                });
    }

    /** 보수적으로 어림한 사용량 (센 값 + 25%). 화면의 퍼센트와 제한 판정이 이 값을 같이 쓴다 */
    private static int judged(String teamId) { return (int) Math.min(Integer.MAX_VALUE, (long) current(teamId) * SAFETY_PERCENT / 100); }

    /**
     * 이 프로젝트의 하루 몫(회) = 한 사람 몫 × 인원. 인원은 기기에 읽어 둔 팀 정보로 센다(탭을 열면 MainActivity 가 팀을 구독해 둔다).
     * 아직 못 읽었으면 한 사람 몫으로 보아 작게 잡는다. 크게 잡아 한도를 넘기는 것보다 일찍 막히는 쪽이 낫다.
     */
    static int budget(String teamId) {
        return Limits.of(null).projectDailyOps(FirestoreRepo.get().memberCountOf(teamId));
    }

    /**
     * 오늘 1인당 사용량(회) = 프로젝트 사용량 ÷ 인원. 화면은 이 값을 한 사람 몫(Limits.teamDailyOps)과 견주어 % 를 그리므로
     * 결과가 프로젝트 사용량 ÷ 프로젝트 하루 몫과 같아진다. 화면 코드(MainActivity · 홈 카드)를 고치지 않고 인원 기준으로 바꾸려고
     * 넘기는 값의 뜻을 바꿨다 (12/2).
     */
    static void loadPerPerson(String teamId, RepoCallback<Integer> cb) {
        load(teamId, new RepoCallback<Integer>() {
            // 인원은 값이 도착했을 때 다시 본다. 팀 정보가 사용량보다 늦게 읽히는 경우가 있다
            @Override public void onResult(Integer ops) {
                int used = ops == null ? 0 : ops;
                if (FirestoreRepo.get().memberCountOf(teamId) > 0) { cb.onResult(perPerson(teamId, used)); return; }
                // 앱을 켜자마자 탭이 열려 팀 정보가 아직 없으면 한 번 읽고 나눈다. 못 읽으면 한 사람으로 본다
                FirestoreRepo.get().loadTeam(teamId, new RepoCallback<Team>() {
                    @Override public void onResult(Team t) { cb.onResult(perPerson(teamId, used)); }
                    @Override public void onError(Exception e) { cb.onResult(perPerson(teamId, used)); }
                });
            }
            @Override public void onError(Exception e) { cb.onError(e); }
        });
    }

    private static int perPerson(String teamId, int used) {
        return (int) Math.round(used * (double) Limits.of(null).personDailyOps / budget(teamId));
    }

    /**
     * 오늘 몫을 다 썼으면 true — 대화 · 업무 · 제출 칸 · 투표 쓰기를 막는다. 보기는 막지 않는다.
     * 앱 안에서만 막는 것이고 서버 규칙은 막지 않는다. 팀원이 올린 값은 뒤에서 다시 읽어 다음 판정에 반영한다.
     */
    static boolean blocked(String teamId) {
        rollDay();
        load(teamId, new RepoCallback<Integer>() {
            @Override public void onResult(Integer v) { }
            @Override public void onError(Exception e) { }
        });
        return judged(teamId) >= budget(teamId);
    }

    private static synchronized int current(String teamId) {
        int r = remote.containsKey(teamId) ? remote.get(teamId) : 0;
        int p = pending.containsKey(teamId) ? pending.get(teamId) : 0;
        return r + sentOf(teamId) + p;
    }
}
