package dev.koede.perigee;

import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

/** The permissions Perigee can use, and the screens that grant them. */
final class Setup {
    static boolean isHome(Context c) {
        RoleManager r = c.getSystemService(RoleManager.class);
        return r != null && r.isRoleAvailable(RoleManager.ROLE_HOME) && r.isRoleHeld(RoleManager.ROLE_HOME);
    }

    static Intent home(Context c) {
        RoleManager r = c.getSystemService(RoleManager.class);
        return r != null && r.isRoleAvailable(RoleManager.ROLE_HOME) ? r.createRequestRoleIntent(RoleManager.ROLE_HOME) : new Intent(Settings.ACTION_HOME_SETTINGS);
    }

    static Intent notificationAccess(Context c) {
        if (Build.VERSION.SDK_INT >= 30)
            return new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new ComponentName(c, NotifService.class).flattenToString());
        return new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
    }

    static Intent overlay() { return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS); }

    static Intent writeSettings(Context c) { return new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + c.getPackageName())); }

    static Intent appInfo(Context c) { return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName())); }

    static boolean overlayOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(c.getPackageName() + "/");
    }

    static int left(Context c) {
        return (isHome(c) ? 0 : 1) + (Hub.allowed(c) ? 0 : 1) + (overlayOn(c) ? 0 : 1) + (Settings.System.canWrite(c) ? 0 : 1);
    }
}
