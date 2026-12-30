package ca.robotameri.ghost;

import android.content.pm.ActivityInfo;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.ViewGroup;
import android.view.WindowManager;

public class DeskActivity extends MainActivity {

    static int dismissed = -1;
    private static DeskActivity open;
    static int hostedOn = -1;
    private SurfaceView screen;

    @SuppressWarnings("deprecation")
    static int shownOn() {
        return open == null ? -1 : open.getWindowManager().getDefaultDisplay().getDisplayId();
    }

    static boolean send(String combo) {
        if (open == null) return false;
        open.emit("key", combo);
        return true;
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        open = this;
        if (getWindowManager().getDefaultDisplay().getDisplayId() == Display.DEFAULT_DISPLAY) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }
        StageLink.listen(this);
        if (getClass() == DeskActivity.class) {
            StageLink.changed = this::stage;
            stage();
        }
    }

    @SuppressWarnings("deprecation")
    private void stage() {
        int here = getWindowManager().getDefaultDisplay().getDisplayId();
        boolean want = StageLink.linked() && here != Display.DEFAULT_DISPLAY && here != StageLink.display(this);
        if (want == (screen != null)) return;
        if (!want) {
            ((ViewGroup) screen.getParent()).removeView(screen);
            screen = null;
            hostedOn = -1;
            open = this;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            web(true);
            focusWeb();
            return;
        }
        screen = new SurfaceView(this);
        screen.setFocusableInTouchMode(true);
        screen.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
                StageLink.show(holder.getSurface(), w, h, getResources().getDisplayMetrics().densityDpi);
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                StageLink.hide();
            }
        });
        hostedOn = here;
        if (open == this) open = null;
        addContentView(screen, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web(false);
        setBarsHidden(true);
        screen.requestFocus();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (screen == null) return super.dispatchTouchEvent(e);
        StageLink.send(e);
        return true;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (screen == null) return super.dispatchGenericMotionEvent(e);
        StageLink.send(e);
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (screen == null) return super.dispatchKeyEvent(e);
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_POWER) {
            return super.dispatchKeyEvent(e);
        }
        if (code == KeyEvent.KEYCODE_DEL && e.isCtrlPressed() && e.isAltPressed()) {
            if (e.getAction() == KeyEvent.ACTION_UP) StageLink.stop();
            return true;
        }
        StageLink.send(e);
        return true;
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void onDestroy() {
        if (screen != null) hostedOn = -1;
        if (getClass() == DeskActivity.class) StageLink.changed = null;
        if (isFinishing() && getClass() == DeskActivity.class) dismissed = getWindowManager().getDefaultDisplay().getDisplayId();
        if (open == this) open = null;
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        setBarsHidden(true);
        if (screen != null) screen.requestFocus();
        else focusWeb();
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
