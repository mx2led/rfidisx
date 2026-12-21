package de.mx2.rfidisx;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

public class MainActivity extends Activity implements NfcAdapter.ReaderCallback {
    static final String START_URL = "https://mx2led.github.io/rfidisx/?app=1&native=1";
    static final int FILE_REQ = 7;
    WebView web;
    FrameLayout root;
    NfcAdapter nfc;
    ValueCallback<Uri[]> fileCb;
    View fullView;
    WebChromeClient.CustomViewCallback fullCb;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        nfc = NfcAdapter.getDefaultAdapter(this);
        root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        // wie normales Chrome auftreten: ohne WebView-Kennung "wv", sonst sperrt YouTube viele Musikvideos (z. B. VEVO)
        String ua = s.getUserAgentString().replace("; wv)", ")").replace(" Version/4.0", "");
        s.setUserAgentString(ua);
        UA = s.getUserAgentString();
        web.addJavascriptInterface(new Bridge(), "RfidNative");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (isAd(r.getUrl())) return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                if (isEmbed(r)) return proxyEmbed(r);
                return null;
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("mx2led.github.io".equals(u.getHost()) && !u.getPath().contains("/releases/")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                String type = "*/*";
                String[] acc = p.getAcceptTypes();
                if (acc != null && acc.length > 0 && acc[0] != null) {
                    if (acc[0].startsWith("image")) type = "image/*";
                    else if (acc[0].startsWith("audio")) type = "audio/*";
                }
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(type);
                if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(Intent.createChooser(i, "Datei wählen"), FILE_REQ); }
                catch (Exception e) { fileCb = null; cb.onReceiveValue(null); return false; }
                return true;
            }
            @Override
            public void onPermissionRequest(PermissionRequest req) { req.grant(req.getResources()); }
            @Override
            public void onShowCustomView(View view, CustomViewCallback cb) {
                if (fullView != null) { cb.onCustomViewHidden(); return; }
                fullView = view; fullCb = cb;
                root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            @Override
            public void onHideCustomView() {
                if (fullView == null) return;
                root.removeView(fullView); fullView = null;
                if (fullCb != null) fullCb.onCustomViewHidden();
                fullCb = null;
            }
        });
        if (b != null) web.restoreState(b);
        if (web.getUrl() == null) web.loadUrl(START_URL);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); web.saveState(out); }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req != FILE_REQ || fileCb == null) { super.onActivityResult(req, res, data); return; }
        Uri[] out = null;
        if (res == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int n = data.getClipData().getItemCount();
                out = new Uri[n];
                for (int k = 0; k < n; k++) out[k] = data.getClipData().getItemAt(k).getUri();
            } else if (data.getData() != null) {
                out = new Uri[] { data.getData() };
            }
        }
        fileCb.onReceiveValue(out);
        fileCb = null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (nfc != null) {
            Bundle o = new Bundle();
            o.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250);
            nfc.enableReaderMode(this, this,
                NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B | NfcAdapter.FLAG_READER_NFC_F
                | NfcAdapter.FLAG_READER_NFC_V | NfcAdapter.FLAG_READER_NFC_BARCODE
                | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK | NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS, o);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (nfc != null) { try { nfc.disableReaderMode(this); } catch (Exception e) { } }
    }

    @Override
    public void onTagDiscovered(Tag tag) {
        byte[] id = tag.getId();
        if (id == null || id.length == 0) return;
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < id.length; k++) {
            if (k > 0) sb.append(' ');
            sb.append(String.format("%02X", id[k] & 0xff));
        }
        final String uid = sb.toString();
        runOnUiThread(new Runnable() {
            public void run() {
                web.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                web.evaluateJavascript("window.rfidNativeTap && window.rfidNativeTap('" + uid + "')", null);
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (fullView != null) { onHideFull(); return; }
        if (web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    void onHideFull() {
        if (fullView == null) return;
        root.removeView(fullView); fullView = null;
        if (fullCb != null) fullCb.onCustomViewHidden();
        fullCb = null;
    }

    // Werbe-Anfragen der YouTube-Einbettung abfangen (wie ein Werbeblocker)
    static final String[] AD_HOSTS = { "doubleclick.net", "googleadservices.com", "googlesyndication.com",
        "googletagservices.com", "adservice.google.com", "imasdk.googleapis.com", "pagead2.googlesyndication.com" };
    static final String[] AD_PATHS = { "/pagead/", "/api/stats/ads", "/ptracking", "/get_midroll_", "/youtubei/v1/log_event",
        "/generate_204", "/csi_204", "/api/stats/qoe", "/ad_data_204", "/pcs/activeview" };
    static boolean isAd(Uri u) {
        String h = u.getHost(); if (h == null) return false;
        for (String a : AD_HOSTS) if (h.equals(a) || h.endsWith("." + a)) return true;
        if (h.endsWith("youtube.com") || h.endsWith("youtube-nocookie.com") || h.endsWith("google.com")) {
            String p = u.getPath(); if (p == null) return false;
            for (String a : AD_PATHS) if (p.startsWith(a) || p.contains(a)) return true;
        }
        return false;
    }

    // YouTube-Einbettung selbst laden und vorab das Werbe-Filterskript einsetzen
    static final String INJECT_URL = "https://mx2led.github.io/rfidisx/yt-inject.js";
    static final String INJECT_FALLBACK = "(function(){var K=['adPlacements','playerAds','adSlots','adBreakHeartbeatParams'];function s(o){try{if(o&&typeof o==='object'){for(var i=0;i<K.length;i++)delete o[K[i]];if(o.playerResponse)s(o.playerResponse);}}catch(e){}return o;}var j=JSON.parse;JSON.parse=function(){return s(j.apply(this,arguments));};setInterval(function(){var b=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');if(b)b.click();var p=document.querySelector('.html5-video-player.ad-showing');if(p){var v=p.querySelector('video');if(v&&v.duration){v.muted=true;v.currentTime=v.duration;}}},250);})();";
    static String injectJs = null;
    static String UA = null;
    static long injectT = 0;

    static boolean isEmbed(WebResourceRequest r) {
        if (r.isForMainFrame() || !"GET".equals(r.getMethod())) return false;
        Uri u = r.getUrl(); String h = u.getHost(), p = u.getPath();
        if (h == null || p == null) return false;
        return (h.equals("www.youtube.com") || h.equals("youtube.com") || h.equals("m.youtube.com")
            || h.equals("www.youtube-nocookie.com") || h.equals("youtube-nocookie.com")) && p.startsWith("/embed/");
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close(); return bo.toByteArray();
    }

    static synchronized String getInject() {
        long now = System.currentTimeMillis();
        if (injectJs != null && now - injectT < 600000) return injectJs;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(INJECT_URL + "?t=" + (now / 600000)).openConnection();
            c.setConnectTimeout(3000); c.setReadTimeout(3000);
            if (c.getResponseCode() == 200) { injectJs = new String(readAll(c.getInputStream()), "UTF-8"); injectT = now; }
        } catch (Exception e) { }
        return injectJs != null ? injectJs : INJECT_FALLBACK;
    }

    WebResourceResponse proxyEmbed(WebResourceRequest r) {
        try {
            String url = r.getUrl().toString();
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true); c.setConnectTimeout(8000); c.setReadTimeout(10000);
            for (Map.Entry<String, String> e : r.getRequestHeaders().entrySet()) {
                if ("X-Requested-With".equalsIgnoreCase(e.getKey())) continue;   // verrät YouTube sonst die App
                c.setRequestProperty(e.getKey(), e.getValue());
            }
            String ck = CookieManager.getInstance().getCookie(url);
            if (ck != null) c.setRequestProperty("Cookie", ck);
            if (c.getRequestProperty("Referer") == null) c.setRequestProperty("Referer", "https://mx2led.github.io/");
            if (c.getRequestProperty("User-Agent") == null && UA != null) c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (c.getResponseCode() != 200) return null;
            List<String> sc = c.getHeaderFields().get("Set-Cookie");
            if (sc != null) for (String x : sc) CookieManager.getInstance().setCookie(url, x);
            String html = new String(readAll(c.getInputStream()), "UTF-8");
            String inj = "<script>" + getInject() + "</script>";
            int i = html.indexOf("<head");
            int j = i >= 0 ? html.indexOf('>', i) : -1;
            html = j >= 0 ? html.substring(0, j + 1) + inj + html.substring(j + 1) : inj + html;
            Map<String, String> h = new HashMap<String, String>();
            h.put("Cache-Control", "no-store");
            return new WebResourceResponse("text/html", "utf-8", 200, "OK", h, new ByteArrayInputStream(html.getBytes("UTF-8")));
        } catch (Exception e) { return null; }
    }

    class Bridge {
        @JavascriptInterface
        public String nfcState() {
            if (nfc == null) return "none";
            return nfc.isEnabled() ? "on" : "off";
        }
        @JavascriptInterface
        public void openNfcSettings() {
            try { startActivity(new Intent(Settings.ACTION_NFC_SETTINGS)); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); }
        }
        @JavascriptInterface
        public String version() { return "1"; }
        @JavascriptInterface
        public boolean saveText(String name, String text) {
            try {
                byte[] data = text.getBytes("UTF-8");
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (u == null) return false;
                    OutputStream os = getContentResolver().openOutputStream(u);
                    os.write(data); os.close();
                } else {
                    File f = new File(getExternalFilesDir(null), name);
                    FileOutputStream os = new FileOutputStream(f);
                    os.write(data); os.close();
                }
                return true;
            } catch (Exception e) { return false; }
        }
    }
}
