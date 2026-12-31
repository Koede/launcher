package dev.koede.perigee;

import android.app.Activity;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.Bundle;
import android.widget.Toast;

/** Handles "Add to Home screen" from a browser or another app. */
public class PinActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LauncherApps.PinItemRequest r = getSystemService(LauncherApps.class).getPinItemRequest(getIntent());
        if (r != null && r.isValid() && r.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) {
            ShortcutInfo s = r.getShortcutInfo();
            if (s != null && r.accept()) {
                Item i = Item.of(Item.SHORTCUT, s.getPackage() + "/" + s.getId() + "#" + AppRepo.get(this).serial(s.getUserHandle()));
                i.title = String.valueOf(s.getShortLabel());
                Store st = Store.get(this);
                st.place(i, 0);
                st.save();
                AppRepo.get(this).reload();
                Toast.makeText(this, "Added to home", Toast.LENGTH_SHORT).show();
            }
        }
        finish();
    }
}
