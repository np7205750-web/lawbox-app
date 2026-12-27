package com.lawbox.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;

/** 配色与形状。纸色底 + 金线，法典主题。 */
public final class Theme {

    public static final int BG = 0xFFF7F4EC;
    public static final int CARD = 0xFFFFFFFF;
    public static final int CARD_PRESSED = 0xFFF1ECDF;
    public static final int STROKE = 0xFFE3DCCC;
    public static final int TEXT = 0xFF23211C;
    public static final int TEXT_DIM = 0xFF6E675C;
    public static final int ACCENT = 0xFFC8A24A;
    public static final int ACCENT_PRESSED = 0xFFB8933C;
    public static final int ACCENT_DEEP = 0xFFF5EBD2;
    public static final int DANGER = 0xFFB3261E;
    public static final int WARN = 0xFFB07D00;

    private Theme() {
    }

    public static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics());
    }

    public static GradientDrawable round(Context c, int fill, int radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (strokeColor != 0) {
            d.setStroke(dp(c, 1), strokeColor);
        }
        return d;
    }

    public static StateListDrawable states(Context c, int normal, int pressed, int radiusDp,
                                           int strokeColor) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed},
                round(c, pressed, radiusDp, strokeColor));
        s.addState(new int[]{}, round(c, normal, radiusDp, strokeColor));
        return s;
    }

    public static ColorStateList tint(int color) {
        return ColorStateList.valueOf(color);
    }

    public static int statusBarHeight(Context c) {
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? c.getResources().getDimensionPixelSize(id) : dp(c, 24);
    }
}
