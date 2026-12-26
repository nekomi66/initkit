package com.dirty.init.initkit;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

public final class Config {
    private static final String PREF = "initkit_prefs";
    private final SharedPreferences sp;

    public Config(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (getApiToken().isEmpty()) {
            rotateApiToken();
        }
    }

    public boolean isDarkTheme() {
        return sp.getBoolean("dark_theme", true);
    }

    public void setDarkTheme(boolean dark) {
        sp.edit().putBoolean("dark_theme", dark).apply();
    }

    public boolean isKeepAwake() {
        return sp.getBoolean("keep_awake", true);
    }

    public void setKeepAwake(boolean v) {
        sp.edit().putBoolean("keep_awake", v).apply();
    }

    public boolean isConfirmPayloadSwitch() {
        return sp.getBoolean("confirm_switch", true);
    }

    public void setConfirmPayloadSwitch(boolean v) {
        sp.edit().putBoolean("confirm_switch", v).apply();
    }

    public int getTermFontSize() {
        return sp.getInt("term_font", 12);
    }

    public void setTermFontSize(int spSize) {
        int clamped = Math.max(10, Math.min(18, spSize));
        sp.edit().putInt("term_font", clamped).apply();
    }

    public int getTermMaxLines() {
        return sp.getInt("term_lines", 400);
    }

    public void setTermMaxLines(int lines) {
        sp.edit().putInt("term_lines", Math.max(100, Math.min(2000, lines))).apply();
    }

    public boolean isApiEnabled() {
        return sp.getBoolean("api_enabled", false);
    }

    public void setApiEnabled(boolean enabled) {
        sp.edit().putBoolean("api_enabled", enabled).apply();
    }

    public int getApiPort() {
        return sp.getInt("api_port", 8080);
    }

    public void setApiPort(int port) {
        int p = (port >= 1024 && port <= 65535) ? port : 8080;
        sp.edit().putInt("api_port", p).apply();
    }

    public String getApiToken() {
        return sp.getString("api_token", "");
    }

    public String rotateApiToken() {
        byte[] bytes = new byte[12];
        new SecureRandom().nextBytes(bytes);
        StringBuilder sb = new StringBuilder(24);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xff));
        }
        String token = sb.toString();
        sp.edit().putString("api_token", token).apply();
        return token;
    }
}
