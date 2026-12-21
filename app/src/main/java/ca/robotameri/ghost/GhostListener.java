package ca.robotameri.ghost;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class GhostListener extends NotificationListenerService {

    static volatile GhostListener inst;
    private static long lastRebind;

    static void rebind(android.content.Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastRebind < 15000) return;
        lastRebind = now;
        try {
            requestRebind(new android.content.ComponentName(c, GhostListener.class));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onListenerConnected() {
        inst = this;
        MainActivity.ping("notif");
    }

    @Override
    public void onListenerDisconnected() {
        inst = null;
        rebind(this);
    }

    @Override
    public void onDestroy() {
        inst = null;
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        MainActivity.ping("notif");
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        MainActivity.ping("notif");
    }
}
