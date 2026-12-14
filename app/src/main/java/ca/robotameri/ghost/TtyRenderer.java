package ca.robotameri.ghost;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

class TtyRenderer {

    private static final String GLYPHS = "ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄ0123456789:/=+*<>{}░▒";
    private static final String[] GHOST = {"......XXXX......", "....XXXXXXXX....", "...XXXXXXXXXX...", "..XXXXXXXXXXXX..", "..XXXXXXXXXXXX..", "..XXXXXXXXXXXX..",
            ".XXXXXXXXXXXXXX.", "XXXXXXXXXXXXXXXX", "XX.XXXXXXXXXX.XX", "...XXXXXXXXXX...", "..XXXXXXXXXXXX..", "..XXXXXXXXXXXXX.", ".XXXXXXXXXXXXXX."};
    private static final String[][] HEM = {{".XXXXXXXXXXXXXX.", ".XX.XXXX.XXX.XX.", ".X...XX...X...X."}, {".XXXXXXXXXXXXXX.", "..XXX.XXX.XXXX..", "..X...X...X..X.."}};

    private final Context ctx;
    private final Paint p = new Paint();
    private final Random rnd = new Random();
    private Typeface face = Typeface.MONOSPACE;

    private int bg = 0xff0c110b, scr = 0xff1a2418, ink = 0xfff5ecc2, dim = 0xff8f8b5c, acc = 0xffeeb480, plate = 0xff8a8534, pin = 0xff1f2a1d;
    private String user = "km.nada", host = "robotamerica", theme = "wada310", now = "", jot = "";
    private final List<String> mantras = new ArrayList<>(), feeds = new ArrayList<>(), todo = new ArrayList<>();

    private static final class Line {
        final String text;
        final int kind;
        final int ghost;

        Line(String t, int k) {
            this(t, k, -1);
        }

        Line(String t, int k, int g) {
            text = t;
            kind = k;
            ghost = g;
        }
    }

    private static final class Step {
        final String cmd;
        final List<Line> out = new ArrayList<>();

        Step(String c) {
            cmd = c;
        }

        Step o(String t, int k) {
            out.add(new Line(t, k));
            return this;
        }

        Step g(String t, int k, int row) {
            out.add(new Line(t, k, row));
            return this;
        }
    }

    private static final int PROMPT = 0, INK = 1, DIM = 2, ACC = 3;

    private final List<Line> lines = new ArrayList<>();
    private List<Step> steps = new ArrayList<>();
    private int cycle = 0, stepIdx = 0, charIdx = 0, outIdx = 0, phase = 0;
    private long nextAt = 0;

    private int w = 1, h = 1, cols = 1;
    private float[] drops = new float[0];
    private float fs = 24, rfs = 20;

    TtyRenderer(Context c) {
        ctx = c;
        try {
            face = Typeface.createFromAsset(c.getAssets(), "www/fonts/unifont.otf");
        } catch (Exception ignored) {
        }
        p.setTypeface(face);
        p.setAntiAlias(false);
        reload();
    }

    void reload() {
        mantras.clear();
        feeds.clear();
        todo.clear();
        try {
            String js = ctx.getSharedPreferences("ghost", 0).getString("wall", null);
            if (js != null) {
                JSONObject o = new JSONObject(js);
                bg = col(o, "bg", bg);
                scr = col(o, "scr", scr);
                ink = col(o, "ink", ink);
                dim = col(o, "dim", dim);
                acc = col(o, "acc", acc);
                plate = col(o, "plate", plate);
                pin = col(o, "pin", pin);
                user = o.optString("user", user);
                host = o.optString("host", host);
                theme = o.optString("theme", theme);
                now = o.optString("now", "");
                jot = o.optString("jot", "");
                arr(o.optJSONArray("mantras"), mantras);
                arr(o.optJSONArray("feeds"), feeds);
                arr(o.optJSONArray("todo"), todo);
            }
        } catch (Exception ignored) {
        }
        if (mantras.isEmpty()) mantras.add("tend, don't optimize.");
    }

    private static int col(JSONObject o, String k, int d) {
        try {
            return Color.parseColor(o.getString(k).trim());
        } catch (Exception e) {
            return d;
        }
    }

    private static void arr(JSONArray a, List<String> into) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) into.add(a.optString(i));
    }

    void size(int width, int height) {
        w = Math.max(1, width);
        h = Math.max(1, height);
        float unit = Math.max(16f, Math.round(w / 30f / 8f) * 8f);
        fs = unit;
        rfs = Math.max(16f, Math.round(w / 40f / 8f) * 8f);
        cols = (int) Math.ceil(w / rfs);
        drops = new float[cols];
        for (int i = 0; i < cols; i++) drops[i] = -rnd.nextInt(60);
        lines.clear();
        startCycle();
    }

    private String hm(Date d) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(d);
    }

    private int[] battery() {
        try {
            Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b == null) return new int[]{-1, 0};
            int lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            return new int[]{lvl * 100 / Math.max(1, sc), b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10};
        } catch (Exception e) {
            return new int[]{-1, 0};
        }
    }

    private void startCycle() {
        reload();
        steps = new ArrayList<>();
        Date d = new Date();
        int[] bat = battery();
        String mantra = mantras.get(rnd.nextInt(mantras.size()));
        switch (cycle % 3) {
            case 0: {
                Step s = new Step("neofetch");
                String[] info = {user + "@" + host, "os      android · ghost", "theme   " + theme,
                        "battery " + (bat[0] < 0 ? "--" : bat[0] + "%") + "  " + bat[1] + "°",
                        "uptime  " + (SystemClock.elapsedRealtime() / 3600000) + "h", "time    " + hm(d)};
                for (int i = 0; i < info.length; i++) s.g(info[i], i == 0 ? ACC : INK, i);
                steps.add(s);
                steps.add(new Step("fortune").o(mantra, ACC));
                break;
            }
            case 1: {
                Step s = new Step("cat ~/now");
                s.o(now.isEmpty() ? "(nothing set. one thing at a time.)" : now, now.isEmpty() ? DIM : INK);
                steps.add(s);
                Step t = new Step("todo --open");
                if (todo.isEmpty()) t.o("clear.", DIM);
                for (String x : todo) t.o("▢ " + x, INK);
                steps.add(t);
                if (!jot.isEmpty()) steps.add(new Step("tail -1 jots").o("▓. " + jot, DIM));
                break;
            }
            default: {
                Step f = new Step("feed news -n 3");
                if (feeds.isEmpty()) f.o("quiet channel.", DIM);
                for (String x : feeds) f.o("› " + x, INK);
                steps.add(f);
                steps.add(new Step("date").o(new SimpleDateFormat("EEE d MMM yyyy · HH:mm", Locale.US).format(d).toLowerCase(Locale.US), DIM));
                steps.add(new Step("lock --soft").o("▓ session held. touch to resume.", ACC));
                break;
            }
        }
        cycle++;
        stepIdx = 0;
        charIdx = 0;
        outIdx = 0;
        phase = 0;
        nextAt = SystemClock.uptimeMillis() + 600;
    }

    private void advance(long t) {
        if (t < nextAt) return;
        if (stepIdx >= steps.size()) {
            lines.clear();
            startCycle();
            return;
        }
        Step s = steps.get(stepIdx);
        if (phase == 0) {
            charIdx++;
            if (charIdx >= s.cmd.length()) {
                lines.add(new Line(s.cmd, PROMPT));
                phase = 1;
                outIdx = 0;
                nextAt = t + 220;
            } else {
                nextAt = t + 55 + rnd.nextInt(70);
            }
        } else if (phase == 1) {
            if (outIdx < s.out.size()) {
                lines.add(s.out.get(outIdx++));
                nextAt = t + 70;
            } else {
                phase = 2;
                nextAt = t + 1600;
            }
        } else {
            stepIdx++;
            charIdx = 0;
            phase = 0;
            nextAt = stepIdx >= steps.size() ? t + 7000 : t + 400;
        }
    }

    private static int alpha(int c, int a) {
        return (c & 0x00ffffff) | (a << 24);
    }

    long draw(Canvas c) {
        long t = SystemClock.uptimeMillis();
        advance(t);
        c.drawColor(bg);

        p.setTextSize(rfs);
        for (int i = 0; i < cols; i++) {
            float y = drops[i] * rfs;
            if (y > 0) {
                p.setColor(alpha(rnd.nextInt(18) == 0 ? ink : dim, 70));
                c.drawText(String.valueOf(GLYPHS.charAt(rnd.nextInt(GLYPHS.length()))), i * rfs, y, p);
            }
            if (y > h && rnd.nextInt(40) == 0) drops[i] = 0;
            else drops[i] += 0.5f;
        }

        float L = w * 0.06f, R = w * 0.94f, T = h * 0.33f, B = h * 0.64f, bar = fs * 1.6f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(plate);
        c.drawRect(L - 6, T - 6, R + 6, B + 6, p);
        p.setColor(scr);
        c.drawRect(L + 6, T + bar, R - 6, B - 6, p);
        p.setColor(alpha(0, 60));
        for (float y = T + bar; y < B - 6; y += 3) c.drawRect(L + 6, y, R - 6, y + 1, p);

        p.setColor(pin);
        p.setTextSize(Math.max(16, fs * 0.66f));
        c.drawText("TTY0 · GHOST · LOCKED", L + fs * 1.4f, T + bar * 0.66f, p);
        p.setColor(alpha(pin, 160));
        c.drawCircle(L + fs * 0.6f, T + bar * 0.5f, fs * 0.22f, p);
        c.drawCircle(R - fs * 0.6f, T + bar * 0.5f, fs * 0.22f, p);
        p.setColor((t / 600) % 2 == 0 ? acc : alpha(acc, 90));
        c.drawRect(R - fs * 1.6f, T + bar * 0.38f, R - fs * 1.2f, T + bar * 0.62f, p);

        p.setTextSize(fs);
        float lh = fs * 1.2f, x0 = L + fs * 0.7f, top = T + bar + fs * 1.2f;
        int maxLines = (int) ((B - 6 - top) / lh);
        String prompt = "km@ghost:~$ ";
        float pw = p.measureText(prompt);
        List<Line> show = new ArrayList<>(lines);
        boolean typing = stepIdx < steps.size() && phase == 0;
        int start = Math.max(0, show.size() - (maxLines - 1));
        float y = top;
        for (int i = start; i < show.size(); i++) {
            Line ln = show.get(i);
            if (ln.kind == PROMPT) {
                p.setColor(acc);
                c.drawText(prompt, x0, y, p);
                p.setColor(ink);
                c.drawText(ln.text, x0 + pw, y, p);
            } else if (ln.ghost >= 0) {
                float px = lh / 3.2f, gx = x0 + 16 * px + fs * 0.6f;
                if (ln.ghost < 5) drawGhostRows(c, ln.ghost, x0, y - fs * 0.85f, px, t);
                p.setColor(ln.kind == DIM ? dim : ln.kind == ACC ? acc : ink);
                c.drawText(clip(ln.text, R - 6 - gx), gx, y, p);
            } else {
                p.setColor(ln.kind == DIM ? dim : ln.kind == ACC ? acc : ink);
                c.drawText(clip(ln.text, R - 6 - x0), x0, y, p);
            }
            y += lh;
        }
        p.setColor(acc);
        c.drawText(prompt, x0, y, p);
        String partial = typing ? steps.get(stepIdx).cmd.substring(0, Math.min(charIdx, steps.get(stepIdx).cmd.length())) : "";
        p.setColor(ink);
        c.drawText(partial, x0 + pw, y, p);
        if ((t / 500) % 2 == 0 || typing) {
            float cx = x0 + pw + p.measureText(partial);
            p.setColor(acc);
            c.drawRect(cx, y - fs * 0.8f, cx + fs * 0.5f, y + fs * 0.15f, p);
        }

        int[] bat = battery();
        p.setTextSize(Math.max(16, fs * 0.66f));
        p.setColor(dim);
        String foot = "// " + hm(new Date()) + " · " + (bat[0] < 0 ? "--" : bat[0] + "%") + " · " + theme;
        c.drawText(foot, L, B + fs * 1.4f, p);

        return 66;
    }

    private void drawGhostRows(Canvas c, int line, float x, float top, float px, long t) {
        float start = line * 3.2f, end = (line + 1) * 3.2f;
        String[] hem = HEM[(int) ((t / 250) % 2)];
        boolean blink = (t / 120) % 30 == 0;
        int look = (int) ((t / 1200) % 4) == 1 ? 1 : (int) ((t / 1200) % 4) == 3 ? -1 : 0;
        for (int r = (int) Math.ceil(start - 0.001f); r < end && r < 16; r++) {
            String row = r < GHOST.length ? GHOST[r] : hem[r - GHOST.length];
            float yy = top + (r - start) * px;
            p.setColor(acc);
            for (int k = 0; k < 16; k++) if (row.charAt(k) == 'X') c.drawRect(x + k * px, yy, x + (k + 1) * px + 0.5f, yy + px + 0.5f, p);
            if ((r == 4 && !blink) || r == 5) {
                p.setColor(scr);
                for (int ex : new int[]{5, 9}) c.drawRect(x + (ex + look) * px, yy, x + (ex + look + 2) * px, yy + px + 0.5f, p);
            }
        }
    }

    private String clip(String s, float max) {
        if (p.measureText(s) <= max) return s;
        int n = s.length();
        while (n > 1 && p.measureText(s, 0, n) + p.measureText("…") > max) n--;
        return s.substring(0, n) + "…";
    }
}
