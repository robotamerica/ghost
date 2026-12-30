package ca.robotameri.ghost;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import java.util.HashSet;
import java.util.Set;

public class GhostHotkeys extends AccessibilityService {

    static boolean live;
    static String last = "nothing yet";

    private final Set<Integer> held = new HashSet<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onServiceConnected() {
        live = true;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        live = false;
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_UP) return held.remove(code);
        if ((e.isAltPressed() || e.isCtrlPressed() || e.isMetaPressed()) && !KeyEvent.isModifierKey(code)) {
            last = (e.isMetaPressed() ? "meta+" : "") + (e.isCtrlPressed() ? "ctrl+" : "")
                    + (e.isAltPressed() ? (e.getMetaState() & KeyEvent.META_ALT_LEFT_ON) != 0 ? "left alt+" : "right alt+" : "")
                    + KeyEvent.keyCodeToString(code).replace("KEYCODE_", "").toLowerCase(java.util.Locale.ROOT);
        }
        if ((e.getMetaState() & KeyEvent.META_ALT_LEFT_ON) == 0 || e.isMetaPressed()) return false;
        String combo = combo(e);
        if (combo == null) return false;
        int display = Bridge.external(this);
        if (display == Display.DEFAULT_DISPLAY) return false;
        held.add(code);
        if (e.getRepeatCount() == 0) run(combo, display);
        return true;
    }

    private static String combo(KeyEvent e) {
        int code = e.getKeyCode();
        boolean ctrl = e.isCtrlPressed(), shift = e.isShiftPressed();
        if (ctrl) return !shift && code >= KeyEvent.KEYCODE_1 && code <= KeyEvent.KEYCODE_9
                ? "ctrl+alt+" + (code - KeyEvent.KEYCODE_0) : null;
        String key = null;
        if (code >= KeyEvent.KEYCODE_1 && code <= KeyEvent.KEYCODE_5) key = String.valueOf(code - KeyEvent.KEYCODE_0);
        else if (code == KeyEvent.KEYCODE_ENTER) key = "enter";
        else if (code == KeyEvent.KEYCODE_SPACE) key = "space";
        else if (code == KeyEvent.KEYCODE_LEFT_BRACKET) key = "[";
        else if (code == KeyEvent.KEYCODE_RIGHT_BRACKET) key = "]";
        else if (code == KeyEvent.KEYCODE_SLASH) key = "/";
        else if (code >= KeyEvent.KEYCODE_A && code <= KeyEvent.KEYCODE_Z) {
            char letter = (char) ('a' + code - KeyEvent.KEYCODE_A);
            if ("dfghopqstwy".indexOf(letter) >= 0) key = String.valueOf(letter);
        }
        if (key == null) return null;
        if (shift && !(key.equals("t") || key.equals("o") || key.equals("g"))) return null;
        return "alt+" + (shift ? "shift+" : "") + key;
    }

    private static boolean staysBehind(String c) {
        return c.startsWith("ctrl+") || c.equals("alt+enter") || c.equals("alt+s") || c.equals("alt+shift+o") || c.equals("alt+g")
                || c.equals("alt+t") || c.equals("alt+shift+t") || c.equals("alt+f");
    }

    private void run(String combo, int display) {
        if (combo.equals("alt+q") && StageLink.display(this) != -1) {
            StageLink.close(-1);
            return;
        }
        if (staysBehind(combo) && DeskActivity.send(combo)) return;
        boolean wasOpen = DeskActivity.shownOn() != -1;
        int stage = StageLink.display(this);
        if (stage != -1) display = stage;
        try {
            startActivity(new Intent(this, stage != -1 ? InnerDesk.class : DeskActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    ActivityOptions.makeBasic().setLaunchDisplayId(display).toBundle());
        } catch (Exception ignored) {
            return;
        }
        main.postDelayed(() -> DeskActivity.send(combo), wasOpen ? 150 : 900);
    }
}
