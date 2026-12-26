package com.dirty.init.service;

import android.content.Context;

/**
 * Compile-time stub matching PayloadManager in classes2.dex.
 * Not packaged into classes3.dex.
 */
public class PayloadManager {
    public interface Listener {
        void onLog(String line);
        void onPayloadState(String state, int progress, String detail);
    }

    public PayloadManager(Context ctx) {
    }

    public boolean isBusy() {
        return false;
    }

    public void deploy(String assetName, int stage, int[] cpuVals, Listener listener) {
    }
}
