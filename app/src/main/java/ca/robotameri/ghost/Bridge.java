package ca.robotameri.ghost;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.AlarmManager;
import android.app.WallpaperManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.ComponentName;
import android.content.Context;
import android.util.DisplayMetrics;
import android.graphics.Rect;
import android.view.Display;
import android.hardware.display.DisplayManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.view.HapticFeedbackConstants;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

public class Bridge {

    private final MainActivity act;
    private final WebView web;
    private String torchId;
    private volatile boolean torchOn;

    Bridge(MainActivity act, WebView web) {
        this.act = act;
        this.web = web;
        try {
            CameraManager cm = (CameraManager) act.getSystemService(Context.CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Boolean f = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (f != null && f) {
                    torchId = id;
                    break;
                }
            }
            cm.registerTorchCallback(new CameraManager.TorchCallback() {
                @Override
                public void onTorchModeChanged(String id, boolean enabled) {
                    if (id.equals(torchId)) torchOn = enabled;
                }
            }, new Handler(Looper.getMainLooper()));
        } catch (Exception ignored) {
        }
    }

    @JavascriptInterface
    public String apps() {
        JSONArray out = new JSONArray();
        try {
            PackageManager pm = act.getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
            String self = act.getPackageName();
            out.put(new JSONObject().put("label", "ghost words").put("pkg", "ghost:words"));
            for (ResolveInfo r : list) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(self)) continue;
                JSONObject o = new JSONObject();
                o.put("label", String.valueOf(r.loadLabel(pm)));
                o.put("pkg", pkg);
                out.put(o);
            }
        } catch (Exception ignored) {
        }
        return out.toString();
    }

    @JavascriptInterface
    public boolean launch(String pkg) {
        if (act instanceof InnerDesk) return onStage(pkg, null);
        try {
            Intent i = intentFor(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            act.startActivity(i, act instanceof DeskActivity ? onDisplay(current()) : null);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    @SuppressWarnings("deprecation")
    public boolean launchAt(String pkg, String side) {
        if (act instanceof InnerDesk) return onStage(pkg, side);
        try {
            Intent i = intentFor(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            DisplayMetrics m = new DisplayMetrics();
            act.getWindowManager().getDefaultDisplay().getRealMetrics(m);
            int top = Math.round(36 * m.density), bottom = m.heightPixels - Math.round(64 * m.density), mid = m.widthPixels / 2;
            int left = "right".equals(side) ? mid : 0;
            int right = "left".equals(side) ? mid : m.widthPixels;
            ActivityOptions o = ActivityOptions.makeBasic().setLaunchDisplayId(current());
            o.setLaunchBounds(new Rect(left, top, right, bottom));
            act.startActivity(i, o.toBundle());
            return true;
        } catch (Exception e) {
            return launch(pkg);
        }
    }

    @SuppressWarnings("deprecation")
    private boolean onStage(String pkg, String side) {
        try {
            Intent i = intentFor(pkg);
            if (i == null) return false;
            DisplayMetrics m = new DisplayMetrics();
            act.getWindowManager().getDefaultDisplay().getRealMetrics(m);
            int top = Math.round(36 * m.density), bottom = m.heightPixels - Math.round(64 * m.density), mid = m.widthPixels / 2;
            Rect r = new Rect("right".equals(side) ? mid : 0, top, "left".equals(side) ? mid : m.widthPixels, bottom);
            if (i.getData() != null) {
                return StageLink.launch(i.getStringExtra("com.android.browser.application_id"), i.getDataString(), i.getPackage(), r);
            }
            if (i.getComponent() == null) return false;
            return StageLink.launch(i.getComponent().flattenToString(), null, i.getComponent().getPackageName(), r);
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    public String windows() {
        if (!(act instanceof InnerDesk)) return "";
        String list = StageLink.list();
        if (list == null) return "";
        org.json.JSONArray out = new org.json.JSONArray();
        for (String line : list.split("\n")) {
            String[] t = line.split("\t");
            if (t.length < 2) continue;
            String label = t[1].substring(t[1].lastIndexOf('.') + 1);
            try {
                label = act.getPackageManager().getApplicationLabel(act.getPackageManager().getApplicationInfo(t[1], 0)).toString();
            } catch (Exception ignored) {
            }
            try {
                out.put(new org.json.JSONObject().put("id", Integer.parseInt(t[0])).put("pkg", t[1]).put("label", label.toLowerCase(java.util.Locale.ROOT)));
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }

    @JavascriptInterface
    public void closeWindow(int id) {
        if (act instanceof InnerDesk) StageLink.close(id);
    }

    private Intent intentFor(String pkg) {
        if ("ghost:words".equals(pkg)) return new Intent(act, WordsActivity.class);
        String site = "ghost:slack".equals(pkg) ? "https://app.slack.com/client"
                : "ghost:gmail".equals(pkg) ? "https://mail.google.com/mail/u/0/"
                : "ghost:docs".equals(pkg) ? "https://docs.google.com/document/u/0/" : null;
        if (site != null) {
            return new Intent(Intent.ACTION_VIEW, Uri.parse(site))
                    .setPackage("org.mozilla.firefox")
                    .putExtra("com.android.browser.application_id", act.getPackageName() + "." + pkg.substring(6));
        }
        return act.getPackageManager().getLaunchIntentForPackage(pkg);
    }

    @JavascriptInterface
    public String keysLast() {
        return (GhostHotkeys.live ? "service running" : "service not running") + " \u00b7 last saw: " + GhostHotkeys.last;
    }

    @JavascriptInterface
    public boolean keysOn() {
        String on = Settings.Secure.getString(act.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return on != null && on.contains(act.getPackageName() + "/");
    }

    @JavascriptInterface
    public void keysSettings() {
        try {
            act.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), onDisplay(current()));
        } catch (Exception ignored) {
        }
    }

    @JavascriptInterface
    public int heat() {
        if (Build.VERSION.SDK_INT < 29) return 0;
        return ((PowerManager) act.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus();
    }

    @JavascriptInterface
    public boolean desk() {
        try {
            int target = external(act);
            if (target == Display.DEFAULT_DISPLAY) target = current();
            ActivityOptions o = ActivityOptions.makeBasic().setLaunchDisplayId(target);
            Display d = ((DisplayManager) act.getSystemService(Context.DISPLAY_SERVICE)).getDisplay(target);
            if (target != Display.DEFAULT_DISPLAY && d != null) {
                DisplayMetrics m = new DisplayMetrics();
                d.getRealMetrics(m);
                o.setLaunchBounds(new Rect(0, 0, m.widthPixels, m.heightPixels));
            }
            act.startActivity(new Intent(act, DeskActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), o.toBundle());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    public boolean isHome() {
        return act.getIntent() != null && act.getIntent().hasCategory(Intent.CATEGORY_SECONDARY_HOME);
    }

    static int external(Context c) {
        for (Display d : ((DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE)).getDisplays()) {
            if (d.getDisplayId() != Display.DEFAULT_DISPLAY && (d.getFlags() & Display.FLAG_PRIVATE) == 0 && !Stage.NAME.equals(d.getName())) return d.getDisplayId();
        }
        return Display.DEFAULT_DISPLAY;
    }

    @SuppressWarnings("deprecation")
    private int current() {
        return act.getWindowManager().getDefaultDisplay().getDisplayId();
    }

    private Bundle onDisplay(int id) {
        return ActivityOptions.makeBasic().setLaunchDisplayId(id).toBundle();
    }

    @JavascriptInterface
    public boolean url(String u) {
        return start(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
    }

    @JavascriptInterface
    public boolean settings(String action) {
        String a = (action == null || action.isEmpty()) ? Settings.ACTION_SETTINGS : action;
        return start(new Intent(a));
    }

    @JavascriptInterface
    public boolean info(String pkg) {
        return start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)));
    }

    @JavascriptInterface
    public boolean uninstall(String pkg) {
        return start(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
    }

    @JavascriptInterface
    public boolean notifications() {
        try {
            Object sb = act.getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    public void buzz() {
        act.runOnUiThread(() -> web.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP));
    }

    @JavascriptInterface
    public void pickMedia() {
        act.runOnUiThread(act::pickMedia);
    }

    private static final String TX = "com.termux.permission.RUN_COMMAND";

    @JavascriptInterface
    public String termux(String cmd, boolean background) {
        try {
            act.getPackageManager().getPackageInfo("com.termux", 0);
        } catch (Exception e) {
            return "notermux";
        }
        if (act.checkSelfPermission(TX) != PackageManager.PERMISSION_GRANTED) {
            act.runOnUiThread(() -> act.requestPermissions(new String[]{TX}, 11));
            return "noperm";
        }
        try {
            Intent i = new Intent("com.termux.RUN_COMMAND");
            i.setClassName("com.termux", "com.termux.app.RunCommandService");
            i.putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash");
            i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-lc", "export PATH=\"$HOME/.local/bin:$HOME/bin:$PATH\"; " + cmd});
            i.putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home");
            i.putExtra("com.termux.RUN_COMMAND_BACKGROUND", background);
            i.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");
            if (Build.VERSION.SDK_INT >= 26) act.startForegroundService(i);
            else act.startService(i);
            return "ok";
        } catch (Exception e) {
            return "error: " + e.getMessage();
        }
    }

    @JavascriptInterface
    public String setLock(String png) {
        try {
            byte[] b = android.util.Base64.decode(png, android.util.Base64.DEFAULT);
            WallpaperManager.getInstance(act).setStream(new java.io.ByteArrayInputStream(b), null, true, WallpaperManager.FLAG_LOCK);
            return "ok";
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    @JavascriptInterface
    public boolean allFiles() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return true;
    }

    @JavascriptInterface
    public void askAllFiles() {
        if (Build.VERSION.SDK_INT < 30) return;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + act.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
        } catch (Exception e) {
            try {
                Intent j = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                j.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(j);
            } catch (Exception ignored) {
            }
        }
    }

    @JavascriptInterface
    public String readDoc(String rel) {
        return Docs.read(rel);
    }

    @JavascriptInterface
    public String listDocs(String dir) {
        return Docs.list(dir);
    }

    @JavascriptInterface
    public String writeDoc(String rel, String text, boolean append) {
        return Docs.write(rel, text, append);
    }

    @JavascriptInterface
    public String appInfo() {
        try {
            PackageInfo pi = act.getPackageManager().getPackageInfo(act.getPackageName(), 0);
            boolean tok = !act.getSharedPreferences("ghost", 0).getString("ghtoken", "").isEmpty();
            return "{\"version\":" + JSONObject.quote(pi.versionName) + ",\"updated\":" + pi.lastUpdateTime + ",\"token\":" + tok + "}";
        } catch (Exception e) {
            return "{}";
        }
    }

    @JavascriptInterface
    public void setUpdateToken(String t) {
        act.getSharedPreferences("ghost", 0).edit().putString("ghtoken", t == null ? "" : t.trim()).apply();
    }

    private HttpURLConnection open(String url, String token, String accept) throws Exception {
        String target = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(target).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "ghost-rack");
            if (accept != null) c.setRequestProperty("Accept", accept);
            if (token != null && !token.isEmpty() && target.startsWith("https://api.github.com/"))
                c.setRequestProperty("Authorization", "Bearer " + token);
            int code = c.getResponseCode();
            String loc = c.getHeaderField("Location");
            if (code >= 300 && code < 400 && loc != null) {
                target = new URL(new URL(target), loc).toString();
                c.disconnect();
                continue;
            }
            if (code != 200) throw new Exception("http " + code);
            return c;
        }
        throw new Exception("too many redirects");
    }

    @JavascriptInterface
    public void update(final String repo) {
        new Thread(() -> {
            String err = null;
            try {
                String token = act.getSharedPreferences("ghost", 0).getString("ghtoken", "");
                HttpURLConnection c;
                {
                    HttpURLConnection meta = open("https://api.github.com/repos/" + repo + "/releases/tags/nightly", token, "application/vnd.github+json");
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    try (InputStream in = meta.getInputStream()) {
                        byte[] b = new byte[16384];
                        int n;
                        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    }
                    JSONArray assets = new JSONObject(bo.toString("UTF-8")).getJSONArray("assets");
                    String assetUrl = null;
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        if (a.optString("name").endsWith(".apk")) assetUrl = a.getString("url");
                    }
                    if (assetUrl == null) throw new Exception("no apk in nightly");
                    c = open(assetUrl, token, "application/octet-stream");
                }
                PackageInstaller pi = act.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                sp.setAppPackageName(act.getPackageName());
                int id = pi.createSession(sp);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("ghost.apk", 0, -1)) {
                        byte[] b = new byte[65536];
                        int n;
                        while ((n = in.read(b)) > 0) out.write(b, 0, n);
                        s.fsync(out);
                    }
                    Intent cb = new Intent(act, MainActivity.class).setAction(MainActivity.INSTALL);
                    int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    PendingIntent pend = PendingIntent.getActivity(act, 7, cb, fl);
                    s.commit(pend.getIntentSender());
                }
            } catch (Exception e) {
                err = String.valueOf(e.getMessage());
            }
            final String msg = err == null ? "installing" : "error: " + err;
            act.runOnUiThread(() -> act.emit("update", msg));
        }).start();
    }

    @JavascriptInterface
    public String getKeys() {
        return act.getSharedPreferences("ghost", 0).getString("keys", "{}");
    }

    @JavascriptInterface
    public void setKeys(String json) {
        act.getSharedPreferences("ghost", 0).edit().putString("keys", json).apply();
    }

    @JavascriptInterface
    public void forgetLearned() {
        act.getSharedPreferences("ghost", 0).edit().remove("learned").apply();
    }

    @JavascriptInterface
    public String keysState() {
        boolean mic = act.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        String enabled = Settings.Secure.getString(act.getContentResolver(), Settings.Secure.ENABLED_INPUT_METHODS);
        String current = Settings.Secure.getString(act.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        String me = act.getPackageName();
        return "{\"mic\":" + mic + ",\"enabled\":" + (enabled != null && enabled.contains(me)) + ",\"current\":" + (current != null && current.contains(me)) + "}";
    }

    @JavascriptInterface
    public void requestMic() {
        act.runOnUiThread(() -> act.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 12));
    }

    @JavascriptInterface
    public void pickKeyboard() {
        act.runOnUiThread(() -> {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        });
    }

    @JavascriptInterface
    public void setWall(String json) {
        act.getSharedPreferences("ghost", 0).edit().putString("wall", json).apply();
    }

    @JavascriptInterface
    public boolean pickWallpaper() {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(act, GhostWallpaper.class));
        return start(i);
    }

    @JavascriptInterface
    public void immersive(boolean on) {
        act.runOnUiThread(() -> act.setBarsHidden(on));
    }

    @JavascriptInterface
    public void keepOn(boolean on) {
        act.runOnUiThread(() -> {
            if (on) act.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else act.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
    }

    @JavascriptInterface
    public boolean hasTorch() {
        return torchId != null;
    }

    @JavascriptInterface
    public boolean torchState() {
        return torchOn;
    }

    @JavascriptInterface
    public boolean torch(boolean on) {
        if (torchId == null) return false;
        try {
            ((CameraManager) act.getSystemService(Context.CAMERA_SERVICE)).setTorchMode(torchId, on);
            torchOn = on;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    public String volume(int dir) {
        AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        if (dir != 0) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    dir > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI);
        }
        return "{\"cur\":" + am.getStreamVolume(AudioManager.STREAM_MUSIC)
                + ",\"max\":" + am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) + "}";
    }

    @JavascriptInterface
    public String stats() {
        JSONObject o = new JSONObject();
        try {
            ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            o.put("memTotal", mi.totalMem);
            o.put("memUsed", mi.totalMem - mi.availMem);

            StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
            long total = fs.getTotalBytes();
            o.put("stoTotal", total);
            o.put("stoUsed", total - fs.getAvailableBytes());

            Intent b = act.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                o.put("bat", lvl * 100 / Math.max(scale, 1));
                o.put("temp", b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0);
                o.put("charging", st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL);
            }
            o.put("uptime", SystemClock.elapsedRealtime());
            o.put("model", Build.MANUFACTURER + " " + Build.MODEL);
            o.put("android", Build.VERSION.RELEASE);

            String net = "off";
            ConnectivityManager cm = (ConnectivityManager) act.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (nc != null) {
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) net = "wifi";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) net = "cell";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) net = "eth";
                else net = "net";
            }
            o.put("net", net);

            AlarmManager alm = (AlarmManager) act.getSystemService(Context.ALARM_SERVICE);
            AlarmManager.AlarmClockInfo ai = alm.getNextAlarmClock();
            o.put("alarm", ai == null ? 0 : ai.getTriggerTime());
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    private boolean listenerGranted() {
        String s = Settings.Secure.getString(act.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(act.getPackageName());
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = act.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return pkg;
        }
    }

    @JavascriptInterface
    public boolean dismissNotif(String key) {
        GhostListener l = GhostListener.inst;
        if (l == null || key == null) return false;
        try {
            l.cancelNotification(key);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    public String notifs() {
        JSONObject o = new JSONObject();
        try {
            boolean ok = listenerGranted();
            o.put("granted", ok);
            JSONArray arr = new JSONArray();
            GhostListener l = GhostListener.inst;
            o.put("bound", l != null);
            if (ok && l == null) GhostListener.rebind(act);
            if (l != null) {
                StatusBarNotification[] list = l.getActiveNotifications();
                if (list != null) for (StatusBarNotification s : list) {
                    Notification n = s.getNotification();
                    if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                    Bundle e = n.extras;
                    CharSequence t = e.getCharSequence(Notification.EXTRA_TITLE);
                    CharSequence x = e.getCharSequence(Notification.EXTRA_TEXT);
                    if (t == null && x == null) continue;
                    JSONObject j = new JSONObject();
                    j.put("key", s.getKey());
                    j.put("pkg", s.getPackageName());
                    j.put("app", appLabel(s.getPackageName()));
                    j.put("title", t == null ? "" : t.toString());
                    j.put("text", x == null ? "" : x.toString());
                    CharSequence sub = e.getCharSequence(Notification.EXTRA_SUB_TEXT);
                    j.put("sub", sub == null ? "" : sub.toString());
                    CharSequence conv = e.getCharSequence("android.conversationTitle");
                    j.put("conv", conv == null ? "" : conv.toString());
                    j.put("group", e.getBoolean("android.isGroupConversation", false));
                    j.put("when", s.getPostTime());
                    j.put("ongoing", s.isOngoing());
                    j.put("clearable", s.isClearable());
                    arr.put(j);
                }
            }
            o.put("items", arr);
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    @JavascriptInterface
    public boolean openNotif(String key) {
        GhostListener l = GhostListener.inst;
        if (l == null) return false;
        try {
            for (StatusBarNotification s : l.getActiveNotifications()) {
                if (!s.getKey().equals(key)) continue;
                Notification n = s.getNotification();
                PendingIntent pi = n.contentIntent;
                if (pi != null) {
                    if (Build.VERSION.SDK_INT >= 34) {
                        ActivityOptions op = ActivityOptions.makeBasic();
                        op.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                        pi.send(act, 0, null, null, null, null, op.toBundle());
                    } else {
                        pi.send();
                    }
                } else {
                    launch(s.getPackageName());
                }
                if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) l.cancelNotification(key);
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    @JavascriptInterface
    public boolean dismiss(String key) {
        GhostListener l = GhostListener.inst;
        if (l == null) return false;
        try {
            l.cancelNotification(key);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    public boolean dismissAll() {
        GhostListener l = GhostListener.inst;
        if (l == null) return false;
        try {
            l.cancelAllNotifications();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private MediaController controller() {
        try {
            MediaSessionManager m = (MediaSessionManager) act.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> cs = m.getActiveSessions(new ComponentName(act, GhostListener.class));
            return cs.isEmpty() ? null : cs.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private static String str(String s) {
        return s == null ? "" : s;
    }

    @JavascriptInterface
    public String media() {
        JSONObject o = new JSONObject();
        try {
            o.put("granted", listenerGranted());
            MediaController c = controller();
            o.put("active", c != null);
            if (c != null) {
                o.put("app", appLabel(c.getPackageName()));
                MediaMetadata md = c.getMetadata();
                if (md != null) {
                    o.put("title", str(md.getString(MediaMetadata.METADATA_KEY_TITLE)));
                    o.put("artist", str(md.getString(MediaMetadata.METADATA_KEY_ARTIST)));
                    o.put("dur", md.getLong(MediaMetadata.METADATA_KEY_DURATION));
                }
                PlaybackState ps = c.getPlaybackState();
                if (ps != null) {
                    boolean playing = ps.getState() == PlaybackState.STATE_PLAYING;
                    long pos = ps.getPosition();
                    if (playing && ps.getLastPositionUpdateTime() > 0) {
                        pos += (long) ((SystemClock.elapsedRealtime() - ps.getLastPositionUpdateTime()) * ps.getPlaybackSpeed());
                    }
                    o.put("playing", playing);
                    o.put("pos", pos);
                }
            }
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    @JavascriptInterface
    public boolean mediaCmd(String cmd) {
        MediaController c = controller();
        if (c == null) return false;
        MediaController.TransportControls t = c.getTransportControls();
        PlaybackState ps = c.getPlaybackState();
        switch (cmd) {
            case "toggle":
                if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) t.pause();
                else t.play();
                return true;
            case "next":
                t.skipToNext();
                return true;
            case "prev":
                t.skipToPrevious();
                return true;
            default:
                return false;
        }
    }

    @JavascriptInterface
    public void fetch(final String id, final String url) {
        new Thread(() -> {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                if (!url.startsWith("https://") && !url.startsWith("http://")) throw new Exception("bad scheme");
                String target = url;
                HttpURLConnection c = null;
                int code = 0;
                for (int hop = 0; hop < 4; hop++) {
                    c = (HttpURLConnection) new URL(target).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(12000);
                    c.setInstanceFollowRedirects(false);
                    boolean page = target.contains("bandcamp.com");
                    if (target.contains("youtube.com")) c.setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI");
                    c.setRequestProperty("User-Agent", page ? "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36" : "ghost-rack/0.2 (rss)");
                    c.setRequestProperty("Accept", page ? "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8" : "application/rss+xml, application/atom+xml, application/xml, text/xml, */*");
                    if (page) c.setRequestProperty("Accept-Language", "en");
                    code = c.getResponseCode();
                    if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                        target = new URL(new URL(target), c.getHeaderField("Location")).toString();
                        c.disconnect();
                        continue;
                    }
                    break;
                }
                o.put("status", code);
                InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                if (in != null) {
                    byte[] b = new byte[16384];
                    int n, total = 0;
                    while ((n = in.read(b)) > 0 && total < 6000000) {
                        bo.write(b, 0, n);
                        total += n;
                    }
                    in.close();
                }
                o.put("body", bo.toString("UTF-8"));
                o.put("ok", code >= 200 && code < 300);
            } catch (Exception e) {
                try {
                    o.put("ok", false);
                    o.put("error", String.valueOf(e.getMessage()));
                } catch (Exception ignored) {
                }
            }
            final String out = o.toString();
            act.runOnUiThread(() -> act.emit("fetch", out));
        }).start();
    }

    private boolean start(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
