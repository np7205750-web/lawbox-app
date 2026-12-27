package com.lawbox.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** 视图工厂。全部代码构建，仓库里没有布局 XML。 */
public final class Ui {

    private Ui() {
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static TextView text(Context c, String s, float sp, int color) {
        return text(c, s, sp, color, false);
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView mono(Context c, String s, float sp, int color) {
        TextView t = text(c, s, sp, color, false);
        t.setTypeface(Typeface.MONOSPACE);
        return t;
    }

    public static TextView button(Context c, String s, boolean primary) {
        TextView b = new TextView(c);
        b.setText(s);
        b.setTextSize(14.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Theme.dp(c, 18), Theme.dp(c, 12), Theme.dp(c, 18), Theme.dp(c, 12));
        if (primary) {
            b.setTextColor(0xFF07130C);
            b.setBackground(Theme.states(c, Theme.ACCENT, Theme.ACCENT_PRESSED, 12, 0));
        } else {
            b.setTextColor(Theme.TEXT);
            b.setBackground(Theme.states(c, Theme.CARD, Theme.CARD_PRESSED, 12, Theme.STROKE));
        }
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    public static TextView chip(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(13f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Theme.dp(c, 10), Theme.dp(c, 9), Theme.dp(c, 10), Theme.dp(c, 9));
        setChipSelected(t, false, c);
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    public static void setChipSelected(TextView chip, boolean on, Context c) {
        if (on) {
            chip.setTextColor(0xFF07130C);
            chip.setBackground(Theme.round(c, Theme.ACCENT, 10, 0));
            chip.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            chip.setTextColor(Theme.TEXT_DIM);
            chip.setBackground(Theme.round(c, Theme.CARD, 10, Theme.STROKE));
            chip.setTypeface(Typeface.DEFAULT);
        }
    }

    public static EditText input(Context c, String hint, int lines) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(Theme.TEXT_DIM);
        e.setTextColor(Theme.TEXT);
        e.setTextSize(13.5f);
        e.setTypeface(Typeface.MONOSPACE);
        e.setBackground(Theme.round(c, Theme.BG, 10, Theme.STROKE));
        e.setPadding(Theme.dp(c, 12), Theme.dp(c, 10), Theme.dp(c, 12), Theme.dp(c, 10));
        e.setMinLines(lines);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return e;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setBackground(Theme.states(c, Theme.CARD, Theme.CARD, 16, Theme.STROKE));
        int p = Theme.dp(c, 16);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Theme.STROKE);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(c, 1)));
        return v;
    }

    public static void add(LinearLayout parent, View child, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Theme.dp(parent.getContext(), topMarginDp);
        parent.addView(child, lp);
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }

    public static void copy(Context c, String s) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("lawbox", s));
            toast(c, "已复制");
        }
    }
}
