package com.dirty.init.initkit;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class FloatingDock extends LinearLayout {
    public interface Listener {
        void onTabSelected(int index);
    }

    private final Theme theme;
    private final Listener listener;
    private final LinearLayout[] tabs = new LinearLayout[4];
    private final TextView[] icons = new TextView[4];
    private final TextView[] labels = new TextView[4];
    private int selected = 0;

    private static final String[] ICONS = {"◈", "⚙", ">_", "☰"};
    private static final String[] TITLES = {"控制台", "工具箱", "终端", "设置"};

    public FloatingDock(Context ctx, Theme theme, Listener listener) {
        super(ctx);
        this.theme = theme;
        this.listener = listener;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        int padH = theme.dp(8);
        int padV = theme.dp(6);
        setPadding(padH, padV, padH, padV);
        setElevation(theme.dp(10));
        setBackground(UiKit.roundRect(theme.dockBg, theme.dockBorder, theme.dp(1), theme.dp(24)));

        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(ctx);
            item.setOrientation(VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(theme.dp(6), theme.dp(7), theme.dp(6), theme.dp(7));
            LayoutParams lp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = theme.dp(2);
            lp.rightMargin = theme.dp(2);
            item.setLayoutParams(lp);
            item.setClickable(true);
            item.setFocusable(true);
            item.setOnClickListener(v -> {
                setSelected(idx);
                if (this.listener != null) this.listener.onTabSelected(idx);
            });

            TextView ic = new TextView(ctx);
            ic.setText(ICONS[i]);
            ic.setGravity(Gravity.CENTER);
            ic.setTextSize(TypedValue.COMPLEX_UNIT_SP, i == 2 ? 14 : 16);
            ic.setTypeface(i == 2 ? theme.mono : theme.sansBold);

            TextView lb = new TextView(ctx);
            lb.setText(TITLES[i]);
            lb.setGravity(Gravity.CENTER);
            lb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            lb.setTypeface(theme.sansBold);
            lb.setPadding(0, theme.dp(2), 0, 0);

            item.addView(ic);
            item.addView(lb);
            addView(item);

            tabs[i] = item;
            icons[i] = ic;
            labels[i] = lb;
        }
        refreshStyles();
    }

    public void setSelected(int idx) {
        this.selected = idx;
        refreshStyles();
    }

    public void refreshStyles() {
        setBackground(UiKit.roundRect(theme.dockBg, theme.dockBorder, theme.dp(1), theme.dp(24)));
        for (int i = 0; i < 4; i++) {
            boolean active = (i == selected);
            tabs[i].setBackground(active
                    ? UiKit.roundRect(theme.accentSoft, 0, 0, theme.dp(18))
                    : null);
            int color = active ? theme.accent : theme.textSecondary;
            icons[i].setTextColor(color);
            labels[i].setTextColor(color);
        }
    }
}
