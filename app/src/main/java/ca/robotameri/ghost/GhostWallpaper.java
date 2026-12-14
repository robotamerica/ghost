package ca.robotameri.ghost;

import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

public class GhostWallpaper extends WallpaperService {

    @Override
    public Engine onCreateEngine() {
        return new TtyEngine();
    }

    private class TtyEngine extends Engine {
        private final Handler loop = new Handler(Looper.getMainLooper());
        private final Runnable tick = this::frame;
        private TtyRenderer r;
        private boolean visible;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            r = new TtyRenderer(GhostWallpaper.this);
        }

        @Override
        public void onVisibilityChanged(boolean v) {
            visible = v;
            loop.removeCallbacks(tick);
            if (v) {
                r.reload();
                frame();
            }
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            r.size(width, height);
            frame();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            visible = false;
            loop.removeCallbacks(tick);
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onDestroy() {
            loop.removeCallbacks(tick);
            super.onDestroy();
        }

        private void frame() {
            SurfaceHolder sh = getSurfaceHolder();
            Canvas c = null;
            long next = 100;
            try {
                c = sh.lockCanvas();
                if (c != null) next = r.draw(c);
            } catch (Exception ignored) {
            } finally {
                if (c != null) {
                    try {
                        sh.unlockCanvasAndPost(c);
                    } catch (Exception ignored) {
                    }
                }
            }
            loop.removeCallbacks(tick);
            if (visible) loop.postDelayed(tick, next);
        }
    }
}
