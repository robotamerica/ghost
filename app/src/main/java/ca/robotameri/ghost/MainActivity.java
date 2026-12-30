package ca.robotameri.ghost;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

public class MainActivity extends Activity {

    static final String INSTALL = "ca.robotameri.ghost.INSTALL";
    private static final int PICK = 7;
    private static final int MEDIA = 9;
    private static volatile MainActivity live;

    private WebView web;
    private ValueCallback<Uri[]> pick;
    private String insetsJs;
    private boolean immersive;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Bridge bridge;

    private final Runnable plugged = () -> {
        int id = Bridge.external(this);
        if (id != Display.DEFAULT_DISPLAY && id != DeskActivity.dismissed && id != DeskActivity.shownOn() && id != DeskActivity.hostedOn) bridge.desk();
    };

    private final DisplayManager.DisplayListener displays = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int id) {
            watch();
        }

        @Override
        public void onDisplayChanged(int id) {
            if (id != Display.DEFAULT_DISPLAY) watch();
        }

        @Override
        public void onDisplayRemoved(int id) {
        }
    };

    private void watch() {
        if (getClass() != MainActivity.class) return;
        main.removeCallbacks(plugged);
        main.postDelayed(plugged, 1500);
    }

    static void ping(String ev) {
        MainActivity a = live;
        if (a != null) a.runOnUiThread(() -> a.emit(ev, null));
    }

    @SuppressWarnings("deprecation")
    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getClass() == MainActivity.class) live = this;
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowFileAccessFromFileURLs(true);
        ws.setMediaPlaybackRequiresUserGesture(false);

        bridge = new Bridge(this, web);
        web.addJavascriptInterface(bridge, "ghost");
        if (getClass() == MainActivity.class) ((DisplayManager) getSystemService(DISPLAY_SERVICE)).registerDisplayListener(displays, main);

        web.setOnApplyWindowInsetsListener((v, ins) -> {
            int t, b, l, r;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = ins.getInsets(WindowInsets.Type.ime());
                t = bars.top;
                l = bars.left;
                r = bars.right;
                b = Math.max(bars.bottom, ime.bottom);
            } else {
                t = ins.getSystemWindowInsetTop();
                b = ins.getSystemWindowInsetBottom();
                l = ins.getSystemWindowInsetLeft();
                r = ins.getSystemWindowInsetRight();
            }
            float d = getResources().getDisplayMetrics().density;
            insetsJs = String.format(Locale.US,
                    "(function(s){s.setProperty('--sat','%.1fpx');s.setProperty('--sab','%.1fpx');s.setProperty('--sal','%.1fpx');s.setProperty('--sar','%.1fpx')})(document.documentElement.style)",
                    t / d, b / d, l / d, r / d);
            web.evaluateJavascript(insetsJs, null);
            return ins;
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                if (insetsJs != null) v.evaluateJavascript(insetsJs, null);
                v.requestApplyInsets();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("file".equals(u.getScheme())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored) {
                }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (pick != null) pick.onReceiveValue(null);
                pick = cb;
                try {
                    startActivityForResult(p.createIntent(), PICK);
                } catch (Exception e) {
                    pick = null;
                    return false;
                }
                return true;
            }
        });

        setContentView(web);
        edgeToEdge();
        web.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> edgeBands());
        web.loadUrl("file:///android_asset/www/" + page());
    }

    String page() {
        return "index.html";
    }

    private void edgeBands() {
        if (Build.VERSION.SDK_INT < 29 || web == null) return;
        float d = getResources().getDisplayMetrics().density;
        int w = web.getWidth(), h = web.getHeight(), band = (int) (200 * d), edge = (int) (32 * d), top = h / 2 - band / 2;
        if (w <= 0 || h <= 0) return;
        java.util.List<android.graphics.Rect> rs = new java.util.ArrayList<>();
        rs.add(new android.graphics.Rect(0, top, edge, top + band));
        rs.add(new android.graphics.Rect(w - edge, top, w, top + band));
        web.setSystemGestureExclusionRects(rs);
    }

    @SuppressWarnings("deprecation")
    private void edgeToEdge() {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @SuppressWarnings("deprecation")
    void setBarsHidden(boolean on) {
        immersive = on;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            if (on) c.hide(WindowInsets.Type.systemBars());
            else c.show(WindowInsets.Type.systemBars());
        } else {
            int base = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (on) base |= View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            getWindow().getDecorView().setSystemUiVisibility(base);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && immersive) setBarsHidden(true);
    }

    void web(boolean on) {
        if (web == null) return;
        web.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        if (on) web.onResume();
        else web.onPause();
    }

    void focusWeb() {
        if (web == null) return;
        web.setFocusableInTouchMode(true);
        web.requestFocus();
    }

    void emit(String ev, String arg) {
        if (web == null) return;
        String js = "window.onShell&&onShell(" + JSONObject.quote(ev) + "," + (arg == null ? "null" : JSONObject.quote(arg)) + ")";
        web.evaluateJavascript(js, null);
    }

    void pickMedia() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        try {
            startActivityForResult(i, MEDIA);
        } catch (Exception ignored) {
        }
    }

    private String copyMedia(Uri u) {
        try {
            String type = getContentResolver().getType(u);
            String ext = type == null ? null : MimeTypeMap.getSingleton().getExtensionFromMimeType(type);
            if (ext == null) ext = (type != null && type.startsWith("video")) ? "mp4" : "jpg";
            File dir = new File(getFilesDir(), "media");
            if (!dir.exists()) dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) f.delete();
            File out = new File(dir, "vision-" + System.currentTimeMillis() + "." + ext);
            try (InputStream in = getContentResolver().openInputStream(u); OutputStream os = new FileOutputStream(out)) {
                if (in == null) return null;
                byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) os.write(b, 0, n);
            }
            return out.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK && pick != null) {
            pick.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            pick = null;
        } else if (req == MEDIA && res == RESULT_OK && data != null && data.getData() != null) {
            final Uri u = data.getData();
            new Thread(() -> {
                String path = copyMedia(u);
                runOnUiThread(() -> emit("media", path == null ? "" : "file://" + path));
            }).start();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (GhostListener.inst == null) GhostListener.rebind(this);
        emit("resume", null);
        watch();
    }

    @Override
    protected void onPause() {
        super.onPause();
        emit("pause", null);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && INSTALL.equals(intent.getAction())) {
            handleInstall(intent);
            return;
        }
        emit("home", null);
    }

    @SuppressWarnings("deprecation")
    private void handleInstall(Intent i) {
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(confirm);
                } catch (Exception ignored) {
                }
            }
        } else if (st == PackageInstaller.STATUS_SUCCESS) {
            emit("update", "installed");
        } else {
            emit("update", "error: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }

    @Override
    protected void onDestroy() {
        if (live == this) live = null;
        ((DisplayManager) getSystemService(DISPLAY_SERVICE)).unregisterDisplayListener(displays);
        main.removeCallbacks(plugged);
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        emit("back", null);
    }
}
