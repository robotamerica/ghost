package ca.robotameri.ghost;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.view.Display;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;

final class StageLink {

    private static final Binder ALIVE = new Binder();
    private static IBinder stage;
    private static boolean listening;
    static Runnable changed;

    private interface Fill {
        void into(Parcel data);
    }

    static void listen(Context c) {
        if (listening || Build.VERSION.SDK_INT < 33) return;
        listening = true;
        c.getApplicationContext().registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                Bundle extra = intent.getExtras();
                IBinder b = extra == null ? null : extra.getBinder("stage");
                if (b == null) return;
                stage = b;
                call(Stage.HELLO, p -> p.writeStrongBinder(ALIVE));
                try {
                    b.linkToDeath(() -> {
                        if (stage == b) stage = null;
                        notifyChanged();
                    }, 0);
                } catch (Exception e) {
                    stage = null;
                }
                notifyChanged();
            }
        }, new IntentFilter(Stage.LINK), "android.permission.DUMP", null, Context.RECEIVER_EXPORTED);
    }

    private static void notifyChanged() {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            if (changed != null) changed.run();
        });
    }

    static boolean linked() {
        return stage != null && stage.isBinderAlive();
    }

    static int display(Context c) {
        for (Display d : ((DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE)).getDisplays()) {
            if (Stage.NAME.equals(d.getName())) return d.getDisplayId();
        }
        return -1;
    }

    static int show(Surface surface, int w, int h, int dpi) {
        return call(Stage.SHOW, p -> {
            surface.writeToParcel(p, 0);
            p.writeInt(w);
            p.writeInt(h);
            p.writeInt(dpi);
        });
    }

    static void hide() {
        call(Stage.HIDE, p -> {
        });
    }

    static void stop() {
        call(Stage.STOP, p -> {
        });
    }

    static void send(InputEvent event) {
        call(Stage.INPUT, p -> {
            p.writeInt(event instanceof MotionEvent ? 1 : 2);
            if (event instanceof MotionEvent) ((MotionEvent) event).writeToParcel(p, 0);
            else ((KeyEvent) event).writeToParcel(p, 0);
        });
    }

    static boolean launch(String component, String url, String pkg, Rect r) {
        return call(Stage.LAUNCH, p -> {
            p.writeString(component);
            p.writeString(url);
            p.writeString(pkg);
            p.writeInt(r.left);
            p.writeInt(r.top);
            p.writeInt(r.right);
            p.writeInt(r.bottom);
        }) == 0;
    }

    static void close(int task) {
        call(Stage.CLOSE, p -> p.writeInt(task));
    }

    static String list() {
        IBinder b = stage;
        if (b == null) return null;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(Stage.APP);
            b.transact(Stage.LIST, data, reply, 0);
            reply.readException();
            return reply.readString();
        } catch (Exception e) {
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private static int call(int code, Fill fill) {
        IBinder b = stage;
        if (b == null) return -1;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(Stage.APP);
            fill.into(data);
            b.transact(code, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (Exception e) {
            return -1;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
