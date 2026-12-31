package dev.koede.perigee;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashSet;
import java.util.Set;

public class NotifService extends NotificationListenerService {
    private final Set<String> seen = new HashSet<>();

    @Override public void onListenerConnected() {
        try { for (StatusBarNotification s : getActiveNotifications()) seen.add(s.getKey()); }
        catch (RuntimeException ignored) { }
        Ui.MAIN.post(() -> Hub.get(this).connected(this));
    }

    @Override public void onListenerDisconnected() { Ui.MAIN.post(() -> Hub.get(this).disconnected()); }

    @Override public void onNotificationPosted(StatusBarNotification s) {
        if (s == null) return;
        boolean isNew = seen.add(s.getKey());
        Ui.MAIN.post(() -> Hub.get(this).posted(s, isNew));
    }

    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (s != null) seen.remove(s.getKey());
        Ui.MAIN.post(() -> Hub.get(this).refresh());
    }

    @Override public void onNotificationRankingUpdate(RankingMap m) { Ui.MAIN.post(() -> Hub.get(this).refresh()); }
}
