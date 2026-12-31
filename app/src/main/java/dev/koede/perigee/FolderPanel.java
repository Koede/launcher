package dev.koede.perigee;

import android.annotation.SuppressLint;
import android.graphics.RectF;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** An open folder. */
@SuppressLint("ViewConstructor")
final class FolderPanel extends FrameLayout {
    private final HomeActivity a;
    final Item folder;
    private final LinearLayout box;
    private final EditText title;

    FolderPanel(HomeActivity a, Item folder, RectF from, int top) {
        super(a);
        this.a = a;
        this.folder = folder;
        box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(16), dp(12), dp(14));
        box.setBackground(Ui.round(Ui.alpha(Ui.panel(a), .94f), dp(32)));
        title = new EditText(a);
        title.setText(folder.title);
        title.setHint("Name this folder");
        title.setTypeface(Ui.display(a));
        title.setTextSize(24);
        title.setTextColor(Ui.text(a));
        title.setHintTextColor(Ui.alpha(Ui.dim(a), .7f));
        title.setBackground(null);
        title.setSingleLine();
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        title.setImeOptions(EditorInfo.IME_ACTION_DONE);
        title.setPadding(dp(12), 0, dp(12), dp(10));
        title.setOnEditorActionListener((v, id, e) -> { keep(); title.clearFocus(); a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0); return true; });
        setFocusableInTouchMode(true);
        box.addView(title);
        int cols = Math.min(4, Math.max(3, a.store.cols - 1)), n = folder.children.size();
        int width = Math.min(a.root.getWidth() - dp(40), dp(400)), cw = (width - dp(24)) / cols, ch = dp(Prefs.iconDp(a) + 38);
        GridLayout g = new GridLayout(a);
        g.setColumnCount(cols);
        for (Item i : folder.children) {
            Cell v = new Cell(a, i, true);
            v.setTag(i);
            a.wire(v, i);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = cw;
            p.height = ch;
            g.addView(v, p);
        }
        int lines = (n + cols - 1) / cols, max = Math.max(1, (a.root.getHeight() - top - dp(220)) / ch);
        ScrollView s = new ScrollView(a);
        s.setVerticalScrollBarEnabled(false);
        s.addView(g);
        box.addView(s, new LinearLayout.LayoutParams(-1, Math.min(lines, max) * ch));
        int h = Math.min(lines, max) * ch + dp(84);
        LayoutParams p = new LayoutParams(width, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        p.topMargin = (int) Ui.clamp(from.centerY() - h / 2f, top + dp(8), Math.max(top + dp(8), a.root.getHeight() - h - dp(48)));
        addView(box, p);
        box.setPivotX(from.centerX() - (a.root.getWidth() - width) / 2f);
        box.setPivotY(from.centerY() - p.topMargin);
        box.setScaleX(.4f);
        box.setScaleY(.4f);
        box.setAlpha(0);
        box.animate().scaleX(1).scaleY(1).alpha(1).setDuration(210).setInterpolator(new android.view.animation.DecelerateInterpolator(2));
        requestFocus();
    }

    private int dp(float v) { return Ui.dp(getContext(), v); }

    private void keep() {
        String s = title.getText().toString().trim();
        if (s.equals(folder.title)) return;
        folder.title = s;
        a.store.save();
    }

    void close(Runnable done) {
        keep();
        a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        box.animate().scaleX(.5f).scaleY(.5f).alpha(0).setDuration(130).withEndAction(done);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) a.closeFolder();
        return true;
    }
}
