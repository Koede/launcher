package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.graphics.drawable.Drawable;
import android.os.UserHandle;
import android.text.TextUtils;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Every widget on the phone, by app, with Perigee's own tiles first. */
@SuppressLint("ViewConstructor")
final class WidgetPicker extends FrameLayout {
    interface Picked { void widget(AppWidgetProviderInfo info); void tile(String key); }

    WidgetPicker(HomeActivity a, int top, int bottom, Picked picked) {
        super(a);
        setClickable(true);
        setBackgroundColor(Ui.alpha(Ui.panel(a), .97f));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, top + dp(18), 0, bottom + dp(24));
        TextView title = Ui.label(a, "Add a widget", 30, Ui.text(a));
        title.setTypeface(Ui.display(a));
        title.setPadding(dp(22), 0, dp(22), dp(6));
        col.addView(title);
        LinearLayout own = strip(a, col, "Perigee");
        card(a, own, "Clock", "Full width", a.getDrawable(R.drawable.ic_clock), true, () -> picked.tile("clock"));
        card(a, own, "Phone status", "2 × 2", a.getDrawable(R.drawable.ic_gauge), true, () -> picked.tile("phone"));
        card(a, own, "Note", "2 × 2", a.getDrawable(R.drawable.ic_note), true, () -> picked.tile("note"));

        AppWidgetManager m = a.getSystemService(AppWidgetManager.class);
        Map<String, List<AppWidgetProviderInfo>> by = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (UserHandle u : AppRepo.get(a).launcher.getProfiles())
            for (AppWidgetProviderInfo i : m.getInstalledProvidersForProfile(u))
                if ((i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0)
                    by.computeIfAbsent(Hub.get(a).appName(i.provider.getPackageName()), k -> new ArrayList<>()).add(i);
        for (Map.Entry<String, List<AppWidgetProviderInfo>> e : by.entrySet()) {
            LinearLayout s = null;
            for (AppWidgetProviderInfo i : e.getValue()) {
                if (s == null) s = strip(a, col, e.getKey());
                int[] span = a.span(i);
                Drawable d = null;
                try { d = i.loadPreviewImage(a, 0); if (d == null) d = i.loadIcon(a, 0); } catch (RuntimeException | OutOfMemoryError ignored) { }
                card(a, s, i.loadLabel(a.getPackageManager()), span[0] + " × " + span[1], d, false, () -> picked.widget(i));
            }
        }
        ScrollView v = new ScrollView(a);
        v.setVerticalScrollBarEnabled(false);
        v.addView(col);
        addView(v);
        setAlpha(0);
        setTranslationY(dp(60));
        animate().alpha(1).translationY(0).setDuration(200);
    }

    private int dp(float v) { return Ui.dp(getContext(), v); }

    private LinearLayout strip(HomeActivity a, LinearLayout col, String name) {
        TextView t = Ui.medium(Ui.label(a, name, 15, Ui.dim(a)));
        t.setPadding(dp(22), dp(22), dp(22), dp(10));
        col.addView(t);
        HorizontalScrollView h = new HorizontalScrollView(a);
        h.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        row.setPadding(dp(16), 0, dp(16), 0);
        h.addView(row);
        col.addView(h);
        return row;
    }

    private void card(HomeActivity a, LinearLayout row, String name, String size, Drawable d, boolean glyph, Runnable r) {
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(6), dp(6), dp(6), dp(6));
        v.setBackground(Ui.press(a, 0, dp(24)));
        FrameLayout f = new FrameLayout(a);
        f.setBackground(Ui.round(Ui.raised(a), dp(20)));
        ImageView i = new ImageView(a);
        i.setImageDrawable(d);
        i.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (glyph) i.setColorFilter(Ui.accent(a));
        int p = dp(glyph ? 38 : 12);
        i.setPadding(p, p, p, p);
        f.addView(i);
        v.addView(f, new LinearLayout.LayoutParams(dp(148), dp(118)));
        TextView t = Ui.medium(Ui.label(a, name, 14, Ui.text(a)));
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(4), dp(8), dp(4), 0);
        v.addView(t, new LinearLayout.LayoutParams(dp(148), -2));
        TextView s = Ui.label(a, size, 13, Ui.dim(a));
        s.setPadding(dp(4), dp(3), dp(4), dp(4));
        v.addView(s);
        v.setOnClickListener(x -> r.run());
        row.addView(v);
    }
}
