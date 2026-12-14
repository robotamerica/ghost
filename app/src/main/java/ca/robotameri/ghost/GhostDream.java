package ca.robotameri.ghost;

import android.content.Context;
import android.graphics.Canvas;
import android.service.dreams.DreamService;
import android.view.View;

public class GhostDream extends DreamService {

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setContentView(new TtyView(this));
    }

    static class TtyView extends View {
        private final TtyRenderer r;
        private final Runnable tick = this::invalidate;

        TtyView(Context c) {
            super(c);
            r = new TtyRenderer(c);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            r.size(w, h);
        }

        @Override
        protected void onDraw(Canvas c) {
            long next = r.draw(c);
            removeCallbacks(tick);
            postDelayed(tick, next);
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(tick);
            super.onDetachedFromWindow();
        }
    }
}
