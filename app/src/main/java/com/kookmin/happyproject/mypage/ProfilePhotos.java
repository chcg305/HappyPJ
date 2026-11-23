package com.kookmin.happyproject.mypage;

import android.os.SystemClock;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.data.RepoCallback;
import com.kookmin.happyproject.ui.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 프로필 사진을 한 곳(profilePhotos/{uid})에서 읽어 앱 곳곳의 아바타에 얹는다.  담당 : 망다흐바야르
 *
 * 사진은 팀마다 따로 두지 않고 사람마다 한 장만 둔다. Ui.bindAvatar(Member) 가 글자 동그라미를 그린 뒤
 * bind(아바타, uid) 를 부르면, 이미 읽은 사진은 바로 얹고 처음 보는 사람은 한 번 읽어 와서 얹는다.
 * 같은 사람을 여러 화면이 동시에 물어도 서버에는 한 번만 묻는다. 읽은 값은 5분 동안 그대로 쓴다.
 *
 * 목록 줄은 다시 쓰이므로(RecyclerView) 아바타에 지금 누구를 그리는지 uid 를 달아 두고,
 * 사진이 늦게 도착했을 때 그 사이 다른 사람 줄로 바뀌었으면 얹지 않는다.
 */
public final class ProfilePhotos {

    private ProfilePhotos() {}

    private static int generation;
    private static final long FRESH_MS = 5 * 60 * 1000L;

    private static final Map<String, String> PHOTOS = new HashMap<>();   // uid → base64 JPEG, 사진이 없으면 ""
    private static final Map<String, Long> LOADED_AT = new HashMap<>();
    private static final Map<String, List<Runnable>> WAITING = new HashMap<>();

    /** 아바타(글자 동그라미가 이미 그려진 TextView)에 그 사람 사진이 있으면 얹는다 */
    public static void bind(TextView avatar, @Nullable String uid) {
        avatar.setTag(R.id.mypage_avatar_uid, uid);
        if (uid == null || uid.isEmpty()) return;
        String known = PHOTOS.get(uid);
        if (known != null) Ui.bindPhoto(avatar, known);
        if (known != null && isFresh(uid)) return;
        load(uid, () -> {
            if (!uid.equals(avatar.getTag(R.id.mypage_avatar_uid))) return;   // 그새 다른 사람 줄이 되었다
            Ui.bindPhoto(avatar, PHOTOS.get(uid));
        });
    }

    /** 내가 방금 저장한 사진. 서버를 다시 읽지 않고 바로 쓴다 */
    static void put(String uid, @Nullable String photo) {
        PHOTOS.put(uid, photo == null ? "" : photo);
        LOADED_AT.put(uid, SystemClock.elapsedRealtime());
    }

    @Nullable
    static String cached(String uid) {
        String p = PHOTOS.get(uid);
        return p == null || p.isEmpty() ? null : p;
    }

    /** 당겨서 새로 고칠 때 — 다음에 그릴 때 모두 다시 읽는다 */
    public static void expireAll() {
        LOADED_AT.clear();
    }

    public static void clearAccountCache() {
        generation++;
        PHOTOS.clear(); LOADED_AT.clear(); WAITING.clear();
    }

    private static boolean isFresh(String uid) {
        Long at = LOADED_AT.get(uid);
        return at != null && SystemClock.elapsedRealtime() - at < FRESH_MS;
    }

    /** 한 사람의 사진을 읽는다. 이미 읽는 중이면 끝날 때 함께 알린다 */
    static void load(String uid, Runnable after) {
        List<Runnable> queue = WAITING.get(uid);
        if (queue != null) { queue.add(after); return; }
        queue = new ArrayList<>();
        queue.add(after);
        WAITING.put(uid, queue);
        final int gen = generation;
        FirestoreRepo.get().loadPhoto(uid, new RepoCallback<String>() {
            @Override public void onResult(String photo) {
                if (gen != generation) return;
                put(uid, photo);
                finish(uid);
            }

            @Override public void onError(Exception e) {
                if (gen != generation) return;
                // 못 읽었으면 글자 동그라미를 그대로 둔다. 다음 그릴 때 다시 묻는다
                finish(uid);
            }
        });
    }

    private static void finish(String uid) {
        List<Runnable> queue = WAITING.remove(uid);
        if (queue != null) for (Runnable r : queue) r.run();
    }
}
