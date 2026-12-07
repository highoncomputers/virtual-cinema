package com.buddyapps.virtualcinema;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

/** Small UI helpers: palette, dp, rounded buttons. */
final class U {
    static final int BG = 0xFF07060A;
    static final int BG2 = 0xFF12101A;
    static final int PANEL = 0xFF191623;
    static final int AMBER = 0xFFE8B563;
    static final int AMBER_DIM = 0xFF8A6A38;
    static final int TEXT = 0xFFF4F0E8;
    static final int MUTED = 0xFF9C94A8;
    static final int OK = 0xFF6FCF97;
    static final int WARN = 0xFFE8A65A;
    static final int DANGER = 0xFFE06C6C;

    private U() {}

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable round(Context c, int fill, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    static GradientDrawable roundStroke(Context c, int fill, int stroke, float radiusDp, float wDp) {
        GradientDrawable d = round(c, fill, radiusDp);
        d.setStroke(dp(c, wDp), stroke);
        return d;
    }

    static Button button(Context c, String label, boolean primary) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        int py = dp(c, 14), px = dp(c, 18);
        b.setPadding(px, py, px, py);
        b.setMinHeight(dp(c, 52));
        if (primary) {
            b.setTextColor(0xFF16110A);
            b.setBackground(round(c, AMBER, 14));
        } else {
            b.setTextColor(TEXT);
            b.setBackground(roundStroke(c, 0x22FFFFFF, 0x55FFFFFF, 14, 1));
        }
        b.setStateListAnimator(null);
        b.setElevation(0);
        return b;
    }

    static TextView label(Context c, String text, int sizeSp, int color) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return t;
    }

    static TextView title(Context c, String text, int sizeSp) {
        TextView t = label(c, text, sizeSp, TEXT);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setLetterSpacing(0.08f);
        return t;
    }

    static int alpha(int color, float a) {
        return (color & 0x00FFFFFF) | (Math.round(255 * Math.max(0, Math.min(1, a))) << 24);
    }

    static View spacer(Context c, int dp) {
        View v = new View(c);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(1, dp(c, dp)));
        return v;
    }
}
