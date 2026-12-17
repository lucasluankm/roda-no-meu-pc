package com.lucas.rodanomeupc;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Roda no meu PC? — casca Android mínima.
 *
 * A interface inteira vive em assets/index.html + assets/catalog.js.
 * Esta Activity só faz:
 *   1. mostra o WebView em tela cheia e abre links externos no navegador;
 *   2. expõe Android.fetchJson(url, callbackId): busca JSON via HTTPS
 *      nativo (só store.steampowered.com), evitando o bloqueio de CORS
 *      que o WebView teria ao chamar a Steam direto;
 *   3. expõe a ponte de atualização (mesmo padrão do Piano Virtual):
 *      checkUpdates() consulta a release mais recente do repositório
 *      público no GitHub e downloadUpdate(url) baixa o APK — só aceita
 *      asset .apk deste repositório e, nos redirecionamentos, apenas
 *      hosts oficiais de download do GitHub — e abre o instalador via
 *      ApkProvider (content:// restrito a cache/updates);
 *   4. trata o botão voltar.
 *
 * A ponte de atualização não recebe URL de API do JavaScript: o
 * endpoint é fixo aqui.
 */
public class MainActivity extends Activity {
    // A versão atual NUNCA é hardcoded aqui: vem do versionName real do APK
    // instalado (PackageManager). Constante manual dessincronizou na v2.0.1
    // e o aviso de atualização entrou em loop no aparelho do Lucas.
    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/lucasluankm/roda-no-meu-pc/releases/latest";
    private static final String RELEASE_DOWNLOAD_PREFIX =
            "/lucasluankm/roda-no-meu-pc/releases/download/";

    private WebView webView;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#050a12"));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true); // localStorage: histórico + specs
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(false);
        settings.setSupportZoom(false);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return openExternalIfNeeded(request.getUrl());
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return openExternalIfNeeded(Uri.parse(url));
            }
        });
        webView.addJavascriptInterface(new NativeBridge(), "Android");
        webView.loadUrl("file:///android_asset/index.html");

        setContentView(webView);
    }

    private boolean openExternalIfNeeded(Uri uri) {
        String scheme = uri.getScheme();
        if ("file".equals(scheme) || "data".equals(scheme) || "about".equals(scheme)) {
            return false;
        }
        if ("http".equals(scheme) || "https".equals(scheme)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Exception ignored) {
                // Sem navegador disponível: mantém o usuário no app.
            }
            return true;
        }
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && webView != null && webView.canGoBack()) {
            webView.goBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        if (webView != null) webView.destroy();
        super.onDestroy();
    }

    /** Ponte chamada pelo JavaScript. */
    public class NativeBridge {

        /* ----- Steam ----- */
        @JavascriptInterface
        public void fetchJson(final String url, final String callbackId) {
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    String payload;
                    try {
                        payload = doFetch(url);
                    } catch (Exception e) {
                        payload = errorJson(e.getMessage());
                    }
                    deliverSteam(callbackId, payload);
                }
            });
        }

        /* ----- Atualizações ----- */
        @JavascriptInterface
        public void checkUpdates() {
            executor.execute(new Runnable() {
                @Override public void run() { doCheckUpdates(); }
            });
        }

        @JavascriptInterface
        public void downloadUpdate(final String url) {
            executor.execute(new Runnable() {
                @Override public void run() { doDownloadUpdate(url); }
            });
        }

        @JavascriptInterface
        public void openInstallSettings() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        Intent intent = new Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        try {
                            startActivity(intent);
                        } catch (Exception ignored) {
                            // Alguns aparelhos não expõem essa tela.
                        }
                    }
                }
            });
        }
    }

    /* ================= Steam ================= */
    private String doFetch(String url) throws Exception {
        URL parsed = new URL(url);
        String host = parsed.getHost();
        if (!"https".equals(parsed.getProtocol())
                || !("store.steampowered.com".equals(host))) {
            throw new SecurityException("Domínio não permitido: " + host);
        }
        HttpURLConnection conn = openConnection(parsed);
        conn.setRequestProperty("Accept", "application/json");
        int code = conn.getResponseCode();
        InputStream in = (code >= 200 && code < 300)
                ? conn.getInputStream() : conn.getErrorStream();
        String body = readAll(in);
        conn.disconnect();
        if (code < 200 || code >= 300) {
            throw new RuntimeException("A Steam respondeu HTTP " + code);
        }
        new JSONObject(body); // valida que é JSON de verdade
        return "{\"ok\":true,\"data\":" + body + "}";
    }

    private void deliverSteam(final String callbackId, final String payload) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (webView == null) return;
                String js = "window.__nativeCallback("
                        + JSONObject.quote(callbackId) + ","
                        + JSONObject.quote(payload) + ")";
                webView.evaluateJavascript(js, null);
            }
        });
    }

    /* ================= Atualizações ================= */
    private void doCheckUpdates() {
        HttpURLConnection conn = null;
        try {
            conn = openConnection(new URL(LATEST_RELEASE_API));
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");

            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                deliverUpdate(statusJson("none"));
                return;
            }
            if (code < 200 || code >= 300) {
                deliverUpdate(statusJson("error"));
                return;
            }
            JSONObject release = new JSONObject(readAll(conn.getInputStream()));
            String tag = release.optString("tag_name", "");
            String currentVersion = currentVersion();
            if (tag.isEmpty() || currentVersion == null
                    || VersionCompare.compare(tag, currentVersion) <= 0) {
                deliverUpdate(statusJson("latest"));
                return;
            }
            String apkUrl = findApkAsset(release.optJSONArray("assets"));
            if (apkUrl == null) {
                deliverUpdate(statusJson("no_apk"));
                return;
            }
            JSONObject result = new JSONObject();
            result.put("status", "available");
            result.put("tag", tag);
            result.put("url", apkUrl);
            deliverUpdate(result.toString());
        } catch (Exception e) {
            deliverUpdate(statusJson("error"));
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String findApkAsset(JSONArray assets) {
        if (assets == null) return null;
        String fallback = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name", "");
            String url = asset.optString("browser_download_url", "");
            if (!name.toLowerCase(Locale.ROOT).endsWith(".apk")) continue;
            if (!isValidReleaseDownloadUrl(url)) continue;
            if (name.toLowerCase(Locale.ROOT).startsWith("rodanomeupc")) return url;
            if (fallback == null) fallback = url;
        }
        return fallback;
    }

    private boolean isValidReleaseDownloadUrl(String value) {
        try {
            URL url = new URL(value);
            String path = url.getPath();
            return "https".equals(url.getProtocol())
                    && "github.com".equals(url.getHost())
                    && path.startsWith(RELEASE_DOWNLOAD_PREFIX)
                    && path.toLowerCase(Locale.ROOT).endsWith(".apk");
        } catch (Exception e) {
            return false;
        }
    }

    private void doDownloadUpdate(String value) {
        if (!isValidReleaseDownloadUrl(value)) {
            deliverUpdate(statusJson("error"));
            return;
        }
        try {
            File dir = new File(getCacheDir(), "updates");
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("cache");
            File temp = new File(dir, "RodaNoMeuPC-update.apk.part");
            File apk = new File(dir, "RodaNoMeuPC-update.apk");

            downloadFollowingRedirects(new URL(value), temp);
            if (apk.exists() && !apk.delete()) throw new IllegalStateException("cache");
            if (!temp.renameTo(apk)) throw new IllegalStateException("cache");

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && !getPackageManager().canRequestPackageInstalls()) {
                deliverUpdate(statusJson("permission"));
                return;
            }
            deliverUpdate(statusJson("installing"));
            openInstaller(apk);
        } catch (Exception e) {
            deliverUpdate(statusJson("error"));
        }
    }

    private void downloadFollowingRedirects(URL start, File destination) throws Exception {
        URL current = start;
        for (int redirects = 0; redirects <= 5; redirects++) {
            if (!isAllowedDownloadHost(current)) throw new SecurityException("host");
            HttpURLConnection conn = openConnection(current);
            conn.setInstanceFollowRedirects(false);
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null) throw new IllegalStateException("redirect");
                current = new URL(current, location);
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new IllegalStateException("http");
            }
            long total = conn.getContentLengthLong();
            long downloaded = 0;
            int lastPercent = -1;
            try (InputStream in = conn.getInputStream();
                 OutputStream out = new FileOutputStream(destination)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    downloaded += read;
                    if (total > 0) {
                        int percent = (int) Math.min(100, downloaded * 100 / total);
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            JSONObject progress = new JSONObject();
                            progress.put("status", "progress");
                            progress.put("percent", percent);
                            deliverUpdate(progress.toString());
                        }
                    }
                }
            } finally {
                conn.disconnect();
            }
            return;
        }
        throw new IllegalStateException("redirects");
    }

    private boolean isAllowedDownloadHost(URL url) {
        if (!"https".equals(url.getProtocol())) return false;
        String host = url.getHost();
        return "github.com".equals(host)
                || "objects.githubusercontent.com".equals(host)
                || "release-assets.githubusercontent.com".equals(host);
    }

    private void openInstaller(final File apk) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                Uri uri = new Uri.Builder()
                        .scheme("content")
                        .authority(ApkProvider.AUTHORITY)
                        .appendPath("updates")
                        .appendPath(apk.getName())
                        .build();
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(uri, ApkProvider.APK_MIME);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(intent);
                } catch (Exception e) {
                    deliverUpdate(statusJson("error"));
                }
            }
        });
    }

    /* ================= utilidades ================= */
    /** versionName real do APK instalado; null se não der para ler. */
    private String currentVersion() {
        try {
            PackageInfo info = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            String name = info.versionName;
            return (name == null || name.trim().isEmpty()) ? null : name.trim();
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private String currentVersionForUserAgent() {
        String version = currentVersion();
        return version == null ? "desconhecida" : version;
    }

    private HttpURLConnection openConnection(URL url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android) RodaNoMeuPC/" + currentVersionForUserAgent());
        return conn;
    }

    private String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) != -1) sb.append(buffer, 0, read);
        }
        return sb.toString();
    }

    private String errorJson(String message) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("ok", false);
            obj.put("error", message == null ? "Erro de rede" : message);
            return obj.toString();
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"Erro de rede\"}";
        }
    }

    private String statusJson(String status) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("status", status);
            return obj.toString();
        } catch (Exception e) {
            return "{\"status\":\"error\"}";
        }
    }

    private void deliverUpdate(final String payload) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (webView == null) return;
                String js = "window.__updateResult(" + JSONObject.quote(payload) + ")";
                webView.evaluateJavascript(js, null);
            }
        });
    }
}
