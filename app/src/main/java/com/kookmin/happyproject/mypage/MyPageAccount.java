package com.kookmin.happyproject.mypage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import androidx.annotation.Nullable;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserInfo;
import com.kookmin.happyproject.R;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.function.Consumer;

/**
 * 마이페이지의 계정 일 — 프로필 사진 저장과 비밀번호 바꾸기.  담당 : 망다흐바야르
 *
 * 프로필 사진: Firebase Storage 가 없어서(build.gradle 은 공용 파일) 96px JPEG 를 base64 로 바꿔
 *   profilePhotos/{uid} 한 문서에 둔다(FirestoreRepo.updateMyPhoto). 앱 곳곳의 아바타는 ProfilePhotos 가 읽어 그린다.
 *   마이페이지 큰 아바타용으로 320px 사본을 이 휴대폰(filesDir/mypage/photo_〈uid〉.jpg)에도 둔다.
 * 비밀번호: data/ 를 고치지 않으려고 FirebaseAuth 를 여기서 바로 부른다. 지금 비밀번호로 다시 확인(재인증)한 뒤 바꾼다.
 *   데모(가짜 저장소)에서는 FirebaseAuth 에 로그인한 사람이 없으므로 바꾸지 않는다.
 */
final class MyPageAccount {

    private MyPageAccount() {}

    static final int PHOTO_PX = 320;
    static final int SHARED_PX = 96;   // 팀원 문서에 올리는 크기. base64 로 4~6KB
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // ───────────────────────── 프로필 사진 ─────────────────────────

    static File photoFile(Context c, String uid) {
        return new File(new File(c.getFilesDir(), "mypage"), "photo_" + uid + ".jpg");
    }

    @Nullable
    static Bitmap loadPhoto(Context c, String uid) {
        File f = photoFile(c, uid);
        return f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
    }

    static void removePhoto(Context c, String uid) {
        //noinspection ResultOfMethodCallIgnored
        photoFile(c, uid).delete();
    }

    /** 고른 사진을 가운데 정사각형으로 잘라 저장한다. 큰 사진은 디코딩이 느려 따로 돌리고 결과는 화면 스레드로 보낸다 */
    static void savePhoto(Context c, String uid, Uri uri, Consumer<Bitmap> done) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            Bitmap out = null;
            try {
                Bitmap src = decode(app, uri);
                if (src != null) {
                    out = squareCrop(src, PHOTO_PX);
                    File f = photoFile(app, uid);
                    //noinspection ResultOfMethodCallIgnored
                    f.getParentFile().mkdirs();
                    try (FileOutputStream os = new FileOutputStream(f)) {
                        out.compress(Bitmap.CompressFormat.JPEG, 90, os);
                    }
                }
            } catch (Exception e) {
                out = null;
            }
            Bitmap result = out;
            MAIN.post(() -> done.accept(result));
        }).start();
    }

    /** 팀원 문서에 올릴 작은 사진 */
    static String encodeShared(Bitmap src) {
        Bitmap small = Bitmap.createScaledBitmap(src, SHARED_PX, SHARED_PX, true);
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, 80, os);
        return Base64.encodeToString(os.toByteArray(), Base64.NO_WRAP);
    }

    /** 서버에서 받은 사진을 이 휴대폰 사본으로도 둔다 (다른 휴대폰에서 바꾼 경우) */
    static void cachePhoto(Context c, String uid, Bitmap bmp) {
        try {
            File f = photoFile(c, uid);
            //noinspection ResultOfMethodCallIgnored
            f.getParentFile().mkdirs();
            try (FileOutputStream os = new FileOutputStream(f)) { bmp.compress(Bitmap.CompressFormat.JPEG, 90, os); }
        } catch (Exception ignored) {
            // 사본은 없어도 된다
        }
    }

    /** 고른 사진을 가운데 정사각형으로 잘라 돌려준다. 저장은 하지 않는다 — [저장]을 누를 때 cachePhoto 로 둔다 */
    static void cropPicked(Context c, Uri uri, Consumer<Bitmap> done) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            Bitmap out;
            try {
                Bitmap src = decode(app, uri);
                out = src == null ? null : squareCrop(src, PHOTO_PX);
            } catch (Exception e) {
                out = null;
            }
            Bitmap result = out;
            MAIN.post(() -> done.accept(result));
        }).start();
    }

    private static Bitmap decode(Context c, Uri uri) throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder 는 사진의 회전 정보(EXIF)를 알아서 반영하고, 디코딩하면서 크기도 줄인다
            ImageDecoder.Source src = ImageDecoder.createSource(c.getContentResolver(), uri);
            return ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                int shortSide = Math.min(info.getSize().getWidth(), info.getSize().getHeight());
                if (shortSide > PHOTO_PX * 2) {
                    float k = (PHOTO_PX * 2f) / shortSide;
                    decoder.setTargetSize(Math.round(info.getSize().getWidth() * k),
                            Math.round(info.getSize().getHeight() * k));
                }
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= PHOTO_PX) sample *= 2;
        BitmapFactory.Options real = new BitmapFactory.Options();
        real.inSampleSize = sample;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { return BitmapFactory.decodeStream(in, null, real); }
    }

    private static Bitmap squareCrop(Bitmap src, int size) {
        int side = Math.min(src.getWidth(), src.getHeight());
        int x = (src.getWidth() - side) / 2, y = (src.getHeight() - side) / 2;
        Bitmap square = Bitmap.createBitmap(src, x, y, side, side);
        return Bitmap.createScaledBitmap(square, size, size, true);
    }

    // ───────────────────────── 비밀번호 ─────────────────────────

    /** 비밀번호를 바꿀 수 없는 까닭(글 리소스). 바꿀 수 있으면 0 */
    static int passwordBlocker() {
        FirebaseUser u = currentUser();
        if (u == null) return R.string.mypage_pw_demo;
        for (UserInfo p : u.getProviderData()) {
            if (EmailAuthProvider.PROVIDER_ID.equals(p.getProviderId())) return 0;
        }
        return R.string.mypage_pw_google;
    }

    /** 지금 비밀번호로 다시 확인한 뒤 새 비밀번호로 바꾼다. 성공하면 0, 실패하면 보여 줄 글 리소스 */
    static void changePassword(String now, String next, Consumer<Integer> done) {
        FirebaseUser u = currentUser();
        if (u == null || u.getEmail() == null) { done.accept(R.string.mypage_pw_demo); return; }
        u.reauthenticate(EmailAuthProvider.getCredential(u.getEmail(), now))
                .addOnSuccessListener(a -> u.updatePassword(next)
                        .addOnSuccessListener(b -> done.accept(0))
                        .addOnFailureListener(e -> done.accept(errorText(e))))
                .addOnFailureListener(e -> done.accept(errorText(e)));
    }

    /** 로그인 화면의 "비밀번호를 잊었나요"와 같은 재설정 메일 */
    static void sendResetMail(Consumer<Integer> done) {
        FirebaseUser u = currentUser();
        if (u == null || u.getEmail() == null) { done.accept(R.string.mypage_pw_demo); return; }
        FirebaseAuth.getInstance().sendPasswordResetEmail(u.getEmail())
                .addOnSuccessListener(v -> done.accept(0))
                .addOnFailureListener(e -> done.accept(errorText(e)));
    }

    private static int errorText(Exception e) {
        if (e instanceof FirebaseAuthWeakPasswordException) return R.string.mypage_pw_err_weak;
        if (e instanceof FirebaseAuthInvalidCredentialsException) return R.string.mypage_pw_err_wrong;
        if (e instanceof FirebaseTooManyRequestsException) return R.string.mypage_pw_err_many;
        if (e instanceof FirebaseNetworkException) return R.string.mypage_pw_err_net;
        return R.string.mypage_pw_err_other;
    }

    @Nullable
    private static FirebaseUser currentUser() {
        try {
            return FirebaseAuth.getInstance().getCurrentUser();
        } catch (IllegalStateException e) {
            return null;   // Firebase 가 초기화되지 않은 데모 빌드
        }
    }
}
