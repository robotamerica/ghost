package ca.robotameri.ghost;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class GhostListener extends NotificationListenerService {

    static volatile GhostListener inst;

    @Override
    public void onListenerConnected() {
        inst = this;
        MainActivity.ping("notif");
    }

    @Override
    public void onListenerDisconnected() {
        inst = null;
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
