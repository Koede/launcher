package dev.koede.demo;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public class Demo extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView t = new TextView(this);
        t.setText("Another app, with the island on top");
        t.setTextSize(20);
        t.setGravity(17);
        setContentView(t);
    }
}
