package com.dirty.init.initkit;

import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public final class InitShellClient {
    public static final int MODE_INIT = 0;
    public static final int MODE_LOCAL = 1;

    public interface Callback {
        void onResult(String output, boolean ok);
    }

    public interface StateListener {
        void onChannelState(boolean ready, String message);
    }

    private static final class Pending {
        final String cmd;
        final Callback cb;
        volatile boolean done;
        Pending(String cmd, Callback cb) {
            this.cmd = cmd;
            this.cb = cb;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<Pending> queue = new LinkedBlockingQueue<>();
    private final StringBuilder buffer = new StringBuilder();
    private volatile boolean started = false;
    private volatile boolean closed = false;
    private volatile boolean initReady = false;
    private volatile Pending activePending = null;
    private volatile OutputStream writer = null;
    private volatile StateListener stateListener = null;

    public static boolean channelFilesExist() {
        return new File("/dev/di_in").exists() && new File("/dev/di_out").exists();
    }

    public boolean isInitReady() {
        return initReady;
    }

    public void setStateListener(StateListener l) {
        this.stateListener = l;
    }

    public synchronized void startIfNeeded() {
        if (started && !closed) return;
        if (!channelFilesExist()) return;
        started = true;
        closed = false;

        Thread readerThread = new Thread(this::readerLoop, "initkit-chan-rd");
        readerThread.setDaemon(true);
        readerThread.start();

        Thread writerThread = new Thread(this::writerLoop, "initkit-chan-wr");
        writerThread.setDaemon(true);
        writerThread.start();

        // Probe readiness
        run("echo __DI_READY__", MODE_INIT, (out, ok) -> {
            if (ok && out != null && out.contains("__DI_READY__")) {
                initReady = true;
                notifyState(true, "Init Shell 通道已就绪");
            }
        });
    }

    public void close() {
        closed = true;
        initReady = false;
        try {
            if (writer != null) writer.close();
        } catch (Exception ignored) {
        }
    }

    public void run(String command, int mode, Callback cb) {
        if (command == null || command.trim().isEmpty()) {
            deliver(cb, "", true);
            return;
        }
        if (mode == MODE_LOCAL) {
            runLocal(command, cb);
            return;
        }
        if (!channelFilesExist()) {
            deliver(cb, "[离线] Init Shell 通道未激活，请先在「控制台」点击「激活 Init Shell 通道」", false);
            return;
        }
        startIfNeeded();
        queue.offer(new Pending(command, cb));
    }

    private void writerLoop() {
        try {
            OutputStream out = new FileOutputStream("/dev/di_in");
            writer = out;
            while (!closed) {
                Pending p = queue.poll(500, TimeUnit.MILLISECONDS);
                if (p == null) continue;
                activePending = p;
                synchronized (buffer) {
                    buffer.setLength(0);
                }
                out.write((p.cmd + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                // Arm 12-second timeout
                final Pending snap = p;
                main.postDelayed(() -> {
                    if (!snap.done && activePending == snap) {
                        snap.done = true;
                        activePending = null;
                        String partial;
                        synchronized (buffer) {
                            partial = buffer.toString();
                            buffer.setLength(0);
                        }
                        if (partial.isEmpty()) {
                            partial = "[超时] 等待 Init 通道响应超时（请确认通道已触发）";
                        } else {
                            partial = partial + "\n[超时] 命令执行超过 12 秒";
                        }
                        deliver(snap.cb, partial, false);
                    }
                }, 12000);
                // Wait until current command finishes before sending next
                while (!p.done && !closed) {
                    Thread.sleep(25);
                }
            }
        } catch (Throwable t) {
            initReady = false;
            started = false;
            notifyState(false, "通道写入异常: " + t.getMessage());
            Pending p = activePending;
            if (p != null && !p.done) {
                p.done = true;
                activePending = null;
                deliver(p.cb, "[通道错误] " + t.getMessage(), false);
            }
        }
    }

    private void readerLoop() {
        try (FileInputStream in = new FileInputStream("/dev/di_out")) {
            byte[] buf = new byte[4096];
            while (!closed) {
                int n = in.read(buf);
                if (n < 0) break;
                if (n == 0) continue;
                String chunk = new String(buf, 0, n, StandardCharsets.UTF_8);
                feed(chunk);
            }
        } catch (Throwable t) {
            initReady = false;
            started = false;
            notifyState(false, "通道读取异常: " + t.getMessage());
        }
    }

    private void feed(String chunk) {
        String completed = null;
        synchronized (buffer) {
            buffer.append(chunk);
            int idx = buffer.indexOf("__D__");
            if (idx >= 0) {
                completed = buffer.substring(0, idx);
                buffer.delete(0, idx + 5);
                if (completed.endsWith("\n")) {
                    completed = completed.substring(0, completed.length() - 1);
                }
            }
        }
        if (completed != null) {
            Pending p = activePending;
            if (p != null && !p.done) {
                p.done = true;
                activePending = null;
                initReady = true;
                deliver(p.cb, completed, true);
            }
        }
    }

    private void runLocal(String command, Callback cb) {
        Thread t = new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            boolean ok = false;
            try {
                ProcessBuilder pb = new ProcessBuilder("/system/bin/sh", "-c", command);
                pb.redirectErrorStream(true);
                Process proc = pb.start();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (sb.length() > 0) sb.append('\n');
                        sb.append(line);
                    }
                }
                int code = proc.waitFor();
                ok = (code == 0);
                if (sb.length() == 0 && !ok) {
                    sb.append("[退出码 ").append(code).append("]");
                }
            } catch (Throwable e) {
                sb.append("[执行失败] ").append(e.getMessage());
            }
            deliver(cb, sb.toString(), ok);
        }, "initkit-local-sh");
        t.setDaemon(true);
        t.start();
    }

    private void deliver(Callback cb, String output, boolean ok) {
        if (cb == null) return;
        main.post(() -> cb.onResult(output, ok));
    }

    private void notifyState(boolean ready, String msg) {
        StateListener l = stateListener;
        if (l != null) {
            main.post(() -> l.onChannelState(ready, msg));
        }
    }
}
