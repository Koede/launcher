package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.app.SearchManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.AlarmClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.res.ColorStateList;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Swipe up: find an app, do a sum, start a timer or search the web. The best match sits next to your thumb. */
@SuppressLint("ViewConstructor")
final class SearchPanel extends FrameLayout {
    private final HomeActivity a;
    private final Spring pull;
    private final LinearLayout col, results;
    private final EditText box;
    private Runnable best;
    private int nav;

    SearchPanel(HomeActivity a) {
        super(a);
        this.a = a;
        setClickable(true);
        col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.BOTTOM);
        addView(col, new LayoutParams(-1, -1));
        results = new LinearLayout(a);
        results.setOrientation(LinearLayout.VERTICAL);
        col.addView(results);
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.round(Ui.raised(a), dp(28)));
        bar.setPadding(dp(18), 0, dp(6), 0);
        bar.addView(Ui.icon(a, R.drawable.ic_search, Ui.dim(a)), new LinearLayout.LayoutParams(dp(20), dp(20)));
        box = new EditText(a);
        box.setHint("Apps, sums, “5 min”, or the web");
        box.setTextSize(17);
        box.setTextColor(Ui.text(a));
        box.setHintTextColor(Ui.dim(a));
        box.setBackground(null);
        box.setSingleLine();
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        box.setPadding(dp(12), 0, dp(12), 0);
        box.setOnEditorActionListener((v, id, e) -> { if (best != null) best.run(); return true; });
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable s) { find(s.toString()); }
        });
        bar.addView(box, new LinearLayout.LayoutParams(0, -1, 1));
        bar.addView(Ui.iconButton(a, R.drawable.ic_x, Ui.dim(a), "Close search", () -> { if (box.length() > 0) box.setText(""); else close(); }), new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(56));
        p.topMargin = dp(10);
        col.addView(bar, p);
        pull = new Spring(0, 320, .95f, .002f, this::moved);
        setVisibility(INVISIBLE);
    }

    private int dp(float v) { return Ui.dp(getContext(), v); }

    void insets(int bottom) { nav = bottom; pad(0); }
    private void pad(int ime) { col.setPadding(dp(16), dp(60), dp(16), Math.max(nav, ime) + dp(12)); }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets i) {
        if (android.os.Build.VERSION.SDK_INT >= 30) pad(i.getInsets(WindowInsets.Type.ime()).bottom);
        else pad(i.getSystemWindowInsetBottom());
        return super.onApplyWindowInsets(i);
    }

    boolean open() { return pull.target > 0; }

    void refresh() { if (open()) find(box.getText().toString()); }

    private void moved(float p) {
        boolean show = p > .001f;
        if (show && getVisibility() != VISIBLE) { setVisibility(VISIBLE); find(box.getText().toString()); }
        if (!show && getVisibility() == VISIBLE) setVisibility(INVISIBLE);
        float q = Ui.clamp(p, 0, 1);
        setBackgroundColor(Ui.alpha(Ui.panel(a), .86f * q));
        col.setAlpha(q);
        col.setTranslationY((1 - q) * dp(90));
        a.veil(q);
    }

    void drag(float up) { pull.set(Ui.clamp(up / dp(260), 0, 1.04f)); }

    void settle(float v) {
        if (v > dp(250) || v > -dp(250) && pull.value > .35f) open(v / dp(260)); else close();
    }

    void open(float v) {
        Ui.log("search open");
        pull.to(1, v, null);
        box.requestFocus();
        a.getSystemService(InputMethodManager.class).showSoftInput(box, 0);
    }

    void close() {
        Ui.log("search close " + android.util.Log.getStackTraceString(new Throwable()));
        a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        box.clearFocus();
        pull.to(0, 0, () -> box.setText(""));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) close();
        return true;
    }

    // ---- matching ----

    /** Higher is better, 0 is no match. */
    static int score(String name, String q) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.equals(q)) return 100;
        if (n.startsWith(q)) return 90 - Math.min(20, n.length() - q.length());
        String[] words = n.split("[^\\p{L}\\p{N}]+");
        StringBuilder first = new StringBuilder();
        int at = 0;
        for (String w : words) {
            if (at++ > 0 && w.startsWith(q)) return 65;
            if (!w.isEmpty()) first.append(w.charAt(0));
        }
        if (q.length() > 1 && first.toString().startsWith(q)) return 60;
        if (n.contains(q)) return 45;
        int i = 0;
        for (int k = 0; k < n.length() && i < q.length(); k++) if (n.charAt(k) == q.charAt(i)) i++;
        return i == q.length() && q.length() > 2 ? 15 : 0;
    }

    private void find(String raw) {
        String q = raw.trim().toLowerCase(Locale.ROOT);
        results.removeAllViews();
        best = null;
        List<View> rows = new ArrayList<>();
        List<AppRepo.App> hits = new ArrayList<>();
        if (!q.isEmpty()) {
            for (AppRepo.App x : AppRepo.get(a).apps.values()) if (score(x.label, q) > 0) hits.add(x);
            hits.sort((x, y) -> score(y.label, q) - score(x.label, q));
        }
        String sum = Calc.solve(q);
        if (sum != null) rows.add(row(glyph(R.drawable.ic_calculator), true, sum, "Tap to copy", () -> {
            a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Result", sum.replace(",", "")));
            a.say("Copied " + sum);
            close();
        }));
        Matcher t = Pattern.compile("(?:timer\\s*)?(\\d{1,3})\\s*(s|sec|secs|seconds?|m|min|mins|minutes?|h|hr|hours?)").matcher(q);
        if (t.matches()) {
            int n = Integer.parseInt(t.group(1));
            char u = t.group(2).charAt(0);
            int sec = u == 's' ? n : u == 'm' ? n * 60 : n * 3600;
            String words = n + (u == 's' ? " second" : u == 'm' ? " minute" : " hour") + " timer";
            rows.add(row(glyph(R.drawable.ic_timer), true, "Start a " + words, null, () -> go(new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, sec).putExtra(AlarmClock.EXTRA_SKIP_UI, true))));
        }
        for (AppRepo.App x : hits.subList(0, Math.min(6, hits.size()))) {
            boolean hidden = Prefs.hidden(a).contains(x.key);
            View v = row(new BitmapDrawable(getResources(), x.icon), false, x.label, hidden ? "Hidden from home" : null, () -> { a.launch(x, null); close(); });
            rows.add(v);
        }
        if (!q.isEmpty()) {
            rows.add(row(glyph(R.drawable.ic_globe), true, "Search the web for “" + raw.trim() + "”", null, () -> web(raw.trim())));
            if (hits.isEmpty() && sum == null) rows.add(row(glyph(R.drawable.ic_download), true, "Look for it in the Play Store", null, () -> go(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(raw.trim()) + "&c=apps")))));
        }
        for (int n = rows.size() - 1; n >= 0; n--) results.addView(rows.get(n), new LinearLayout.LayoutParams(-1, dp(58)));
        if (!rows.isEmpty()) {
            View first = rows.get(0);
            first.setBackground(Ui.press(a, Ui.alpha(Ui.accent(a), .2f), dp(20)));
            best = first::performClick;
        }
    }

    private void web(String q) {
        try {
            a.startActivity(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q));
            close();
        } catch (RuntimeException e) { go(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))); }
    }

    private void go(Intent i) {
        try { a.startActivity(i); close(); }
        catch (RuntimeException e) { a.say("No app on this phone can do that"); }
    }

    private Drawable glyph(int res) { return a.getDrawable(res); }

    private View row(Drawable icon, boolean glyph, String title, String sub, Runnable r) {
        LinearLayout v = new LinearLayout(a);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(14), 0, dp(14), 0);
        v.setBackground(Ui.press(a, 0, dp(20)));
        ImageView i = new ImageView(a);
        i.setImageDrawable(icon);
        int s = dp(glyph ? 22 : 40);
        if (glyph) i.setImageTintList(ColorStateList.valueOf(Ui.accent(a)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(s, s);
        p.leftMargin = glyph ? dp(9) : 0;
        p.rightMargin = dp(glyph ? 23 : 14);
        v.addView(i, p);
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView n = Ui.label(a, title, 17, Ui.text(a));
        n.setSingleLine();
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(n);
        if (sub != null) { TextView u = Ui.label(a, sub, 13, Ui.dim(a)); u.setPadding(0, dp(3), 0, 0); t.addView(u); }
        v.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        v.setOnClickListener(x -> r.run());
        return v;
    }
}
