package com.dirty.init.initkit;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.DisplayMetrics;

public final class Theme {
    public boolean dark = true;
    public float density = 3f;
    public Typeface mono = Typeface.MONOSPACE;
    public Typeface sans = Typeface.SANS_SERIF;
    public Typeface sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);

    // Dynamic palette
    public int bg;
    public int surface;
    public int surfaceAlt;
    public int cardBorder;
    public int textPrimary;
    public int textSecondary;
    public int textMuted;
    public int accent;
    public int accentSoft;
    public int accentText;
    public int green;
    public int greenSoft;
    public int amber;
    public int amberSoft;
    public int red;
    public int redSoft;
    public int purple;
    public int purpleSoft;
    public int dockBg;
    public int dockBorder;
    public int termBg;
    public int termText;

    public Theme(Context ctx, boolean dark) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        this.density = dm.density;
        try {
            Typeface tf = Typeface.createFromAsset(ctx.getAssets(), "fonts/JetBrainsMono-Regular.ttf");
            if (tf != null) this.mono = tf;
        } catch (Throwable ignored) {
            this.mono = Typeface.MONOSPACE;
        }
        apply(dark);
    }

    public void apply(boolean dark) {
        this.dark = dark;
        if (dark) {
            bg = Color.parseColor("#0B0E14");
            surface = Color.parseColor("#131823");
            surfaceAlt = Color.parseColor("#1A2232");
            cardBorder = Color.parseColor("#243047");
            textPrimary = Color.parseColor("#F1F5F9");
            textSecondary = Color.parseColor("#94A3B8");
            textMuted = Color.parseColor("#64748B");
            accent = Color.parseColor("#38BDF8");
            accentSoft = Color.parseColor("#1A38BDF8");
            accentText = Color.parseColor("#082F49");
            green = Color.parseColor("#34D399");
            greenSoft = Color.parseColor("#1F34D399");
            amber = Color.parseColor("#FBBF24");
            amberSoft = Color.parseColor("#1FFBBF24");
            red = Color.parseColor("#F87171");
            redSoft = Color.parseColor("#1FF87171");
            purple = Color.parseColor("#A78BFA");
            purpleSoft = Color.parseColor("#1FA78BFA");
            dockBg = Color.parseColor("#EB131A26");
            dockBorder = Color.parseColor("#334155");
            termBg = Color.parseColor("#070A0F");
            termText = Color.parseColor("#D6F5E3");
        } else {
            bg = Color.parseColor("#F2F4F8");
            surface = Color.parseColor("#FFFFFF");
            surfaceAlt = Color.parseColor("#EEF2F7");
            cardBorder = Color.parseColor("#DCE3EE");
            textPrimary = Color.parseColor("#0F172A");
            textSecondary = Color.parseColor("#475569");
            textMuted = Color.parseColor("#64748B");
            accent = Color.parseColor("#0284C7");
            accentSoft = Color.parseColor("#180284C7");
            accentText = Color.parseColor("#FFFFFF");
            green = Color.parseColor("#059669");
            greenSoft = Color.parseColor("#18059669");
            amber = Color.parseColor("#D97706");
            amberSoft = Color.parseColor("#18D97706");
            red = Color.parseColor("#DC2626");
            redSoft = Color.parseColor("#18DC2626");
            purple = Color.parseColor("#7C3AED");
            purpleSoft = Color.parseColor("#187C3AED");
            dockBg = Color.parseColor("#F2FFFFFF");
            dockBorder = Color.parseColor("#CBD5E1");
            termBg = Color.parseColor("#0F172A");
            termText = Color.parseColor("#D6F5E3");
        }
    }

    public int dp(float v) {
        return Math.round(v * density);
    }
}
