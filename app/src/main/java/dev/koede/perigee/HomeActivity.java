package dev.koede.perigee;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The home screen. */
public class HomeActivity extends Activity implements IslandView.Host, ShadeView.Host {
    private static final int BIND = 11, CONFIGURE = 12, ROLE = 13;

    Store store;
    AppRepo repo;
    Hub hub;
    HomeRoot root;
    Workspace workspace;
    CellPage dock;
    ShadeView shade;
    SearchPanel search;
    Drag drag;
    private FrameLayout behind;
    private View dimmer;
    private Dots dots;
    private StatusStrip strip;
    private IslandView island;
    private PopMenu menu;
    private FolderPanel folder;
    private WidgetPicker picker;
    private ResizeFrame resize;
    private View setup, snack;
    private Geometry geo;
    private AppWidgetHost widgets;
    private AppWidgetManager widgetManager;
    private final Map<Integer, AppWidgetHostView> widgetViews = new HashMap<>();
    private int pendingId = -1;
    private AppWidgetProviderInfo pendingInfo;
    private android.content.res.Configuration shape;
    private String look = "";
    private float blurred = -1;
    private final Runnable appsChanged = this::appsChanged;
    private final Runnable hubChanged = this::hubChanged;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getDecorView().getWindowInsetsController();
            if (c != null) {
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                c.hide(WindowInsets.Type.statusBars());
            }
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        shape = new android.content.res.Configuration(getResources().getConfiguration());
        repo = AppRepo.get(this);
        store = Store.get(this);
        hub = Hub.get(this);
        widgetManager = getSystemService(AppWidgetManager.class);
        widgets = new AppWidgetHost(getApplicationContext(), 0x9E16);
        if (b != null) pendingId = b.getInt("widget", -1);
        repo.watch(appsChanged);
        hub.watch(hubChanged, null);
        build();
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("widget", pendingId); }

    private int dp(float v) { return Ui.dp(this, v); }

    /** Builds the whole screen from scratch. Used at start and after settings change. */
    private void build() {
        look = Prefs.look(this);
        geo = Geometry.of(this);
        store.regrid();
        menu = null;
        folder = null;
        picker = null;
        resize = null;
        setup = snack = null;
        blurred = -1;
        root = new HomeRoot(this);
        root.setClipChildren(false);
        behind = new FrameLayout(this);
        behind.setClipChildren(false);
        dimmer = new View(this);
        dimmer.setBackgroundColor(Ui.alpha(0xFF000000, Prefs.dim(this) / 100f));
        root.addView(dimmer, new FrameLayout.LayoutParams(-1, -1));
        root.addView(behind, new FrameLayout.LayoutParams(-1, -1));

        int top = geo.pillTop + geo.pillHeight + dp(8), bottom = geo.bottom + dp(4);
        int dockH = dp(Prefs.iconDp(this) + 24), dotsH = dp(22);
        strip = new StatusStrip(this);
        strip.left = geo.left;
        strip.right = geo.right;
        strip.middle = geo.pillTop + geo.pillHeight / 2;
        strip.leftOf = strip.rightOf = Prefs.island(this) ? dp(Prefs.islandWidth(this)) / 2 : dp(20);
        behind.addView(strip, new FrameLayout.LayoutParams(-1, top, Gravity.TOP));
        dots = new Dots(this);
        workspace = new Workspace(this, p -> dots.at(p, workspace == null ? 1 : workspace.getChildCount()));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -1);
        p.topMargin = top;
        p.bottomMargin = bottom + dockH + dotsH;
        behind.addView(workspace, p);
        p = new FrameLayout.LayoutParams(-1, dotsH, Gravity.BOTTOM);
        p.bottomMargin = bottom + dockH;
        behind.addView(dots, p);
        // the dock is a one-row page whose columns are however many icons it holds
        dock = new CellPage(this, 1, 1, this);
        p = new FrameLayout.LayoutParams(-1, dockH, Gravity.BOTTOM);
        p.bottomMargin = bottom;
        behind.addView(dock, p);

        shade = new ShadeView(this, this);
        shade.insets(geo.pillTop + geo.pillHeight, geo.bottom);
        root.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        search = new SearchPanel(this);
        search.insets(geo.bottom);
        root.addView(search, new FrameLayout.LayoutParams(-1, -1));
        if (Prefs.island(this)) {
            island = new IslandView(this, this);
            island.setPill(geo.pillHeight, geo.width);
            p = new FrameLayout.LayoutParams(-1, -1);
            p.topMargin = geo.pillTop;
            root.addView(island, p);
        } else island = null;
        drag = new Drag(this);
        setContentView(root);
        if (repo.loaded) appsChanged();
        offerSetup();
    }

    @Override protected void onStart() {
        super.onStart();
        try { widgets.startListening(); } catch (RuntimeException ignored) { }
    }

    @Override protected void onStop() {
        super.onStop();
        try { widgets.stopListening(); } catch (RuntimeException ignored) { }
    }

    @Override protected void onResume() {
        super.onResume();
        OverlayService.home(true);
        if (!look.equals(Prefs.look(this))) { repo.reload(); build(); }
        else if (repo.loaded && store.sync(repo.apps)) { store.save(); rebuild(false); }
        offerSetup();
        strip.refresh();
        strip.invalidate();
    }

    @Override protected void onPause() {
        super.onPause();
        OverlayService.home(false);
    }

    @Override protected void onDestroy() {
        repo.unwatch(appsChanged);
        hub.unwatch(hubChanged, null);
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        int what = c.diff(shape);
        shape = new android.content.res.Configuration(c);
        Ui.log("config change " + Integer.toHexString(what));
        // a keyboard being plugged in is no reason to redraw everything
        if ((what & (ActivityInfo.CONFIG_SCREEN_SIZE | ActivityInfo.CONFIG_ORIENTATION | ActivityInfo.CONFIG_DENSITY | ActivityInfo.CONFIG_UI_MODE)) != 0) root.post(this::build);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!closeTop()) workspace.go(0);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { if (!closeTop() && workspace.current() != 0) workspace.go(0); }

    /** Closes whatever is on top. False if home was already bare. */
    private boolean closeTop() {
        if (menu != null) closeMenu();
        else if (resize != null) endResize();
        else if (picker != null) closePicker();
        else if (shade.open()) shade.close();
        else if (search.open()) search.close();
        else if (folder != null) closeFolder();
        else if (island != null && island.state() == IslandView.OPEN) island.collapse();
        else return false;
        return true;
    }

    /** True while something on top of the pages should get the touches. */
    boolean busy() {
        return menu != null || folder != null || picker != null || resize != null || shade.open() || search.open() || island != null && island.state() == IslandView.OPEN;
    }

    String why() { return (menu != null ? "menu " : "") + (folder != null ? "folder " : "") + (picker != null ? "picker " : "") + (resize != null ? "resize " : "") + (shade.open() ? "shade " : "") + (search.open() ? "search " : "") + (islandOpen() ? "island" : ""); }

    boolean islandOpen() { return island != null && island.state() == IslandView.OPEN; }

    /** A finger went down. Returns true if it landed on the island. */
    boolean touched(float x, float y) {
        if (island == null) return false;
        boolean on = island.hit(x, y - geo.pillTop);
        if (!on) island.collapse();
        return on;
    }

    // ---- layout ----

    private void appsChanged() {
        if (drag.live()) { root.postDelayed(appsChanged, 800); return; }
        if (store.sync(repo.apps)) store.save();
        rebuild(false);
        search.refresh();
    }

    private void hubChanged() {
        strip.refresh();
        strip.invalidate();
        for (int n = 0; n < workspace.getChildCount(); n++) count(workspace.page(n));
        count(dock);
    }

    private static void count(ViewGroup g) { for (int n = 0; n < g.getChildCount(); n++) if (g.getChildAt(n) instanceof Cell) ((Cell) g.getChildAt(n)).counts(); }

    /** Redraws the pages from the stored layout. extra adds an empty page to drop things on. */
    void rebuild(boolean extra) {
        int pages = store.pages() + (extra ? 1 : 0);
        for (int n = 0; n < workspace.getChildCount(); n++) workspace.page(n).removeAllViews();
        while (workspace.getChildCount() > pages) workspace.removeViewAt(workspace.getChildCount() - 1);
        while (workspace.getChildCount() < pages) workspace.addView(new CellPage(this, store.cols, store.rows, this));
        for (Item i : store.items) if (i.page >= 0) add(workspace.page(i.page), i, i.type == Item.APP || i.type == Item.SHORTCUT || i.type == Item.FOLDER ? Prefs.labels(this) : false);
        List<Item> d = store.dock();
        ViewGroup.LayoutParams p = dock.getLayoutParams();
        int at = behind.indexOfChild(dock);
        behind.removeView(dock);
        dock = new CellPage(this, Math.max(1, d.size()), 1, this);
        behind.addView(dock, at, p);
        for (Item i : d) add(dock, i, false);
        workspace.requestLayout();
        workspace.post(() -> { if (!drag.live()) workspace.snap(); });
        dots.at(workspace.current(), pages);
    }

    private void add(CellPage page, Item i, boolean label) {
        View v;
        if (i.type == Item.WIDGET || i.type == Item.TILE) {
            View inner = i.type == Item.TILE ? Tiles.make(this, i) : widgetView(i);
            WidgetBox[] self = new WidgetBox[1];
            self[0] = new WidgetBox(this, inner, () -> lift(self[0], i));
            v = self[0];
        } else {
            v = new Cell(this, i, label);
            wire(v, i);
        }
        v.setTag(i);
        page.addView(v);
    }

    /** Gives an icon its tap and long press. */
    void wire(View v, Item i) {
        v.setOnClickListener(x -> open(i, x));
        v.setOnLongClickListener(x -> { lift(x, i); return true; });
    }

    private View widgetView(Item i) {
        AppWidgetHostView v = widgetViews.get(i.widgetId);
        if (v != null) return v;
        AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(i.widgetId);
        if (info == null) {
            TextView t = Ui.label(this, "This widget is no longer available. Touch and hold to remove it.", 13, Ui.dim(this));
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(12), dp(12), dp(12), dp(12));
            t.setBackground(Ui.round(Ui.alpha(Ui.panel(this), .72f), dp(24)));
            return t;
        }
        v = widgets.createView(getApplicationContext(), i.widgetId, info);
        int p = dp(4);
        v.setPadding(p, p, p, p);
        widgetViews.put(i.widgetId, v);
        return v;
    }

    // ---- opening things ----

    private void open(Item i, View v) {
        if (i.type == Item.FOLDER) { openFolder(i, v); return; }
        if (i.type == Item.SHORTCUT) {
            ShortcutInfo s = repo.shortcut(i);
            if (s == null) say("That shortcut no longer works"); else start(s, v);
            return;
        }
        AppRepo.App a = repo.apps.get(i.key);
        if (a != null) launch(a, v);
    }

    private Bundle grow(View v) {
        if (!(v instanceof Cell)) return null;
        RectF r = ((Cell) v).iconRect();
        return ActivityOptions.makeClipRevealAnimation(v, (int) r.left, (int) r.top, (int) r.width(), (int) r.height()).toBundle();
    }

    void launch(AppRepo.App a, View v) {
        try { repo.launcher.startMainActivity(a.cn, a.user, v == null ? null : onScreen(v), grow(v)); }
        catch (ActivityNotFoundException | SecurityException | IllegalArgumentException e) { say(a.label + " can't be opened right now"); }
    }

    private void start(ShortcutInfo s, View v) {
        try { repo.launcher.startShortcut(s, null, grow(v)); }
        catch (RuntimeException e) { say("That shortcut can't be opened right now"); }
    }

    private static Rect onScreen(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    /** The view's place inside root; for icons, just the icon. */
    private RectF place(View v) {
        int[] at = new int[2], b = new int[2];
        v.getLocationInWindow(at);
        root.getLocationInWindow(b);
        RectF r = v instanceof Cell ? ((Cell) v).iconRect() : new RectF(0, 0, v.getWidth(), v.getHeight());
        r.offset(at[0] - b[0], at[1] - b[1]);
        return r;
    }

    private void openFolder(Item i, View v) {
        if (folder != null) return;
        folder = new FolderPanel(this, i, place(v), geo.pillTop + geo.pillHeight);
        root.addView(folder, root.indexOfChild(shade), new FrameLayout.LayoutParams(-1, -1));
        veilTo(.55f);
    }

    void closeFolder() {
        FolderPanel f = folder;
        if (f == null) return;
        folder = null;
        f.close(() -> root.removeView(f));
        veilTo(0);
        if (!drag.live()) rebuild(false);
    }

    private void veilTo(float v) {
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(Math.max(0, blurred), v);
        a.setDuration(180);
        a.addUpdateListener(x -> veil((float) x.getAnimatedValue()));
        a.start();
    }

    /** Pushes the home screen back: blurred where the phone can, faded where it cannot. */
    void veil(float q) {
        q = Math.round(q * 20) / 20f;
        if (q == blurred) return;
        blurred = q;
        if (Build.VERSION.SDK_INT >= 31) behind.setRenderEffect(q == 0 ? null : RenderEffect.createBlurEffect(q * dp(14), q * dp(14), Shader.TileMode.CLAMP));
        behind.setAlpha(1 - q * (Build.VERSION.SDK_INT >= 31 ? .45f : .8f));
    }

    // ---- menus ----

    private void show(PopMenu m, RectF at) {
        menu = m;
        root.addView(m, new FrameLayout.LayoutParams(-1, -1));
        m.at(at, root.getWidth(), root.getHeight(), geo.pillTop + geo.pillHeight + dp(4), geo.bottom + dp(8));
    }

    void closeMenu() {
        PopMenu m = menu;
        if (m == null) return;
        menu = null;
        m.animate().alpha(0).setDuration(90).withEndAction(() -> root.removeView(m));
    }

    private void lift(View v, Item i) {
        if (menu != null) return;
        drag.arm(i, v);
        PopMenu m = new PopMenu(this, this::closeMenu);
        if (i.type == Item.APP) {
            AppRepo.App a = repo.apps.get(i.key);
            if (a == null) return;
            int n = 0;
            for (ShortcutInfo s : repo.shortcuts(a.cn.getPackageName(), a.user, LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)) {
                if (n++ == 4) break;
                android.graphics.drawable.Drawable d = null;
                try { d = repo.launcher.getShortcutIconDrawable(s, getResources().getDisplayMetrics().densityDpi); } catch (RuntimeException ignored) { }
                if (d != null) d = new BitmapDrawable(getResources(), AppRepo.draw(this, d, dp(26), false));
                m.add(d, false, String.valueOf(s.getShortLabel()), () -> start(s, v));
            }
            if (n > 0) m.line();
            m.add(R.drawable.ic_pencil, "Rename", () -> rename(i));
            m.add(R.drawable.ic_info, "App info", () -> repo.launcher.startAppDetailsActivity(a.cn, a.user, onScreen(v), null));
            m.add(R.drawable.ic_eye_off, "Hide from home", () -> hide(i));
            if (!a.system) m.add(R.drawable.ic_trash, "Uninstall", () -> startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.cn.getPackageName())).putExtra(Intent.EXTRA_USER, a.user)));
        } else if (i.type == Item.FOLDER) {
            m.add(R.drawable.ic_folder, "Open", () -> openFolder(i, v));
            m.add(R.drawable.ic_grid, "Take everything out", () -> {
                change("Folder emptied", () -> {
                    store.remove(i);
                    for (Item k : i.children) store.place(k, Math.max(0, i.page));
                });
            });
        } else if (i.type == Item.SHORTCUT) {
            m.add(R.drawable.ic_pencil, "Rename", () -> rename(i));
            m.add(R.drawable.ic_trash, "Remove", () -> change("Shortcut removed", () -> store.remove(i)));
        } else {
            m.add(R.drawable.ic_resize, "Resize", () -> startResize(i));
            AppWidgetProviderInfo info = i.type == Item.WIDGET ? widgetManager.getAppWidgetInfo(i.widgetId) : null;
            if (info != null && info.configure != null && Build.VERSION.SDK_INT >= 28 && (info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) != 0)
                m.add(R.drawable.ic_settings, "Widget settings", () -> { try { widgets.startAppWidgetConfigureActivityForResult(this, i.widgetId, 0, 0, null); } catch (RuntimeException e) { say("This widget has no settings"); } });
            m.add(R.drawable.ic_trash, "Remove", () -> change(i.type == Item.WIDGET ? "Widget removed" : "Tile removed", () -> store.remove(i)));
        }
        show(m, place(v));
    }

    /** The menu for a long press on empty space. */
    void homeMenu(float x, float y) {
        if (busy()) return;
        int[] b = new int[2];
        root.getLocationOnScreen(b);
        PopMenu m = new PopMenu(this, this::closeMenu);
        m.add(R.drawable.ic_grid, "Add a widget", this::openPicker);
        m.add(R.drawable.ic_image, "Wallpaper", () -> go(new Intent(Intent.ACTION_SET_WALLPAPER)));
        m.add(R.drawable.ic_settings, "Perigee settings", () -> startActivity(new Intent(this, SettingsActivity.class)));
        m.line();
        m.add(R.drawable.ic_az, "Sort all apps by name", () -> arrange(Store.BY_NAME));
        m.add(R.drawable.ic_palette, "Sort all apps by colour", () -> arrange(Store.BY_COLOR));
        m.add(R.drawable.ic_folder, "Sort all apps into folders", () -> arrange(Store.IN_FOLDERS));
        show(m, new RectF(x - b[0], y - b[1], x - b[0], y - b[1]));
    }

    private void go(Intent i) {
        try { startActivity(i); } catch (RuntimeException e) { say("No app on this phone can do that"); }
    }

    private void arrange(int how) {
        change("Apps sorted", () -> store.arrange(how, repo.apps));
        workspace.go(0);
    }

    /** Runs a change to the layout and offers to undo it. */
    private void change(String said, Runnable r) {
        String was = store.snapshot();
        r.run();
        store.dropEmptyPages();
        store.save();
        rebuild(false);
        say(said, "Undo", () -> {
            try { store.restore(was); } catch (org.json.JSONException e) { return; }
            store.save();
            rebuild(false);
        });
    }

    private void hide(Item i) {
        String name = Cell.nameOf(this, i), was = store.snapshot();
        closeFolder();
        Prefs.hide(this, i.key, true);
        store.remove(i);
        store.dropEmptyPages();
        store.save();
        rebuild(false);
        say(name + " is hidden. Search still finds it", "Undo", () -> {
            Prefs.hide(this, i.key, false);
            try { store.restore(was); } catch (org.json.JSONException e) { return; }
            store.save();
            rebuild(false);
        });
    }

    private interface Text { void done(String s); }

    private void ask(String title, String now, boolean lines, Text t) {
        EditText e = new EditText(this);
        e.setText(now);
        e.setSelection(e.length());
        if (!lines) e.setSingleLine();
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(e);
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title).setView(f)
                .setPositiveButton("Save", (x, n) -> t.done(e.getText().toString().trim())).setNegativeButton("Cancel", null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.show();
        e.requestFocus();
    }

    private void rename(Item i) {
        ask("Rename", Cell.nameOf(this, i), false, s -> {
            i.title = s;
            store.save();
            if (folder != null) closeFolder(); else rebuild(false);
        });
    }

    void editNote(Item i) { ask("Note", i.title, true, s -> { i.title = s; store.save(); rebuild(false); }); }

    // ---- widgets ----

    private void openPicker() {
        picker = new WidgetPicker(this, geo.pillTop + geo.pillHeight, geo.bottom, new WidgetPicker.Picked() {
            @Override public void widget(AppWidgetProviderInfo i) { closePicker(); addWidget(i); }
            @Override public void tile(String key) {
                closePicker();
                Item t = Item.of(Item.TILE, key);
                t.w = key.equals("clock") ? store.cols : Math.min(2, store.cols);
                t.h = 2;
                put(t);
            }
        });
        root.addView(picker, root.indexOfChild(shade), new FrameLayout.LayoutParams(-1, -1));
    }

    private void closePicker() {
        WidgetPicker p = picker;
        if (p == null) return;
        picker = null;
        p.animate().alpha(0).translationY(dp(60)).setDuration(140).withEndAction(() -> root.removeView(p));
    }

    private void put(Item i) {
        store.place(i, workspace.current());
        store.save();
        int page = i.page;
        rebuild(false);
        workspace.post(() -> workspace.go(page));
    }

    int[] span(AppWidgetProviderInfo i) {
        CellPage p = workspace.currentPage();
        float cw = p == null || p.getWidth() == 0 ? dp(72) : p.cw(), ch = p == null || p.getHeight() == 0 ? dp(96) : p.ch();
        int w = (int) Math.ceil((i.minWidth + dp(8)) / cw), h = (int) Math.ceil((i.minHeight + dp(8)) / ch);
        if (Build.VERSION.SDK_INT >= 31 && i.targetCellWidth > 0 && i.targetCellHeight > 0) { w = i.targetCellWidth; h = i.targetCellHeight; }
        return new int[]{Math.max(1, Math.min(store.cols, w)), Math.max(1, Math.min(store.rows, h))};
    }

    private void addWidget(AppWidgetProviderInfo i) {
        pendingInfo = i;
        pendingId = widgets.allocateAppWidgetId();
        if (widgetManager.bindAppWidgetIdIfAllowed(pendingId, i.getProfile(), i.provider, null)) { configure(); return; }
        Intent ask = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, i.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, i.getProfile());
        startActivityForResult(ask, BIND);
    }

    private void configure() {
        AppWidgetProviderInfo i = widgetManager.getAppWidgetInfo(pendingId);
        boolean optional = i != null && Build.VERSION.SDK_INT >= 28 && (i.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
        if (i != null && i.configure != null && !optional) {
            try { widgets.startAppWidgetConfigureActivityForResult(this, pendingId, 0, CONFIGURE, null); return; }
            catch (RuntimeException ignored) { }
        }
        finishWidget();
    }

    private void finishWidget() {
        AppWidgetProviderInfo i = widgetManager.getAppWidgetInfo(pendingId);
        if (i == null) return;
        Item w = Item.of(Item.WIDGET, i.provider.flattenToShortString());
        w.widgetId = pendingId;
        int[] s = span(i);
        w.w = s[0];
        w.h = s[1];
        pendingId = -1;
        pendingInfo = null;
        put(w);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == ROLE) { offerSetup(); return; }
        if (req != BIND && req != CONFIGURE || pendingId < 0) return;
        if (res != RESULT_OK) {
            widgets.deleteAppWidgetId(pendingId);
            pendingId = -1;
            return;
        }
        if (req == BIND) configure(); else finishWidget();
    }

    private void startResize(Item i) {
        resize = new ResizeFrame(this, i);
        root.addView(resize, root.indexOfChild(shade), new FrameLayout.LayoutParams(-1, -1));
    }

    void endResize() {
        if (resize == null) return;
        root.removeView(resize);
        resize = null;
        store.save();
    }

    // ---- messages and setup ----

    void say(String s) { say(s, null, null); }

    private void say(String s, String action, Runnable r) {
        if (snack != null) root.removeView(snack);
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setBackground(Ui.round(Ui.panel(this), dp(24)));
        v.setElevation(dp(8));
        TextView t = Ui.label(this, s, 14, Ui.text(this));
        t.setPadding(dp(20), dp(15), dp(20), dp(15));
        v.addView(t);
        View me = snack = v;
        if (action != null) {
            TextView b = Ui.button(this, action, 0, Ui.accent(this), () -> { root.removeView(me); if (snack == me) snack = null; r.run(); });
            v.addView(b);
        }
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.setMargins(dp(16), 0, dp(16), geo.bottom + dp(Prefs.iconDp(this) + 56));
        root.addView(v, p);
        v.setAlpha(0);
        v.setTranslationY(dp(16));
        v.animate().alpha(1).translationY(0).setDuration(160);
        v.postDelayed(() -> { if (snack == me) { snack = null; me.animate().alpha(0).setDuration(160).withEndAction(() -> root.removeView(me)); } }, action == null ? 2600 : 6000);
    }

    void lock() {
        if (!OverlayService.act(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN))
            say("Double-tap locks the phone once Perigee island is on", "Settings", () -> startActivity(new Intent(this, SettingsActivity.class)));
    }

    /** One quiet line above the dock until setup is done or dismissed. */
    private void offerSetup() {
        int left = Setup.left(this);
        boolean want = left > 0 && !Prefs.setupHidden(this);
        if (setup != null) { behind.removeView(setup); setup = null; }
        dots.setVisibility(want ? View.INVISIBLE : View.VISIBLE);
        if (!want) return;
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setBackground(Ui.press(this, Ui.accent(this), dp(22)));
        TextView t = Ui.medium(Ui.label(this, left == 1 ? "Finish setup, 1 step left" : "Finish setup, " + left + " steps left", 14, Ui.onAccent(this)));
        t.setPadding(dp(18), 0, dp(4), 0);
        v.addView(t);
        View x = Ui.iconButton(this, R.drawable.ic_x, Ui.onAccent(this), "Hide this", () -> {
            Prefs.of(this).edit().putBoolean("setupHidden", true).apply();
            offerSetup();
            say("You can finish setup later in Perigee settings");
        });
        v.addView(x, new LinearLayout.LayoutParams(dp(42), dp(42)));
        v.setOnClickListener(y -> startActivity(new Intent(this, SettingsActivity.class)));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, dp(42), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.bottomMargin = geo.bottom + dp(Prefs.iconDp(this) + 24);
        behind.addView(setup = v, p);
    }

    // ---- island and shade ----

    @Override public void openShade() { shade.open(true); }
    @Override public void room(int w, int h) {
        if (strip == null || island == null) return;
        strip.leftOf = island.reach(false);
        strip.rightOf = island.reach(true);
        strip.invalidate();
    }
    @Override public void shadeMoved(float p) {
        if (behind == null) return;
        veil(p);
        if (island != null) island.setAlpha(1 - Ui.clamp(p * 1.6f, 0, 1));
        if (island != null) island.setVisibility(p > .95f ? View.INVISIBLE : View.VISIBLE);
    }
    @Override public void shadeClosed() { }

    /** Which page you are on. */
    private static final class Dots extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float at;
        private int n = 1;

        Dots(Context c) { super(c); }

        void at(float a, int count) { at = a; n = count; invalidate(); }

        @Override protected void onDraw(android.graphics.Canvas k) {
            if (n < 2) return;
            float s = Ui.dp(getContext(), 6), g = Ui.dp(getContext(), 6), wide = Ui.dp(getContext(), 14), total = (n - 1) * (s + g) + wide, x = (getWidth() - total) / 2, y = getHeight() / 2f;
            for (int i = 0; i < n; i++) {
                float f = Math.max(0, 1 - Math.abs(at - i)), w = s + (wide - s) * f;
                p.setColor(Ui.alpha(0xFFFFFFFF, .42f + .58f * f));
                k.drawRoundRect(x, y - s / 2, x + w, y + s / 2, s / 2, s / 2, p);
                x += w + g;
            }
        }
    }
}
