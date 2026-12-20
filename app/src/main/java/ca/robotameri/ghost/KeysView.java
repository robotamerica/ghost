package ca.robotameri.ghost;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@SuppressLint("ViewConstructor")
class KeysView extends View {

    static final int CHAR = 0, SHIFT = 1, DEL = 2, SPACE = 3, ENTER = 4, PAGE = 5, ACTION = 6, MOD = 7;

    static final class Key {
        final String label, out, alts, act;
        final int type;
        final float w;
        final RectF r = new RectF();

        Key(int type, String label, String out, float w, String alts, String act) {
            this.type = type;
            this.label = label;
            this.out = out;
            this.w = w;
            this.alts = alts;
            this.act = act;
        }
    }

    private static Key ch(String c, String alts) {
        return new Key(CHAR, c, c, 1, alts, null);
    }

    private static Key fn(int type, String label, float w, String act) {
        return new Key(type, label, null, w, null, act);
    }

    private final GhostKeys ime;
    private final float dp;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Typeface face = Typeface.MONOSPACE;
    private final Handler h = new Handler(Looper.getMainLooper());

    private int bg = 0xff0c110b, scr = 0xff1a2418, ink = 0xfff5ecc2, dim = 0xff8f8b5c, acc = 0xffeeb480, plate = 0xff8a8534, pin = 0xff1f2a1d;

    String page = "abc";
    private final List<List<Key>> rows = new ArrayList<>();
    private boolean shift, caps, autoShift;
    boolean ctrl, alt, select;
    private long lastShiftAt;

    private static final int TOOLS = 0, SUGS = 1, VOICE = 2;
    private int strip = TOOLS;
    private static final String[] TOOL_IDS = {"nav", "clip", "snip", "jot", "mic", "hide"};
    private String[] sugLabels = {"", "", ""};
    private String[] sugValues = {null, null, null};
    private String voiceText = "";
    private float level;
    private String msg;
    private long msgUntil;

    private String panel;
    private final List<String> panelItems = new ArrayList<>();
    private final List<RectF> panelRects = new ArrayList<>();
    private final RectF panelClear = new RectF(), panelClose = new RectF();

    private Key down;
    private int downId = -1;
    private float downX, downY, lastDragX;
    private long downT;
    private boolean longShown, spaceDrag, delSwipe, stripDown;
    private final List<String> altList = new ArrayList<>();
    private int altSel;
    private final RectF altRect = new RectF();
    private final Runnable longPress = this::showAlts;
    private final Runnable repeatDel = new Runnable() {
        @Override
        public void run() {
            if (down != null && down.type == DEL && !delSwipe) {
                ime.onDelete();
                h.postDelayed(this, 55);
            }
        }
    };
    private final Runnable clearMsg = this::invalidate;

    private float stripH, rowH, numH;

    KeysView(GhostKeys ime) {
        super(ime);
        this.ime = ime;
        dp = getResources().getDisplayMetrics().density;
        try {
            face = Typeface.createFromAsset(ime.getAssets(), "www/fonts/unifont.otf");
        } catch (Exception ignored) {
        }
        p.setTypeface(face);
        setHapticFeedbackEnabled(true);
        build();
    }

    void start(String pg) {
        readTheme();
        shift = false;
        caps = false;
        ctrl = false;
        alt = false;
        select = false;
        panel = null;
        setPage(pg);
    }

    private void readTheme() {
        try {
            String js = ime.wall();
            if (js == null) return;
            JSONObject o = new JSONObject(js);
            bg = col(o, "bg", bg);
            scr = col(o, "scr", scr);
            ink = col(o, "ink", ink);
            dim = col(o, "dim", dim);
            acc = col(o, "acc", acc);
            plate = col(o, "plate", plate);
            pin = col(o, "pin", pin);
        } catch (Exception ignored) {
        }
    }

    private static int col(JSONObject o, String k, int d) {
        try {
            return Color.parseColor(o.getString(k).trim());
        } catch (Exception e) {
            return d;
        }
    }

    void setPage(String pg) {
        page = pg;
        build();
        requestLayout();
        invalidate();
    }

    private void build() {
        rows.clear();
        switch (page) {
            case "sym":
                rows.add(chars("1234567890", null));
                rows.add(chars("@#$%&-+()/", null));
                rows.add(withEnds(fn(PAGE, "=\\<", 1.5f, "sym2"), chars("*\"':;!?", null), fn(DEL, "⌫", 1.5f, null)));
                rows.add(bottom("abc", "abc"));
                break;
            case "sym2":
                rows.add(chars("~`|•√π÷×¶∆", null));
                rows.add(chars("£€¥^°={}\\_", null));
                rows.add(withEnds(fn(PAGE, "?123", 1.5f, "sym"), chars("¿¡<>[]©", null), fn(DEL, "⌫", 1.5f, null)));
                rows.add(bottom("abc", "abc"));
                break;
            case "nav": {
                float u = 10f / 7f;
                List<Key> r1 = new ArrayList<>();
                r1.add(new Key(ACTION, "esc", null, u, null, "esc"));
                r1.add(new Key(ACTION, "tab", null, u, null, "tab"));
                r1.add(new Key(MOD, "ctrl", null, u, null, "ctrl"));
                r1.add(new Key(MOD, "alt", null, u, null, "alt"));
                r1.add(new Key(ACTION, "home", null, u, null, "home"));
                r1.add(new Key(ACTION, "↑", null, u, null, "up"));
                r1.add(new Key(ACTION, "end", null, u, null, "end"));
                rows.add(r1);
                List<Key> r2 = new ArrayList<>();
                r2.add(new Key(MOD, "sel", null, u, null, "sel"));
                r2.add(new Key(ACTION, "copy", null, u, null, "copy"));
                r2.add(new Key(ACTION, "cut", null, u, null, "cut"));
                r2.add(new Key(ACTION, "paste", null, u, null, "paste"));
                r2.add(new Key(ACTION, "←", null, u, null, "left"));
                r2.add(new Key(ACTION, "↓", null, u, null, "down"));
                r2.add(new Key(ACTION, "→", null, u, null, "right"));
                rows.add(r2);
                List<Key> r3 = new ArrayList<>();
                r3.add(new Key(ACTION, "all", null, u, null, "all"));
                r3.add(new Key(ACTION, "undo", null, u, null, "undo"));
                r3.add(new Key(ACTION, "redo", null, u, null, "redo"));
                r3.add(new Key(CHAR, "|", "|", u, null, null));
                r3.add(new Key(CHAR, "~", "~", u, null, null));
                r3.add(new Key(CHAR, "/", "/", u, null, null));
                r3.add(new Key(DEL, "⌫", null, u, null, null));
                rows.add(r3);
                rows.add(bottom("abc", "abc"));
                break;
            }
            default:
                if (ime.numRow()) rows.add(chars("1234567890", null));
                rows.add(row(ch("q", "1"), ch("w", "2"), ch("e", "3éèêë€"), ch("r", "4"), ch("t", "5"), ch("y", "6ýÿ¥"), ch("u", "7úùûü"), ch("i", "8íìîï"), ch("o", "9óòôöõº"), ch("p", "0")));
                rows.add(row(ch("a", "áàâäãåæª@"), ch("s", "ß$§"), ch("d", null), ch("f", null), ch("g", null), ch("h", null), ch("j", null), ch("k", null), ch("l", null), ch("ñ", null)));
                rows.add(withEnds(fn(SHIFT, "⇧", 1.5f, null), list(ch("z", null), ch("x", null), ch("c", "ç©"), ch("v", null), ch("b", null), ch("n", "ñ"), ch("m", null)), fn(DEL, "⌫", 1.5f, null)));
                rows.add(bottom("?123", "sym"));
                break;
        }
    }

    private static List<Key> list(Key... ks) {
        List<Key> l = new ArrayList<>();
        for (Key k : ks) l.add(k);
        return l;
    }

    private static List<Key> row(Key... ks) {
        return list(ks);
    }

    private static List<Key> chars(String s, String alts) {
        List<Key> l = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            String c = new String(Character.toChars(cp));
            l.add(ch(c, alts));
            i += Character.charCount(cp);
        }
        return l;
    }

    private static List<Key> withEnds(Key a, List<Key> mid, Key b) {
        List<Key> l = new ArrayList<>();
        l.add(a);
        l.addAll(mid);
        l.add(b);
        return l;
    }

    private List<Key> bottom(String pageLabel, String pageAct) {
        List<Key> l = new ArrayList<>();
        l.add(fn(PAGE, pageLabel, 1.5f, pageAct));
        l.add(ch(",", "'\";:-_"));
        l.add(new Key(SPACE, "ghost keys", " ", 5f, null, null));
        l.add(ch(".", "…?!¿¡;:"));
        l.add(fn(ENTER, "⏎", 1.5f, null));
        return l;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float s = Math.max(0.8f, Math.min(1.3f, ime.scale()));
        stripH = 44 * dp;
        rowH = 54 * dp * s;
        numH = 42 * dp * s;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        if (dm.widthPixels > dm.heightPixels) {
            float fit = Math.min(1f, dm.heightPixels * 0.5f / (stripH + 4 * rowH + numH + 8 * dp));
            stripH *= fit;
            rowH *= fit;
            numH *= fit;
        }
        boolean hasNum = page.equals("abc") && ime.numRow();
        float total = stripH + (rows.size() - (hasNum ? 1 : 0)) * rowH + (hasNum ? numH : 0) + 8 * dp;
        setMeasuredDimension(MeasureSpec.getSize(wSpec), (int) total);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        layoutKeys();
    }

    private void layoutKeys() {
        float w = getWidth();
        float y = stripH;
        boolean hasNum = page.equals("abc") && ime.numRow();
        for (int ri = 0; ri < rows.size(); ri++) {
            List<Key> row = rows.get(ri);
            float rh = hasNum && ri == 0 ? numH : rowH;
            float units = 0;
            for (Key k : row) units += k.w;
            float unit = w / Math.max(10f, units);
            float x = (w - unit * units) / 2f;
            for (Key k : row) {
                k.r.set(x, y, x + unit * k.w, y + rh);
                x += unit * k.w;
            }
            y += rh;
        }
    }

    void setAutoShift(boolean on) {
        autoShift = on;
        invalidate();
    }

    private boolean upper() {
        return caps || shift || autoShift;
    }

    void clearMods() {
        ctrl = false;
        alt = false;
        invalidate();
    }

    void flash(String m) {
        msg = m;
        msgUntil = SystemClock.uptimeMillis() + 1800;
        invalidate();
        h.removeCallbacks(clearMsg);
        h.postDelayed(clearMsg, 1850);
    }

    void showTools() {
        strip = TOOLS;
        invalidate();
    }

    void showSugs(String[] labels, String[] values) {
        strip = SUGS;
        sugLabels = labels;
        sugValues = values == null ? new String[]{null, null, null} : values;
        invalidate();
    }

    void setVoice(String t) {
        strip = VOICE;
        voiceText = t == null ? "" : t;
        invalidate();
    }

    void setLevel(float rms) {
        level = Math.max(0, Math.min(1, (rms + 2) / 12f));
        invalidate();
    }

    void openPanel(String kind, List<String> items) {
        if (kind.equals(panel)) {
            closePanel();
            return;
        }
        panel = kind;
        panelItems.clear();
        panelItems.addAll(items);
        invalidate();
    }

    void closePanel() {
        panel = null;
        invalidate();
    }

    private int alpha(int c, int a) {
        return (c & 0x00ffffff) | (a << 24);
    }

    private int mix(int a, int b, float t) {
        int r = (int) (Color.red(a) * (1 - t) + Color.red(b) * t);
        int g = (int) (Color.green(a) * (1 - t) + Color.green(b) * t);
        int bl = (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t);
        return Color.rgb(r, g, bl);
    }

    private void text(Canvas c, String s, float cx, float cy, float size, int color) {
        p.setTextSize(size);
        p.setColor(color);
        p.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, p);
    }

    private String clip(String s, float max, float size) {
        p.setTextSize(size);
        if (p.measureText(s) <= max) return s;
        int n = s.length();
        while (n > 1 && p.measureText(s, 0, n) + p.measureText("…") > max) n--;
        return s.substring(0, n) + "…";
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), ht = getHeight();
        c.drawColor(bg);
        drawStrip(c, w);
        if (panel != null) {
            drawPanel(c, w, ht);
            return;
        }
        int keyFill = mix(scr, plate, 0.12f);
        int fnFill = plate;
        float inset = 3 * dp, bevel = 3 * dp;
        for (List<Key> row : rows) {
            for (Key k : row) {
                boolean fnKey = k.type != CHAR;
                boolean pressed = k == down && !spaceDrag;
                float off = pressed ? 2 * dp : 0;
                RectF r = new RectF(k.r.left + inset, k.r.top + inset + off, k.r.right - inset, k.r.bottom - inset);
                p.setStyle(Paint.Style.FILL);
                p.setColor(mix(fnKey ? fnFill : keyFill, Color.BLACK, 0.35f));
                c.drawRect(r.left, r.top + bevel, r.right, r.bottom + (pressed ? 0 : bevel), p);
                p.setColor(pressed ? mix(fnKey ? fnFill : keyFill, Color.WHITE, 0.12f) : (fnKey ? fnFill : keyFill));
                c.drawRect(r.left, r.top, r.right, r.bottom, p);
                p.setColor(alpha(Color.WHITE, 22));
                c.drawRect(r.left, r.top, r.right, r.top + 1 * dp, p);
                int fg = fnKey ? pin : ink;
                String label = k.label;
                if (k.type == CHAR && upper()) label = label.toUpperCase(Locale.ROOT);
                if (k.type == ENTER) label = ime.enterLabel();
                float size = k.type == CHAR ? 22 * dp : k.type == SPACE ? 12 * dp : 14 * dp;
                if (k.type == SPACE) {
                    text(c, label, r.centerX(), r.centerY(), size, alpha(pin, 150));
                } else {
                    text(c, label, r.centerX(), r.centerY(), size, fg);
                }
                if (k.alts != null && !k.alts.isEmpty() && k.type == CHAR) {
                    p.setTextAlign(Paint.Align.RIGHT);
                    p.setTextSize(9 * dp);
                    p.setColor(dim);
                    c.drawText(k.alts.substring(0, 1), r.right - 4 * dp, r.top + 11 * dp, p);
                }
                boolean led = (k.type == SHIFT && (shift || caps || autoShift))
                        || (k.type == MOD && (("ctrl".equals(k.act) && ctrl) || ("alt".equals(k.act) && alt) || ("sel".equals(k.act) && select)));
                if (k.type == SHIFT || k.type == MOD) {
                    p.setColor(led ? (caps && k.type == SHIFT ? acc : alpha(acc, caps || k.type == MOD ? 255 : 170)) : alpha(Color.BLACK, 90));
                    c.drawRect(r.left + 5 * dp, r.top + 5 * dp, r.left + 10 * dp, r.top + 10 * dp, p);
                }
            }
        }
        if (down != null && down.type == CHAR && !longShown) {
            RectF r = down.r;
            float bw = Math.max(r.width(), 46 * dp), bh = 58 * dp;
            float left = Math.max(2 * dp, Math.min(w - bw - 2 * dp, r.centerX() - bw / 2));
            float top = r.top - bh - 4 * dp;
            if (top < 0) top = 0;
            p.setColor(plate);
            c.drawRect(left - 2 * dp, top - 2 * dp, left + bw + 2 * dp, top + bh + 2 * dp, p);
            p.setColor(scr);
            c.drawRect(left, top, left + bw, top + bh, p);
            String l = upper() ? down.label.toUpperCase(Locale.ROOT) : down.label;
            text(c, l, left + bw / 2, top + bh / 2, 30 * dp, acc);
        }
        if (longShown && !altList.isEmpty()) {
            p.setColor(plate);
            c.drawRect(altRect.left - 2 * dp, altRect.top - 2 * dp, altRect.right + 2 * dp, altRect.bottom + 2 * dp, p);
            p.setColor(scr);
            c.drawRect(altRect, p);
            float cw = altRect.width() / altList.size();
            for (int i = 0; i < altList.size(); i++) {
                float x = altRect.left + i * cw;
                if (i == altSel) {
                    p.setColor(acc);
                    c.drawRect(x, altRect.top, x + cw, altRect.bottom, p);
                }
                String a = upper() ? altList.get(i).toUpperCase(Locale.ROOT) : altList.get(i);
                text(c, a, x + cw / 2, altRect.centerY(), 22 * dp, i == altSel ? scr : ink);
            }
        }
    }

    private void drawStrip(Canvas c, float w) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(scr);
        c.drawRect(0, 0, w, stripH, p);
        p.setColor(alpha(Color.BLACK, 55));
        for (float y = 0; y < stripH; y += 3 * dp) c.drawRect(0, y, w, y + 1, p);
        p.setColor(plate);
        c.drawRect(0, stripH - 2 * dp, w, stripH, p);
        float cy = stripH / 2 - 1 * dp;
        if (msg != null && SystemClock.uptimeMillis() < msgUntil) {
            text(c, msg, w / 2, cy, 15 * dp, acc);
            return;
        }
        if (strip == VOICE) {
            p.setColor(acc);
            c.drawRect(12 * dp, cy - 5 * dp, 22 * dp, cy + 5 * dp, p);
            for (int i = 0; i < 8; i++) {
                float bh = (4 + 14 * level * (0.5f + 0.5f * (float) Math.abs(Math.sin(SystemClock.uptimeMillis() / 90.0 + i)))) * dp;
                p.setColor(i < level * 8 ? acc : dim);
                c.drawRect(30 * dp + i * 6 * dp, cy - bh / 2, 34 * dp + i * 6 * dp, cy + bh / 2, p);
            }
            String t = voiceText.isEmpty() ? "listening · " + ime.voiceLang().substring(0, 2) + " · tap to stop" : voiceText;
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize(15 * dp);
            p.setColor(ink);
            String shown = t;
            float max = w - 90 * dp;
            while (shown.length() > 1 && p.measureText(shown) > max) shown = shown.substring(1);
            Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText(shown, 84 * dp, cy - (fm.ascent + fm.descent) / 2f, p);
            if (ime.listening) postInvalidateDelayed(80);
            return;
        }
        if (strip == SUGS) {
            float cw = w / 3f;
            for (int i = 0; i < 3; i++) {
                String s = sugLabels[i] == null ? "" : sugLabels[i];
                if (s.isEmpty()) continue;
                boolean mid = i == 1;
                text(c, clip(s, cw - 12 * dp, mid ? 17 * dp : 15 * dp), cw * i + cw / 2, cy, mid ? 17 * dp : 15 * dp, mid ? acc : ink);
                if (mid) {
                    p.setColor(alpha(acc, 140));
                    c.drawRect(cw + 14 * dp, stripH - 6 * dp, 2 * cw - 14 * dp, stripH - 4 * dp, p);
                }
            }
            p.setColor(alpha(dim, 120));
            c.drawRect(w / 3f, 12 * dp, w / 3f + 1, stripH - 12 * dp, p);
            c.drawRect(2 * w / 3f, 12 * dp, 2 * w / 3f + 1, stripH - 12 * dp, p);
            return;
        }
        float cw = w / TOOL_IDS.length;
        for (int i = 0; i < TOOL_IDS.length; i++) {
            String id = TOOL_IDS[i];
            String label = id.equals("mic") ? "mic·" + ime.voiceLang().substring(0, 2) : id.equals("hide") ? "▾" : id;
            boolean on = (id.equals("nav") && page.equals("nav")) || id.equals(panel);
            if (on) {
                p.setColor(acc);
                c.drawRect(cw * i + 6 * dp, 8 * dp, cw * (i + 1) - 6 * dp, stripH - 10 * dp, p);
            }
            text(c, label, cw * i + cw / 2, cy, 14 * dp, on ? scr : dim);
        }
    }

    private void drawPanel(Canvas c, float w, float ht) {
        float top = stripH + 4 * dp;
        p.setColor(scr);
        c.drawRect(0, top, w, ht, p);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(12 * dp);
        p.setColor(acc);
        Paint.FontMetrics fm = p.getFontMetrics();
        float hy = top + 18 * dp;
        c.drawText("// " + (panel.equals("clip") ? "clipboard" : "snippets"), 12 * dp, hy - (fm.ascent + fm.descent) / 2, p);
        panelClose.set(w - 60 * dp, top, w, top + 36 * dp);
        text(c, "×", panelClose.centerX(), hy, 18 * dp, ink);
        if (panel.equals("clip")) {
            panelClear.set(w - 140 * dp, top, w - 64 * dp, top + 36 * dp);
            text(c, "clear", panelClear.centerX(), hy, 12 * dp, dim);
        } else panelClear.setEmpty();
        panelRects.clear();
        float y = top + 38 * dp, rh = 44 * dp, colW = w / 2f;
        int cols = 2, i = 0;
        if (panelItems.isEmpty()) {
            text(c, panel.equals("clip") ? "copy something. it lands here." : "add snippets in the ghost terminal: snip ;key text", w / 2, y + 30 * dp, 13 * dp, dim);
        }
        for (String item : panelItems) {
            int col = i % cols;
            float x = col * colW;
            if (y + rh > ht) break;
            RectF r = new RectF(x + 4 * dp, y + 2 * dp, x + colW - 4 * dp, y + rh - 2 * dp);
            panelRects.add(r);
            p.setColor(mix(scr, plate, 0.15f));
            c.drawRect(r, p);
            String label = panel.equals("clip") ? item.replace('\n', ' ') : item + "  " + ime.snipPreview(item).replace('\n', ' ');
            p.setTextAlign(Paint.Align.LEFT);
            String shown = clip(label, r.width() - 16 * dp, 14 * dp);
            p.setColor(panel.equals("snip") ? acc : ink);
            Paint.FontMetrics f2 = p.getFontMetrics();
            c.drawText(shown, r.left + 8 * dp, r.centerY() - (f2.ascent + f2.descent) / 2, p);
            i++;
            if (col == cols - 1) y += rh;
        }
    }

    private Key keyAt(float x, float y) {
        for (List<Key> row : rows)
            for (Key k : row)
                if (k.r.contains(x, y)) return k;
        Key best = null;
        float bd = Float.MAX_VALUE;
        for (List<Key> row : rows)
            for (Key k : row) {
                float dx = Math.max(0, Math.max(k.r.left - x, x - k.r.right)), dy = Math.max(0, Math.max(k.r.top - y, y - k.r.bottom));
                float d = dx * dx + dy * dy;
                if (d < bd) {
                    bd = d;
                    best = k;
                }
            }
        return bd < (24 * dp) * (24 * dp) ? best : null;
    }

    private void buzz() {
        if (ime.haptic()) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        int idx = e.getActionIndex();
        switch (a) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = e.getX(idx), y = e.getY(idx);
                if (down != null) {
                    release(false);
                }
                if (y < stripH) {
                    stripDown = true;
                    downX = x;
                    downT = SystemClock.uptimeMillis();
                    return true;
                }
                if (panel != null) {
                    downX = x;
                    downY = y;
                    downId = e.getPointerId(idx);
                    return true;
                }
                Key k = keyAt(x, y);
                if (k == null) return true;
                down = k;
                downId = e.getPointerId(idx);
                downX = x;
                downY = y;
                lastDragX = x;
                downT = SystemClock.uptimeMillis();
                longShown = false;
                spaceDrag = false;
                delSwipe = false;
                buzz();
                if (k.type == DEL) {
                    ime.onDelete();
                    h.postDelayed(repeatDel, 420);
                } else if (k.type == SHIFT) {
                    long t = SystemClock.uptimeMillis();
                    if (caps) {
                        caps = false;
                        shift = false;
                        autoShift = false;
                    } else if ((shift || autoShift) && t - lastShiftAt < 320) {
                        caps = true;
                    } else if (shift || autoShift) {
                        shift = false;
                        autoShift = false;
                    } else {
                        shift = true;
                    }
                    lastShiftAt = t;
                } else if (k.alts != null && !k.alts.isEmpty()) {
                    h.postDelayed(longPress, 330);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (down == null) return true;
                int pi = e.findPointerIndex(downId);
                if (pi < 0) return true;
                float x = e.getX(pi);
                if (longShown) {
                    float cw = altRect.width() / Math.max(1, altList.size());
                    altSel = Math.max(0, Math.min(altList.size() - 1, (int) ((x - altRect.left) / cw)));
                    invalidate();
                } else if (down.type == SPACE) {
                    if (!spaceDrag && Math.abs(x - downX) > 14 * dp) {
                        spaceDrag = true;
                        lastDragX = x;
                    }
                    if (spaceDrag) {
                        float step = 11 * dp;
                        int n = (int) ((x - lastDragX) / step);
                        if (n != 0) {
                            ime.moveCursor(n);
                            lastDragX += n * step;
                            buzz();
                        }
                    }
                } else if (down.type == DEL) {
                    if (!delSwipe && downX - x > 42 * dp) {
                        delSwipe = true;
                        h.removeCallbacks(repeatDel);
                        invalidate();
                    }
                } else if (Math.abs(x - downX) > 20 * dp || Math.abs(e.getY(pi) - downY) > 30 * dp) {
                    if (!down.r.contains(x, e.getY(pi))) {
                        Key k = keyAt(x, e.getY(pi));
                        if (k != null && k.type == CHAR && down.type == CHAR) {
                            h.removeCallbacks(longPress);
                            down = k;
                            downX = x;
                            downY = e.getY(pi);
                            if (k.alts != null && !k.alts.isEmpty()) h.postDelayed(longPress, 330);
                            invalidate();
                        }
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                float x = e.getX(idx), y = e.getY(idx);
                if (stripDown) {
                    stripDown = false;
                    stripTap(x, SystemClock.uptimeMillis() - downT > 450);
                    return true;
                }
                if (panel != null) {
                    panelTap(x, y);
                    return true;
                }
                if (down != null && e.getPointerId(idx) == downId) release(true);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                h.removeCallbacks(longPress);
                h.removeCallbacks(repeatDel);
                down = null;
                longShown = false;
                stripDown = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void release(boolean normal) {
        Key k = down;
        h.removeCallbacks(longPress);
        h.removeCallbacks(repeatDel);
        down = null;
        if (k == null) return;
        if (longShown) {
            longShown = false;
            if (altSel >= 0 && altSel < altList.size()) emitChar(altList.get(altSel));
        } else if (k.type == SPACE) {
            if (!spaceDrag) ime.onText(" ");
            spaceDrag = false;
        } else if (k.type == DEL) {
            if (delSwipe) ime.deleteWord();
            delSwipe = false;
        } else if (k.type == CHAR) {
            emitChar(k.out);
        } else if (k.type == ENTER) {
            ime.onEnter();
        } else if (k.type == PAGE) {
            setPage(k.act);
        } else if (k.type == MOD) {
            if ("ctrl".equals(k.act)) ctrl = !ctrl;
            else if ("alt".equals(k.act)) alt = !alt;
            else if ("sel".equals(k.act)) select = !select;
        } else if (k.type == ACTION) {
            ime.action(k.act);
        }
        invalidate();
    }

    private void emitChar(String s) {
        String out = upper() ? s.toUpperCase(Locale.ROOT) : s;
        ime.onText(out);
        if (shift && !caps) shift = false;
        invalidate();
    }

    private void showAlts() {
        if (down == null || down.alts == null) return;
        altList.clear();
        String base = down.out;
        altList.add(base);
        String al = down.alts;
        int i = 0;
        while (i < al.length()) {
            int cp = al.codePointAt(i);
            altList.add(new String(Character.toChars(cp)));
            i += Character.charCount(cp);
        }
        float cw = 40 * dp, wTot = cw * altList.size();
        float left = Math.max(2 * dp, Math.min(getWidth() - wTot - 2 * dp, down.r.centerX() - cw / 2));
        float top = Math.max(stripH, down.r.top - 56 * dp);
        altRect.set(left, top, left + wTot, top + 50 * dp);
        altSel = altList.size() > 1 ? 1 : 0;
        longShown = true;
        buzz();
        invalidate();
    }

    private void stripTap(float x, boolean longPress) {
        float w = getWidth();
        if (msg != null && SystemClock.uptimeMillis() < msgUntil) {
            msgUntil = 0;
            invalidate();
            return;
        }
        if (strip == VOICE) {
            ime.stopVoice();
            return;
        }
        if (strip == SUGS) {
            int i = Math.max(0, Math.min(2, (int) (x / (w / 3f))));
            String v = sugValues[i];
            if (v != null && !v.isEmpty()) {
                buzz();
                ime.pick(v);
            }
            return;
        }
        int i = Math.max(0, Math.min(TOOL_IDS.length - 1, (int) (x / (w / TOOL_IDS.length))));
        buzz();
        if (TOOL_IDS[i].equals("mic") && longPress) ime.toggleVoiceLang();
        else ime.tool(TOOL_IDS[i]);
        invalidate();
    }

    private void panelTap(float x, float y) {
        if (panelClose.contains(x, y)) {
            closePanel();
            return;
        }
        if (!panelClear.isEmpty() && panelClear.contains(x, y)) {
            ime.clearClips();
            return;
        }
        for (int i = 0; i < panelRects.size(); i++) {
            if (panelRects.get(i).contains(x, y)) {
                buzz();
                ime.panelPick(panel, panelItems.get(i));
                return;
            }
        }
    }
}
