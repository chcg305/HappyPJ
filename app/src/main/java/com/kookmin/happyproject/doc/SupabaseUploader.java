package com.kookmin.happyproject.doc;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * [실험] 칸에 파일 올리기 — Supabase Storage.  담당 : 이슬롬벡
 *
 * Firebase Cloud Storage 가 무료에서 빠져서(마스터 PRD 4절) 다른 무료 저장소로 될지 시험하는 코드다.
 * 팀이 정하기 전까지 experiment/supabase-upload 브랜치에만 둔다.
 *
 * 새 라이브러리를 더하지 않으려고 Supabase SDK 대신 HttpURLConnection 으로 REST 를 직접 부른다.
 * 올린 파일의 공개 주소는 기존 saveSlotLink 로 linkUrl 에 넣는다 — 저장소 · 모델을 고치지 않으려고.
 *
 * 키는 깃에 올리지 않는 res/values/supabase_config.xml 에 둔다. 파일이 없어도 빌드되도록
 * getIdentifier 로 찾고, 없으면 [내 파일 올리기] 를 숨긴다.
 */
public class SupabaseUploader {

    public interface Callback {
        void onUploaded(String publicUrl);
        void onFailed(String reason);
    }

    // Supabase 무료 요금제의 파일 하나 상한(50MB)보다 작게 — 휴대폰 메모리에 통째로 읽기 때문
    static final int MAX_BYTES = 10 * 1024 * 1024;

    private final String baseUrl, anonKey, bucket;

    private SupabaseUploader(String baseUrl, String anonKey, String bucket) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.anonKey = anonKey;
        this.bucket = bucket;
    }

    /** 설정 파일이 없거나 비어 있으면 null — 그때는 파일 올리기를 보이지 않는다 */
    public static SupabaseUploader fromResources(Context c) {
        String url = str(c, "supabase_url");
        String key = str(c, "supabase_anon_key");
        String bucket = str(c, "supabase_bucket");
        if (url.isEmpty() || key.isEmpty() || bucket.isEmpty()) return null;
        return new SupabaseUploader(url, key, bucket);
    }

    /** 이 앱이 올린 파일의 주소인가 — 앱 안에서 볼지 브라우저로 보낼지 가른다 */
    public boolean isUploaded(String url) {
        return url != null && url.startsWith(baseUrl + "/storage/v1/object/public/" + bucket + "/");
    }

    private static String str(Context c, String name) {
        int id = c.getResources().getIdentifier(name, "string", c.getPackageName());
        return id == 0 ? "" : c.getString(id).trim();
    }

    /**
     * 저장소에서 파일을 지운다. 결과를 기다리지 않는다 — 칸은 이미 비워졌고, 실패해도 사용자가 할 수 있는 일이 없다.
     * Supabase 에 지우기 권한(select + delete)이 없으면 파일은 남고 앱에서만 사라진다.
     */
    public void delete(String url) {
        if (!isUploaded(url)) return;
        String prefix = baseUrl + "/storage/v1/object/public/" + bucket + "/";
        String path = FileViewerDialog.viewUrl(url).substring(prefix.length());
        new Thread(() -> {
            HttpURLConnection con = null;
            try {
                con = (HttpURLConnection) new URL(
                        baseUrl + "/storage/v1/object/" + bucket + "/" + path).openConnection();
                con.setRequestMethod("DELETE");
                con.setConnectTimeout(15000);
                con.setReadTimeout(15000);
                con.setRequestProperty("apikey", anonKey);
                con.setRequestProperty("Authorization", "Bearer " + anonKey);
                int code = con.getResponseCode();
                if (code / 100 != 2) android.util.Log.w("DocDelete", "file not deleted: HTTP " + code);
            } catch (Exception e) {
                android.util.Log.w("DocDelete", "file not deleted: " + e.getClass().getSimpleName());
            } finally {
                if (con != null) con.disconnect();
            }
        }).start();
    }

    /** 사용자가 고른 곳(target)에 파일을 받는다. 실패하면 빈 파일이 남지 않게 지운다. 결과는 메인 스레드로 */
    public void download(Context context, String url, Uri target, java.util.function.Consumer<Boolean> done) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok = false;
            HttpURLConnection con = null;
            try {
                con = (HttpURLConnection) new URL(url).openConnection();
                con.setConnectTimeout(15000);
                con.setReadTimeout(60000);
                try (InputStream in = con.getInputStream();
                     OutputStream out = app.getContentResolver().openOutputStream(target)) {
                    if (out == null) throw new java.io.IOException("no output");
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    ok = true;
                }
            } catch (Exception e) {
                android.util.Log.w("DocDownload", "download failed: " + e.getClass().getSimpleName());
                try {
                    android.provider.DocumentsContract.deleteDocument(app.getContentResolver(), target);
                } catch (Exception ignored) { }
            } finally {
                if (con != null) con.disconnect();
            }
            final boolean result = ok;
            main.post(() -> done.accept(result));
        }).start();
    }

    /** 다른 스레드에서 올리고, 결과는 메인 스레드로 돌려준다 (화면이 멈추지 않게) */
    public void upload(Context context, Uri uri, String teamId, String slotId, Callback cb) {
        ContentResolver cr = context.getApplicationContext().getContentResolver();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                String original = displayName(cr, uri);
                String name = safeName(original);
                String type = cr.getType(uri);
                if (type == null) type = "application/octet-stream";
                byte[] bytes = readAll(cr, uri);
                if (bytes == null) { main.post(() -> cb.onFailed("too_big")); return; }

                // 같은 이름을 다시 올려도 덮어쓰지 않게 시각을 앞에 붙인다
                String path = teamId + "/" + slotId + "/" + System.currentTimeMillis() + "_" + name;
                HttpURLConnection con = (HttpURLConnection) new URL(
                        baseUrl + "/storage/v1/object/" + bucket + "/" + path).openConnection();
                con.setRequestMethod("POST");
                con.setDoOutput(true);
                con.setConnectTimeout(15000);
                con.setReadTimeout(60000);
                con.setRequestProperty("apikey", anonKey);
                con.setRequestProperty("Authorization", "Bearer " + anonKey);
                con.setRequestProperty("Content-Type", type);
                con.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = con.getOutputStream()) { out.write(bytes); }

                int code = con.getResponseCode();
                if (code / 100 != 2) {
                    String body = readBody(con);
                    con.disconnect();
                    main.post(() -> cb.onFailed("HTTP " + code + " " + body));
                    return;
                }
                con.disconnect();
                // ?download= 를 붙이면 Supabase 가 내려받기로 응답한다. 내려받지 않고 바로 보게 하려고 붙이지 않는다
                String publicUrl = baseUrl + "/storage/v1/object/public/" + bucket + "/" + path;
                main.post(() -> cb.onUploaded(publicUrl));
            } catch (Exception e) {
                main.post(() -> cb.onFailed(e.getClass().getSimpleName() + ": " + e.getMessage()));
            }
        }).start();
    }

    private static String displayName(ContentResolver cr, Uri uri) {
        try (Cursor c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return "file";
    }

    // Supabase 저장 경로는 한글 · 공백을 받지 않는다. 확장자는 남겨서 열 때 앱이 종류를 알게 한다
    static String safeName(String name) {
        String s = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        s = s.replaceAll("_+", "_");
        if (s.replace("_", "").replace(".", "").isEmpty()) s = "file" + s;
        return s.length() > 80 ? s.substring(s.length() - 80) : s;
    }

    /** MAX_BYTES 를 넘으면 null */
    private static byte[] readAll(ContentResolver cr, Uri uri) throws Exception {
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("cannot open");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16 * 1024];
            int n;
            while ((n = in.read(chunk)) != -1) {
                buf.write(chunk, 0, n);
                if (buf.size() > MAX_BYTES) return null;
            }
            return buf.toByteArray();
        }
    }

    private static String readBody(HttpURLConnection con) {
        try (InputStream in = con.getErrorStream()) {
            if (in == null) return "";
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[1024];
            int n;
            while ((n = in.read(chunk)) != -1 && buf.size() < 500) buf.write(chunk, 0, n);
            return buf.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }
}
