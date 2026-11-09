package com.kookmin.happyproject.doc;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kookmin.happyproject.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * [실험] 올린 파일을 앱 안에서 바로 보는 창.  담당 : 이슬롬벡
 *
 * 화면(Activity)이 아니라 전체 화면 Dialog 인 이유 : AndroidManifest 는 공통 파일이라
 * 팀이 Supabase 를 정하기 전에는 고치지 않으려고.
 * 새 라이브러리 없이 안드로이드 기본 부품만 쓴다 — PDF 는 PdfRenderer, 그림 · 글은 WebView.
 */
public class FileViewerDialog {

    public interface Listener {
        /** [내려받기] — 앱 밖으로 나누려면 주소가 아니라 파일을 받아서 나눈다 */
        void onDownload(String fileName, String url);
    }

    private static final Set<String> IMAGE = new HashSet<>(
            Arrays.asList("png", "jpg", "jpeg", "gif", "webp", "bmp"));
    private static final Set<String> TEXT = new HashSet<>(Arrays.asList("txt", "csv", "md"));
    // WebView 는 오피스 파일을 그리지 못해서 구글 문서 뷰어를 빌린다. 공개 주소라 넘겨도 새로 드러나는 것은 없다
    private static final Set<String> OFFICE = new HashSet<>(
            Arrays.asList("doc", "docx", "ppt", "pptx", "xls", "xlsx"));
    private static final String OFFICE_VIEWER = "https://docs.google.com/gview?embedded=true&url=";

    private final Context context;
    private final Listener listener;
    private final Dialog dialog;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String url;

    private final RecyclerView rvPages;
    private final WebView wvFile;
    private final View pbLoading, llError;
    private final TextView tvError;

    private PdfRenderer renderer;
    private ParcelFileDescriptor descriptor;
    private File pdfFile;
    // 창을 닫은 뒤에 도착한 다운로드 결과를 버리려고
    private boolean closed;

    public FileViewerDialog(Context context, String title, String link, Listener listener) {
        this.context = context;
        this.listener = listener;
        this.url = viewUrl(link);
        // AppTheme 은 떠 있는 창이 아니라서 전체 화면으로 열린다
        this.dialog = new Dialog(context, R.style.AppTheme);

        View v = LayoutInflater.from(context).inflate(R.layout.dialog_doc_viewer, null, false);
        dialog.setContentView(v);
        ((TextView) v.findViewById(R.id.tvViewerTitle)).setText(title);
        v.findViewById(R.id.tvViewerClose).setOnClickListener(x -> dialog.dismiss());
        String fileName = fileName(title, url);
        v.findViewById(R.id.tvViewerDownload).setOnClickListener(x -> listener.onDownload(fileName, url));
        v.findViewById(R.id.btnViewerDownload).setOnClickListener(x -> listener.onDownload(fileName, url));
        rvPages = v.findViewById(R.id.rvViewerPages);
        wvFile = v.findViewById(R.id.wvViewerFile);
        pbLoading = v.findViewById(R.id.pbViewerLoading);
        llError = v.findViewById(R.id.llViewerError);
        tvError = v.findViewById(R.id.tvViewerError);
        dialog.setOnDismissListener(d -> release());
        load();
    }

    public Dialog dialog() { return dialog; }

    /** ?download= 가 붙어 있으면 Supabase 가 "내려받기"로 응답한다. 예전에 올린 칸의 주소도 볼 수 있게 뗀다 */
    static String viewUrl(String link) {
        int q = link.indexOf('?');
        return q < 0 ? link : link.substring(0, q);
    }

    /** 저장 경로의 이름은 시각과 밑줄뿐이라, 내려받을 때는 칸 이름을 파일 이름으로 쓴다 */
    private static String fileName(String title, String url) {
        String ext = extension(url);
        String name = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (name.isEmpty()) name = "file";
        return ext.isEmpty() ? name : name + "." + ext;
    }

    private static String extension(String path) {
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        return dot > slash ? path.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    private void load() {
        String ext = extension(url);
        if ("pdf".equals(ext)) loadPdf();
        else if (IMAGE.contains(ext)) loadWeb(url, true, false);
        else if (TEXT.contains(ext)) loadWeb(url, false, false);
        else if (OFFICE.contains(ext)) loadWeb(OFFICE_VIEWER + Uri.encode(url), false, true);
        else showError(R.string.doc_viewer_unsupported);
    }

    /** 스크립트는 구글 뷰어에만 켠다 — 사람이 올린 파일 안의 코드가 앱 안에서 돌지 않게 */
    private void loadWeb(String target, boolean fitWidth, boolean script) {
        WebSettings s = wvFile.getSettings();
        s.setJavaScriptEnabled(script);
        s.setDomStorageEnabled(script);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        // 그림은 화면 폭에 맞추고, 글은 그대로 두어야 글자가 작아지지 않는다
        s.setUseWideViewPort(fitWidth);
        s.setLoadWithOverviewMode(fitWidth);
        // Supabase 가 글자 인코딩을 안 알려 줘서 한글 txt 가 깨지지 않게 정해 둔다
        s.setDefaultTextEncodingName("UTF-8");
        wvFile.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String u) {
                pbLoading.setVisibility(View.GONE);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) showError(R.string.doc_viewer_fail);
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest r, WebResourceResponse e) {
                if (r.isForMainFrame()) showError(R.string.doc_viewer_fail);
            }
        });
        wvFile.setVisibility(View.VISIBLE);
        wvFile.loadUrl(target);
    }

    private void loadPdf() {
        new Thread(() -> {
            try {
                File f = download();
                main.post(() -> openPdf(f));
            } catch (Exception e) {
                main.post(() -> showError(R.string.doc_viewer_fail));
            }
        }).start();
    }

    /** PdfRenderer 는 주소를 못 읽고 파일만 읽는다. 앱 캐시에 잠깐 두고 창을 닫으면 지운다 */
    private File download() throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(15000);
        con.setReadTimeout(60000);
        File f = File.createTempFile("viewer", ".pdf", context.getCacheDir());
        try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > SupabaseUploader.MAX_BYTES) throw new IOException("too big");
                out.write(buf, 0, n);
            }
            return f;
        } catch (IOException e) {
            f.delete();
            throw e;
        } finally {
            con.disconnect();
        }
    }

    private void openPdf(File f) {
        if (closed) { f.delete(); return; }
        pdfFile = f;
        try {
            descriptor = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(descriptor);
        } catch (IOException | SecurityException e) {
            // 망가졌거나 암호가 걸린 PDF
            showError(R.string.doc_viewer_fail);
            return;
        }
        pbLoading.setVisibility(View.GONE);
        rvPages.setLayoutManager(new LinearLayoutManager(context));
        rvPages.setAdapter(new PageAdapter());
        rvPages.setVisibility(View.VISIBLE);
    }

    private void showError(int textRes) {
        if (closed) return;
        pbLoading.setVisibility(View.GONE);
        wvFile.setVisibility(View.GONE);
        rvPages.setVisibility(View.GONE);
        tvError.setText(textRes);
        llError.setVisibility(View.VISIBLE);
    }

    private void release() {
        closed = true;
        rvPages.setAdapter(null);
        wvFile.stopLoading();
        wvFile.destroy();
        try {
            if (renderer != null) renderer.close();
            if (descriptor != null) descriptor.close();
        } catch (IOException ignored) { }
        renderer = null;
        if (pdfFile != null) pdfFile.delete();
    }

    private class PageAdapter extends RecyclerView.Adapter<PageHolder> {
        @Override public int getItemCount() { return renderer == null ? 0 : renderer.getPageCount(); }

        @NonNull @Override public PageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new PageHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_doc_page, parent, false));
        }

        // PdfRenderer 는 한 번에 한 쪽만 열 수 있어서 스레드를 나누지 않고 보일 때 한 쪽씩 그린다.
        // 전부 미리 그리면 쪽수가 많을 때 메모리가 모자란다
        @Override public void onBindViewHolder(@NonNull PageHolder holder, int position) {
            if (renderer == null) return;
            try (PdfRenderer.Page page = renderer.openPage(position)) {
                int width = context.getResources().getDisplayMetrics().widthPixels;
                int height = (int) ((long) width * page.getHeight() / page.getWidth());
                Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                // PDF 바탕은 투명이라 칠해 두지 않으면 글자만 뜬다
                bitmap.eraseColor(ContextCompat.getColor(context, R.color.surface));
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                holder.iv.setImageBitmap(bitmap);
            }
        }
    }

    private static class PageHolder extends RecyclerView.ViewHolder {
        final ImageView iv;
        PageHolder(View v) { super(v); iv = (ImageView) v; }
    }
}
