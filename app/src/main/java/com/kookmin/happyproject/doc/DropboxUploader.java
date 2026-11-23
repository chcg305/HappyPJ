package com.kookmin.happyproject.doc;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.regex.Pattern;

/**
 * [실험] 칸에 파일 올리기 — Dropbox (팀 계정 하나).  담당 : 이슬롬벡
 *
 * Firebase Cloud Storage 가 무료에서 빠져서(마스터 PRD 4절) 다른 무료 저장소로 될지 시험하는 코드다.
 * 처음엔 Supabase 로 했지만 지우기를 하려면 목록 보기 권한까지 열어야 해서 Dropbox 로 바꿨다 (11/11).
 *
 * 새 라이브러리를 더하지 않으려고 Dropbox SDK 대신 HttpURLConnection 으로 HTTP API 를 직접 부른다.
 * 올린 파일의 공유 링크는 기존 saveSlotLink 로 linkUrl 에 넣는다 — 저장소 · 모델을 고치지 않으려고.
 *
 * 팀 계정의 "App folder" 앱 하나로 올린다. 그래서 키를 APK 에서 꺼내면 /Apps/<앱 이름> 안의 파일은
 * 누구나 보고 지울 수 있다. 수업 데모용이다 — 비밀 파일은 올리지 않는다 (11/11 사용자 결정).
 *
 * 키는 깃에 올리지 않는 디버그 전용 자리 app/src/debug/res/values/dropbox_config.xml 에 둔다(출시 APK 에는 들어가지 않는다) (dropbox_app_key · dropbox_app_secret ·
 * dropbox_refresh_token). 파일이 없어도 빌드되도록 getIdentifier 로 찾고, 없으면 [내 파일 올리기] 를 숨긴다.
 * 만드는 법은 docs/03_참고/드롭박스_설정.md
 */
public class DropboxUploader {

    public interface Callback {
        void onUploaded(String sharedUrl);
        void onFailed(String reason);
    }

    // 휴대폰 메모리에 통째로 읽기 때문에 작게 둔다 (Dropbox 한 번 올리기 상한은 150MB)
    static final int MAX_BYTES = 10 * 1024 * 1024;

    private static final String API = "https://api.dropboxapi.com";
    private static final String CONTENT = "https://content.dropboxapi.com";
    // 올리는 파일 이름 앞에 붙인다. 공유 링크에는 경로가 아니라 파일 이름만 보여서,
    // 이 앱이 올린 파일인지 (앱 안에서 볼지 · 지울지) 이 이름으로 가른다
    private static final String PREFIX = "hp";
    private static final Pattern OURS = Pattern.compile(
            "^https://www\\.dropbox\\.com/scl/fi/[^/]+/" + PREFIX + "\\d{13}_[^/?#]+\\?.*");

    private final String appKey, appSecret, refreshToken;
    // 4시간짜리 접근 토큰. 끝나기 전에 refresh_token 으로 다시 받는다
    private String accessToken;
    private long accessUntil;

    private DropboxUploader(String appKey, String appSecret, String refreshToken) {
        this.appKey = appKey;
        this.appSecret = appSecret;
        this.refreshToken = refreshToken;
    }

    /** 설정 파일이 없거나 비어 있으면 null — 그때는 파일 올리기를 보이지 않는다 */
    public static DropboxUploader fromResources(Context c) {
        String key = str(c, "dropbox_app_key");
        String secret = str(c, "dropbox_app_secret");
        String refresh = str(c, "dropbox_refresh_token");
        if (key.isEmpty() || secret.isEmpty() || refresh.isEmpty()) return null;
        return new DropboxUploader(key, secret, refresh);
    }

    /** 이 앱이 올린 파일의 링크인가 — 앱 안에서 볼지 브라우저로 보낼지 가른다 */
    public boolean isUploaded(String url) {
        return url != null && OURS.matcher(url).matches();
    }

    /**
     * 공유 링크(dl=0)는 Dropbox 미리보기 웹페이지다. raw=1 로 바꾸면 파일 자체가 온다.
     * rlkey 를 떼면 열리지 않으므로 다른 값은 그대로 둔다
     */
    static String directUrl(String link) {
        Uri u = Uri.parse(link);
        Uri.Builder b = u.buildUpon().clearQuery();
        for (String name : u.getQueryParameterNames()) {
            if ("dl".equals(name) || "raw".equals(name)) continue;
            for (String value : u.getQueryParameters(name)) b.appendQueryParameter(name, value);
        }
        return b.appendQueryParameter("raw", "1").build().toString();
    }

    private static String str(Context c, String name) {
        int id = c.getResources().getIdentifier(name, "string", c.getPackageName());
        return id == 0 ? "" : c.getString(id).trim();
    }

    /**
     * Dropbox 에서 파일을 지운다. 결과를 기다리지 않는다 — 칸은 이미 비워졌고, 실패해도 사용자가 할 수 있는 일이 없다.
     * 링크에는 경로가 없어서 링크 정보로 경로를 먼저 묻는다
     */
    public void delete(String url) {
        if (!isUploaded(url)) return;
        new Thread(() -> {
            try {
                JSONObject meta = postJson(API + "/2/sharing/get_shared_link_metadata",
                        new JSONObject().put("url", url));
                String path = meta.optString("path_lower", "");
                // 팀 앱 폴더 밖의 파일이면 경로를 알려 주지 않는다 — 남의 파일은 지우지 않는다
                if (path.isEmpty()) return;
                postJson(API + "/2/files/delete_v2", new JSONObject().put("path", path));
            } catch (Exception e) {
                android.util.Log.w("DocDelete", "file not deleted: " + e.getMessage());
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
                con = (HttpURLConnection) new URL(directUrl(url)).openConnection();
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

    /** 다른 스레드에서 올리고 공유 링크를 만든다. 결과는 메인 스레드로 돌려준다 (화면이 멈추지 않게) */
    public void upload(Context context, Uri uri, String teamId, String slotId, Callback cb) {
        ContentResolver cr = context.getApplicationContext().getContentResolver();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                String name = safeName(displayName(cr, uri));
                byte[] bytes = readAll(cr, uri);
                if (bytes == null) { main.post(() -> cb.onFailed("too_big")); return; }

                // 같은 이름을 다시 올려도 덮어쓰지 않게 시각을 앞에 붙인다
                String path = "/" + teamId + "/" + slotId + "/"
                        + PREFIX + System.currentTimeMillis() + "_" + name;
                JSONObject arg = new JSONObject()
                        .put("path", path).put("mode", "add").put("autorename", true).put("mute", true);
                HttpURLConnection con = open(CONTENT + "/2/files/upload");
                con.setRequestProperty("Dropbox-API-Arg", asciiJson(arg));
                con.setRequestProperty("Content-Type", "application/octet-stream");
                con.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = con.getOutputStream()) { out.write(bytes); }
                JSONObject saved = readJson(con);
                String savedPath = saved.optString("path_lower", path);

                JSONObject link = postJson(API + "/2/sharing/create_shared_link_with_settings",
                        new JSONObject().put("path", savedPath));
                String url = link.getString("url");
                main.post(() -> cb.onUploaded(url));
            } catch (Exception e) {
                main.post(() -> cb.onFailed(e.getClass().getSimpleName() + ": " + e.getMessage()));
            }
        }).start();
    }

    // ── HTTP ────────────────────────────────────────────────

    private HttpURLConnection open(String url) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setConnectTimeout(15000);
        con.setReadTimeout(60000);
        con.setRequestProperty("Authorization", "Bearer " + token());
        return con;
    }

    private JSONObject postJson(String url, JSONObject body) throws Exception {
        HttpURLConnection con = open(url);
        con.setRequestProperty("Content-Type", "application/json");
        byte[] bytes = body.toString().getBytes("UTF-8");
        con.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream out = con.getOutputStream()) { out.write(bytes); }
        return readJson(con);
    }

    /** 2xx 가 아니면 Dropbox 가 준 오류 글을 담아 예외를 던진다 */
    private static JSONObject readJson(HttpURLConnection con) throws Exception {
        try {
            int code = con.getResponseCode();
            if (code / 100 != 2) throw new java.io.IOException("HTTP " + code + " " + read(con.getErrorStream(), 500));
            return new JSONObject(read(con.getInputStream(), Integer.MAX_VALUE));
        } finally {
            con.disconnect();
        }
    }

    /** 접근 토큰이 끝나기 1분 전부터 새로 받는다. 여러 스레드가 동시에 받지 않게 묶는다 */
    private synchronized String token() throws Exception {
        if (accessToken != null && System.currentTimeMillis() < accessUntil) return accessToken;
        String form = "grant_type=refresh_token"
                + "&refresh_token=" + URLEncoder.encode(refreshToken, "UTF-8")
                + "&client_id=" + URLEncoder.encode(appKey, "UTF-8")
                + "&client_secret=" + URLEncoder.encode(appSecret, "UTF-8");
        HttpURLConnection con = (HttpURLConnection) new URL(API + "/oauth2/token").openConnection();
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setConnectTimeout(15000);
        con.setReadTimeout(15000);
        con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        byte[] bytes = form.getBytes("UTF-8");
        con.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream out = con.getOutputStream()) { out.write(bytes); }
        JSONObject res = readJson(con);
        accessToken = res.getString("access_token");
        accessUntil = System.currentTimeMillis() + (res.optLong("expires_in", 14400) - 60) * 1000L;
        return accessToken;
    }

    // Dropbox-API-Arg 헤더는 ASCII 만 받는다. 한글 같은 글자는 \\uXXXX 로 바꾼다
    private static String asciiJson(JSONObject o) {
        String s = o.toString();
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            if (ch < 128) b.append(ch);
            else b.append(String.format("\\u%04x", (int) ch));
        }
        return b.toString();
    }

    private static String read(InputStream in, int limit) throws Exception {
        if (in == null) return "";
        try (InputStream s = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[1024];
            int n;
            while ((n = s.read(chunk)) != -1 && buf.size() < limit) buf.write(chunk, 0, n);
            return buf.toString("UTF-8");
        }
    }

    // ── 파일 ────────────────────────────────────────────────

    private static String displayName(ContentResolver cr, Uri uri) {
        try (Cursor c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return "file";
    }

    // 링크 주소에 파일 이름이 그대로 들어가서 한글 · 공백을 뺀다. 확장자는 남겨서 열 때 앱이 종류를 알게 한다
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
}
