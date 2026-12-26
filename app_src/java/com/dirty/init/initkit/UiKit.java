package com.dirty.init.initkit;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class UiKit {
    private UiKit() {}

    public static GradientDrawable roundRect(int fillColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    public static RippleDrawable rippleRoundRect(int fillColor, int rippleColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable content = roundRect(fillColor, strokeColor, strokePx, radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, content);
    }

    public static LinearLayout card(Context ctx, Theme t) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(roundRect(t.surface, t.cardBorder, t.dp(1), t.dp(18)));
        int p = t.dp(16);
        box.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = t.dp(12);
        box.setLayoutParams(lp);
        return box;
    }

    public static TextView sectionTitle(Context ctx, Theme t, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(t.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(t.sansBold);
        tv.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = t.dp(6);
        lp.bottomMargin = t.dp(8);
        lp.leftMargin = t.dp(4);
        tv.setLayoutParams(lp);
        return tv;
    }

    public static TextView pillBadge(Context ctx, Theme t, String text, int fg, int bg) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(t.sansBold);
        tv.setBackground(roundRect(bg, 0, 0, t.dp(999)));
        tv.setPadding(t.dp(10), t.dp(4), t.dp(10), t.dp(4));
        return tv;
    }

    public static TextView button(Context ctx, Theme t, String label, int bg, int fg, int stroke, View.OnClickListener onClick) {
        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTextColor(fg);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(t.sansBold);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(t.dp(44));
        btn.setPadding(t.dp(14), t.dp(10), t.dp(14), t.dp(10));
        btn.setBackground(rippleRoundRect(bg, 0x33FFFFFF, stroke, stroke == 0 ? 0 : t.dp(1), t.dp(13)));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(onClick);
        return btn;
    }

    public static TextView chip(Context ctx, Theme t, String label, int bg, int fg, View.OnClickListener onClick) {
        TextView c = new TextView(ctx);
        c.setText(label);
        c.setTextColor(fg);
        c.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        c.setTypeface(t.sansBold);
        c.setGravity(Gravity.CENTER);
        c.setPadding(t.dp(12), t.dp(7), t.dp(12), t.dp(7));
        c.setBackground(rippleRoundRect(bg, 0x26FFFFFF, t.cardBorder, t.dp(1), t.dp(999)));
        c.setClickable(true);
        c.setFocusable(true);
        c.setOnClickListener(onClick);
        return c;
    }

    public static LinearLayout actionRow(Context ctx, Theme t, String title, String subtitle, String btnLabel, int btnBg, int btnFg, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, t.dp(8), 0, t.dp(8));

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        llp.rightMargin = t.dp(10);
        left.setLayoutParams(llp);

        TextView t1 = new TextView(ctx);
        t1.setText(title);
        t1.setTextColor(t.textPrimary);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t1.setTypeface(t.sansBold);
        left.addView(t1);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView t2 = new TextView(ctx);
            t2.setText(subtitle);
            t2.setTextColor(t.textSecondary);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            t2.setPadding(0, t.dp(2), 0, 0);
            left.addView(t2);
        }

        TextView btn = button(ctx, t, btnLabel, btnBg, btnFg, 0, onClick);
        btn.setMinHeight(t.dp(36));
        btn.setPadding(t.dp(14), t.dp(7), t.dp(14), t.dp(7));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);

        row.addView(left);
        row.addView(btn);
        return row;
    }

    public static View divider(Context ctx, Theme t) {
        View v = new View(ctx);
        v.setBackgroundColor(t.cardBorder);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, t.dp(0.8f)));
        lp.topMargin = t.dp(4);
        lp.bottomMargin = t.dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    public static Switch styledSwitch(Context ctx, Theme t, boolean checked) {
        Switch sw = new Switch(ctx);
        sw.setChecked(checked);
        return sw;
    }

    public static void copyToClipboard(Context ctx, String label, String text, String toastMsg) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
                Toast.makeText(ctx, toastMsg, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception ignored) {
        }
    }
}
