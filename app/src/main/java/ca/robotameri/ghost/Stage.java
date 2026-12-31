package ca.robotameri.ghost;

import android.annotation.SuppressLint;
import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Stage extends Binder {

    static final String NAME = "ghost-stage";
    static final String LINK = "ca.robotameri.ghost.STAGE";
    static final String APP = "ca.robotameri.ghost";
    static final int HELLO = 1, SHOW = 2, HIDE = 3, INPUT = 4, STOP = 5, LAUNCH = 6, LIST = 7, CLOSE = 8;

    private static final int FLAGS = 1 | 2 | 8 | 1 << 6 | 1 << 7 | 1 << 10 | 1 << 11 | 1 << 12 | 1 << 13 | 1 << 14 | 1 << 15;

    private static final Pattern TASK = Pattern.compile("^  \\* Task\\{\\w+ #(\\d+) type=standard .*?\\b[AI]=(?:\\d+:)?([\\w.]+)");
    private final ExecutorService launcher = Executors.newSingleThreadExecutor();
    private final Context context;
    private final int appUid;
    private final Handler main = new Handler(Looper.getMainLooper());
    private VirtualDisplay display;
    private IBinder client;
    private Object input;
    private Method inject, setDisplayId;

    private Stage(Context context, int appUid) throws Exception {
        this.context = context;
        this.appUid = appUid;
        Class<?> manager;
        try {
            manager = Class.forName("android.hardware.input.InputManagerGlobal");
        } catch (ClassNotFoundException e) {
            manager = Class.forName("android.hardware.input.InputManager");
        }
        input = manager.getMethod("getInstance").invoke(null);
        inject = manager.getMethod("injectInputEvent", InputEvent.class, int.class);
        setDisplayId = InputEvent.class.getMethod("setDisplayId", int.class);
    }

    @SuppressLint("PrivateApi")
    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        Class<?> threadClass = Class.forName("android.app.ActivityThread");
        Constructor<?> make = threadClass.getDeclaredConstructor();
        make.setAccessible(true);
        Object thread = make.newInstance();
        Field current = threadClass.getDeclaredField("sCurrentActivityThread");
        current.setAccessible(true);
        current.set(null, thread);
        Field system = threadClass.getDeclaredField("mSystemThread");
        system.setAccessible(true);
        system.setBoolean(thread, true);
        Method getContext = threadClass.getDeclaredMethod("getSystemContext");
        getContext.setAccessible(true);
        Context shell = new Shell((Context) getContext.invoke(thread));
        Stage stage = new Stage(shell, shell.getPackageManager().getPackageUid(APP, 0));
        stage.announce();
        System.out.println("ghost stage ready");
        Looper.loop();
    }

    private void announce() {
        if (client == null) {
            Bundle extra = new Bundle();
            extra.putBinder("stage", this);
            try {
                broadcast(new Intent(LINK).setPackage(APP).putExtras(extra));
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        main.postDelayed(this::announce, 3000);
    }

    private void broadcast(Intent intent) throws Exception {
        Object am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
        for (Method m : Class.forName("android.app.IActivityManager").getMethods()) {
            if (!m.getName().equals("broadcastIntentWithFeature")) continue;
            Class<?>[] types = m.getParameterTypes();
            Object[] args = new Object[types.length];
            int lastInt = -1, appOp = -1;
            for (int i = 0; i < types.length; i++) {
                if (types[i] == int.class) {
                    args[i] = 0;
                    appOp = lastInt;
                    lastInt = i;
                } else if (types[i] == boolean.class) {
                    args[i] = false;
                } else if (types[i] == Intent.class) {
                    args[i] = intent;
                }
            }
            if (appOp >= 0) args[appOp] = -1;
            m.invoke(am, args);
            return;
        }
        throw new NoSuchMethodException("broadcastIntentWithFeature");
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        int caller = Binder.getCallingUid();
        if (caller != appUid) return false;
        data.enforceInterface(APP);
        long token = Binder.clearCallingIdentity();
        try {
            int result = 0;
            if (code == HELLO) {
                IBinder b = data.readStrongBinder();
                client = b;
                b.linkToDeath(() -> main.post(() -> {
                    if (client == b) {
                        client = null;
                        release();
                    }
                }), 0);
            } else if (code == SHOW) {
                Surface surface = Surface.CREATOR.createFromParcel(data);
                result = show(surface, data.readInt(), data.readInt(), data.readInt());
            } else if (code == HIDE) {
                if (display != null) display.setSurface(null);
            } else if (code == INPUT) {
                InputEvent event = data.readInt() == 1
                        ? MotionEvent.CREATOR.createFromParcel(data)
                        : KeyEvent.CREATOR.createFromParcel(data);
                if (display != null) {
                    setDisplayId.invoke(event, display.getDisplay().getDisplayId());
                    inject.invoke(input, event, 0);
                }
            } else if (code == LAUNCH) {
                String component = data.readString(), url = data.readString(), pkg = data.readString();
                Rect bounds = new Rect(data.readInt(), data.readInt(), data.readInt(), data.readInt());
                launcher.execute(() -> launch(component, url, pkg, bounds));
            } else if (code == LIST) {
                StringBuilder out = new StringBuilder();
                for (String[] t : tasks()) out.append(t[0]).append('\t').append(t[1]).append('\n');
                reply.writeNoException();
                reply.writeString(out.toString());
                return true;
            } else if (code == CLOSE) {
                int task = data.readInt();
                if (task < 0) {
                    List<String[]> open = tasks();
                    if (!open.isEmpty()) task = Integer.parseInt(open.get(0)[0]);
                }
                if (task >= 0) remove(task);
            } else if (code == STOP) {
                reply.writeNoException();
                reply.writeInt(0);
                release();
                main.postDelayed(() -> Process.killProcess(Process.myPid()), 200);
                return true;
            } else {
                return false;
            }
            reply.writeNoException();
            reply.writeInt(result);
        } catch (Exception e) {
            e.printStackTrace();
            reply.writeNoException();
            reply.writeInt(-1);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        return true;
    }

    private synchronized int show(Surface surface, int w, int h, int dpi) throws Exception {
        if (display != null) {
            display.resize(w, h, dpi);
            display.setSurface(surface);
            return display.getDisplay().getDisplayId();
        }
        Constructor<DisplayManager> make = DisplayManager.class.getDeclaredConstructor(Context.class);
        make.setAccessible(true);
        display = make.newInstance(context).createVirtualDisplay(NAME, w, h, dpi, surface, FLAGS);
        int id = display.getDisplay().getDisplayId();
        main.postDelayed(() -> {
            run("cmd", "window", "set-display-windowing-mode", "-d", String.valueOf(id), "5");
            run("am", "start", "--display", String.valueOf(id), "--windowingMode", "1", "-n", APP + "/.InnerDesk");
        }, 400);
        return id;
    }

    private void launch(String component, String url, String pkg, Rect r) {
        if (display == null) return;
        String id = String.valueOf(display.getDisplay().getDisplayId());
        if (url != null) {
            run("am", "start", "--display", id, "--windowingMode", "5", "-a", "android.intent.action.VIEW", "-d", url,
                    "--es", "com.android.browser.application_id", String.valueOf(component), "-p", pkg);
        } else {
            run("am", "start", "--display", id, "--windowingMode", "5", "-f", "0x10200000",
                    "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", component);
        }
        if (r.isEmpty()) return;
        try {
            Thread.sleep(700);
            for (String[] t : tasks()) {
                if (!t[1].startsWith(pkg)) continue;
                run("am", "task", "resize", t[0], String.valueOf(r.left), String.valueOf(r.top),
                        String.valueOf(r.right), String.valueOf(r.bottom));
                return;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private List<String[]> tasks() throws Exception {
        List<String[]> out = new ArrayList<>();
        if (display == null) return out;
        String head = "Display #" + display.getDisplay().getDisplayId() + " ";
        java.lang.Process p = new ProcessBuilder("dumpsys", "activity", "activities").start();
        boolean here = false;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (line.startsWith("Display #")) here = line.startsWith(head);
                if (!here) continue;
                Matcher m = TASK.matcher(line);
                if (m.find() && (!m.group(2).startsWith(APP) || m.group(2).endsWith(".words"))) out.add(new String[]{m.group(1), m.group(2)});
            }
        }
        p.waitFor();
        return out;
    }

    private void remove(int task) throws Exception {
        Object atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
        Class.forName("android.app.IActivityTaskManager").getMethod("removeTask", int.class).invoke(atm, task);
    }

    private synchronized void release() {
        if (display != null) display.release();
        display = null;
    }

    private static void run(String... command) {
        try {
            new ProcessBuilder(command).inheritIO().start().waitFor();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static final class Shell extends ContextWrapper {
        Shell(Context base) {
            super(base);
        }

        @Override
        public String getPackageName() {
            return "com.android.shell";
        }

        @Override
        public String getOpPackageName() {
            return "com.android.shell";
        }

        @Override
        public AttributionSource getAttributionSource() {
            return new AttributionSource.Builder(2000).setPackageName("com.android.shell").build();
        }

        @Override
        public Context getApplicationContext() {
            return this;
        }
    }
}
