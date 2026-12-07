/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Small helpers for the dark interface of the design mockup. */
final class Ui {
    private Ui() { }

    static final int BG = 0xFF0E1012, SURFACE = 0xFF181B1F, LINE = 0xFF3A3F45,
            TEXT = 0xFFF2F3F4, MUTED = 0xFFC3C7CC, ACCENT = 0xFFF2A33A, ACCENT_DARK = 0xFF2A2013,
            ACCENT_TEXT = 0xFFFFC777;
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    static GradientDrawable shape(Context c, int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radius));
        g.setStroke(dp(c, 1), stroke);
        return g;
    }

    static Button button(Context c, CharSequence s, boolean primary, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTextColor(primary ? 0xFF17120A : TEXT);
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(c, 12), 0, dp(c, 12), 0);
        b.setBackground(shape(c, primary ? ACCENT : SURFACE, primary ? ACCENT : LINE, 8));
        b.setStateListAnimator(null);
        b.setOnClickListener(l);
        return b;
    }

    /** About 60 % of a normal button: for rows of actions below a picture. */
    static Button smallButton(Context c, CharSequence s, boolean primary, View.OnClickListener l) {
        Button b = button(c, s, primary, l);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setMinHeight(dp(c, 32));
        b.setMinimumHeight(dp(c, 32));
        b.setPadding(dp(c, 6), 0, dp(c, 6), 0);
        return b;
    }

    static Button chip(Context c, CharSequence s, boolean on, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTextColor(on ? ACCENT_TEXT : TEXT);
        b.setMinHeight(dp(c, 44));
        b.setMinimumHeight(dp(c, 44));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        b.setBackground(shape(c, on ? ACCENT_DARK : SURFACE, on ? ACCENT : LINE, 22));
        b.setStateListAnimator(null);
        b.setOnClickListener(l);
        b.setContentDescription(s);
        b.setSelected(on);
        return b;
    }

    static LinearLayout.LayoutParams margins(Context c, int w, int h, float weight, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(dp(c, left), dp(c, top), dp(c, right), dp(c, bottom));
        return p;
    }

    /** Horizontally scrolling chip row; returns the inner row. */
    static LinearLayout chipRow(Context c, ViewGroup parent) {
        HorizontalScrollView s = new HorizontalScrollView(c);
        s.setHorizontalScrollBarEnabled(false);
        LinearLayout r = row(c);
        r.setPadding(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 8));
        s.addView(r);
        parent.addView(s);
        return r;
    }

    static View chipGap(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 6), 1));
        return v;
    }

    static LinearLayout topBar(final Activity a, CharSequence title) {
        LinearLayout bar = row(a);
        bar.setPadding(dp(a, 4), 0, dp(a, 4), 0);
        bar.setMinimumHeight(dp(a, 56));
        Button back = new Button(a);
        back.setText("‹");
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        back.setTextColor(TEXT);
        back.setBackgroundColor(Color.TRANSPARENT);
        back.setStateListAnimator(null);
        back.setContentDescription(a.getString(net.sourceforge.opencamera.R.string.ob_back));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { a.finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));
        TextView t = text(a, title, 16, TEXT);
        t.setSingleLine(true);
        bar.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        return bar;
    }

    static void section(Context c, LinearLayout parent, CharSequence title) {
        TextView t = text(c, title, 13, ACCENT_TEXT);
        t.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 4));
        parent.addView(t);
    }

    private static View rule(Context c) {
        View v = new View(c);
        v.setBackgroundColor(0xFF23272B);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 1));
        return v;
    }

    /** Row with a label, an optional explanation and a switch. */
    static Switch switchRow(Context c, LinearLayout parent, CharSequence label, CharSequence hint, boolean on, android.widget.CompoundButton.OnCheckedChangeListener l) {
        parent.addView(rule(c));
        LinearLayout r = row(c);
        r.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        r.setMinimumHeight(dp(c, 52));
        LinearLayout texts = column(c);
        texts.addView(text(c, label, 15, TEXT));
        if( hint != null )
            texts.addView(text(c, hint, 12, MUTED));
        r.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1f));
        Switch s = new Switch(c);
        s.setChecked(on);
        s.setContentDescription(label);
        s.setOnCheckedChangeListener(l);
        r.addView(s);
        parent.addView(r);
        return s;
    }

    /** Row that shows a value and opens a choice. Returns the value text. */
    static TextView valueRow(Context c, LinearLayout parent, CharSequence label, CharSequence value, View.OnClickListener l) {
        parent.addView(rule(c));
        LinearLayout r = row(c);
        r.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        r.setMinimumHeight(dp(c, 52));
        r.addView(text(c, label, 15, TEXT), new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView v = text(c, value, 13, ACCENT_TEXT);
        v.setGravity(Gravity.END);
        r.addView(v, new LinearLayout.LayoutParams(0, WRAP, 1f));
        r.setOnClickListener(l);
        parent.addView(r);
        return v;
    }

    /** Keeps content clear of the status and navigation bars (Android 15 draws edge to edge). */
    static void setRoot(Activity a, View root) {
        root.setBackgroundColor(BG);
        a.getWindow().setBackgroundDrawableResource(android.R.color.black);
        root.setFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                int l, t, r, b;
                if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ) {
                    android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                    l = i.left; t = i.top; r = i.right; b = i.bottom;
                }
                else {
                    l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop();
                    r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom();
                }
                v.setPadding(l, t, r, b);
                return in;
            }
        });
        a.setContentView(root);
    }

    /** "LightFuse 0.5.0", for picture descriptions. */
    static String appName(Context c) {
        String v = "";
        try {
            v = " " + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        }
        catch(Exception ignored) { }
        return "LightFuse" + v;
    }
}
