package com.dirty.init.initkit;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public final class AssetInstaller {
    private AssetInstaller() {}

    public static File ensureAssetExtracted(Context ctx, String assetName, String targetName) throws Exception {
        File dir = new File(ctx.getFilesDir(), "tools");
        if (!dir.exists()) dir.mkdirs();
        File out = new File(dir, targetName);
        copyAsset(ctx, assetName, out);
        out.setExecutable(true, false);
        out.setReadable(true, false);
        return out;
    }

    public static File extractCliToAccessiblePath(Context ctx) throws Exception {
        // First copy to app private files/tools/dirtyinit
        File priv = ensureAssetExtracted(ctx, "dirtyinit", "dirtyinit");
        // Also try copying to Download/dirtyinit if accessible
        try {
            File dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dlDir != null && (dlDir.exists() || dlDir.mkdirs()) && dlDir.canWrite()) {
                File pub = new File(dlDir, "dirtyinit");
                copyAsset(ctx, "dirtyinit", pub);
                return pub;
            }
        } catch (Exception ignored) {
        }
        return priv;
    }

    public static File ensureHwScript(Context ctx) throws Exception {
        return ensureAssetExtracted(ctx, "dirtyinit-hw.sh", "dirtyinit-hw.sh");
    }

    private static void copyAsset(Context ctx, String assetName, File dst) throws Exception {
        try (InputStream in = ctx.getAssets().open(assetName);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
        }
    }
}
