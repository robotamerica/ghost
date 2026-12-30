package ca.robotameri.ghost;

import android.os.Build;
import android.os.Bundle;

public class DeskActivity extends MainActivity {

    static int dismissed = -1;
    private static DeskActivity open;

    @SuppressWarnings("deprecation")
    static int shownOn() {
        return open == null ? -1 : open.getWindowManager().getDefaultDisplay().getDisplayId();
    }

    static boolean send(String combo) {
        if (open == null) return false;
        open.emit("key", combo);
        return true;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        open = this;
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void onDestroy() {
        if (isFinishing()) dismissed = getWindowManager().getDefaultDisplay().getDisplayId();
        if (open == this) open = null;
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        setBarsHidden(true);
        focusWeb();
        if (Build.VERSION.SDK_INT >= 34 && isInMultiWindowMode()) {
            try {
                requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER, null);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onTopResumedActivityChanged(boolean top) {
        super.onTopResumedActivityChanged(top);
        emit("front", top ? "1" : "0");
    }

    @Override
    String page() {
        return "desk.html";
    }
}
