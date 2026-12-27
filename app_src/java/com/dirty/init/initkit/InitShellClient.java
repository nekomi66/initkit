package com.dirty.init.initkit;

import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Init Shell 通道客户端（v2.2.1）。
 *
 * 通道对端是 payload_chan.bin 在 init 域里 fork 出来的 mksh 循环：
 *   while read r </dev/di_in; do sh -c "$r" >>/dev/di_out 2>&1; echo __D__ >>/dev/di_out; done
 *
 * v2.2.1 修复：
 *  1) 握手探测不再"只在 startIfNeeded 第一次调用时发一次"。旧版探针超时/丢包后
 *     initReady 会永久为 false，而轮询器每 2s 调用的 startIfNeeded() 因为
 *     started && !closed 直接 return，永远不会再探 —— 表现就是"一直激活不了"。
 *     现在轮询器可反复调用 ensureReady()/probeAsync() 重新握手（带节流）。
 *  2) 写端 new FileOutputStream("/dev/di_in") 会阻塞直到读端 open；读端不在时
 *     写线程会被永久卡死，后续命令全部排队。现在写命令放到独立线程并限时 4s，
 *     超时按"通道未就绪"报错并继续下一轮，不再堵死队列。
 *  3) 用 generation 会话号替代布尔 closed：reconnect()/close() 之后旧读写线程
 *     会立刻失效，不会出现"重连一次 = 两套线程同时读同一个 FIFO"。
 *  4) 命令超时改在后台线程里算，不再依赖主线程 Handler 回调。
 */
public final class InitShellClient {
    public static final int MODE_INIT = 0;
    public static final int MODE_LOCAL = 1;

    private static final String PATH_IN = "/dev/di_in";
    private static final String PATH_OUT = "/dev/di_out";
    private static final String TERMINATOR = "__D__";
    private static final String PROBE_CMD = "echo __DI_READY__";
    private static final String PROBE_TOKEN = "__DI_READY__";

    private static final long CMD_TIMEOUT_MS = 15000L;
    private static final long WRITE_OPEN_TIMEOUT_MS = 4000L;
    private static final long PROBE_MIN_INTERVAL_MS = 1500L;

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

    /** 会话锁：保护 generation / running 的翻转 */
    private final Object sessionLock = new Object();
    /** 会话号：旧线程发现 gen != generation 就自行退出（替代旧版会被重置的 closed 布尔量） */
    private volatile int generation = 0;
    private volatile boolean running = false;

    private volatile boolean initReady = false;
    private volatile Pending activePending = null;
    private volatile RandomAccessFile outRaf = null;
    private volatile StateListener stateListener = null;
    private volatile long lastProbeAt = 0L;
    private volatile boolean probeInFlight = false;

    public static boolean channelFilesExist() {
        return new File(PATH_IN).exists() && new File(PATH_OUT).exists();
    }

    public boolean isInitReady() {
        return initReady;
    }

    public void setStateListener(StateListener l) {
        this.stateListener = l;
    }

    private boolean alive(int gen) {
        return gen == generation;
    }

    // ------------------------------------------------------------------ 会话管理

    public void startIfNeeded() {
        int gen;
        synchronized (sessionLock) {
            if (running) return;
            if (!channelFilesExist()) return;
            running = true;
            initReady = false;
            gen = ++generation;
        }

        Thread readerThread = new Thread(() -> readerLoop(gen), "initkit-chan-rd");
        readerThread.setDaemon(true);
        readerThread.start();

        Thread writerThread = new Thread(() -> writerLoop(gen), "initkit-chan-wr");
        writerThread.setDaemon(true);
        writerThread.start();

        // 首次握手探测
        probeAsync(true);
    }

    /**
     * 供轮询器反复调用：通道未就绪且 FIFO 已出现时，重新发起一次握手探测（带节流）。
     * 旧版 startIfNeeded() 在 started=true 之后就是空操作，导致探测只发生一次。
     */
    public void ensureReady() {
        if (initReady) return;
        if (!channelFilesExist()) return;
        startIfNeeded();
        probeAsync(false);
    }

    public void reconnect() {
        close();
        if (channelFilesExist()) {
            startIfNeeded();
            probeAsync(true);
        } else {
            notifyState(false, "未检测到 " + PATH_IN + " 或 " + PATH_OUT
                    + "，请先激活通道（或锁屏亮屏触发一次 init 日志）");
        }
    }

    public void close() {
        synchronized (sessionLock) {
            running = false;
            generation++;   // 让所有旧线程立刻失效
        }
        initReady = false;
        activePending = null;
        probeInFlight = false;
        queue.clear();
        synchronized (buffer) {
            buffer.setLength(0);
        }
        try {
            if (outRaf != null) outRaf.close();
        } catch (Exception ignored) {
        }
        outRaf = null;
    }

    // ------------------------------------------------------------------ 命令入口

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
            initReady = false;
            deliver(cb, "[离线] 未检测到 /dev/di_in 通道文件。\n"
                    + "1. 请先在「控制台」点击「激活 Init Shell 通道」；\n"
                    + "2. 部署完成后可尝试锁屏亮屏或开关飞行模式触发 init 日志；\n"
                    + "3. 若本次开机已先部署过 ADB 5555，请重启手机后优先激活 Init 通道。", false);
            return;
        }
        startIfNeeded();
        queue.offer(new Pending(command, cb));
    }

    /** 握手探针：重复调用是安全的（节流 + 同一条探针未回之前不重复入队）。 */
    public void probeAsync(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastProbeAt < PROBE_MIN_INTERVAL_MS) return;
        if (probeInFlight) return;
        lastProbeAt = now;
        if (!channelFilesExist()) return;
        probeInFlight = true;
        run(PROBE_CMD, MODE_INIT, (out, ok) -> {
            probeInFlight = false;
            if (ok && out != null && out.contains(PROBE_TOKEN)) {
                initReady = true;
                notifyState(true, "Init Shell 通道已连接并就绪");
            }
        });
    }

    // ------------------------------------------------------------------ 写端

    private void writerLoop(int gen) {
        while (alive(gen)) {
            Pending p;
            try {
                p = queue.poll(300, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                return;
            }
            if (p == null) continue;
            if (!alive(gen)) return;

            activePending = p;
            synchronized (buffer) {
                buffer.setLength(0);
            }

            // 写命令放进独立线程并限时：读端不在时 open(/dev/di_in) 会永久阻塞，
            // 旧版会把整个写线程卡死，后续所有命令（包括重连探针）全排在队列里。
            Thread writer = new Thread(() -> writeCommand(p), "initkit-chan-wcmd");
            writer.setDaemon(true);
            writer.start();
            try {
                writer.join(WRITE_OPEN_TIMEOUT_MS);
            } catch (InterruptedException e) {
                return;
            }
            if (writer.isAlive()) {
                if (!p.done) {
                    p.done = true;
                    activePending = null;
                    synchronized (buffer) {
                        buffer.setLength(0);
                    }
                    deliver(p.cb, "[通道未就绪] " + (WRITE_OPEN_TIMEOUT_MS / 1000)
                            + " 秒内无法写入 /dev/di_in（对端读端未打开）。"
                            + "请确认 Init Shell 通道已真正建立后再试。", false);
                }
                continue;
            }

            long deadline = System.currentTimeMillis() + CMD_TIMEOUT_MS;
            while (!p.done && alive(gen)) {
                if (System.currentTimeMillis() > deadline) {
                    p.done = true;
                    activePending = null;
                    String partial;
                    synchronized (buffer) {
                        partial = buffer.toString();
                        buffer.setLength(0);
                    }
                    if (partial.trim().isEmpty()) {
                        partial = "[超时] Init 通道 15 秒内无响应，可点击「重连通道」或检查是否重复部署了冲突模块";
                    } else {
                        partial = partial + "\n[超时] 命令执行超过 15 秒";
                    }
                    deliver(p.cb, partial, false);
                    break;
                }
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /** 打开 /dev/di_in（阻塞直到读端出现）→ 写入一行命令 → 关闭。 */
    private void writeCommand(Pending p) {
        try (FileOutputStream out = new FileOutputStream(PATH_IN)) {
            out.write((p.cmd + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (Throwable t) {
            if (!p.done) {
                p.done = true;
                activePending = null;
                deliver(p.cb, "[通道写入错误] " + t.getMessage(), false);
            }
        }
    }

    // ------------------------------------------------------------------ 读端

    private void readerLoop(int gen) {
        byte[] buf = new byte[1024];
        // 用 O_RDWR 打开 FIFO，这样读端不会在 sh -c 与 echo __D__ 之间收到假 EOF
        try {
            RandomAccessFile raf = new RandomAccessFile(PATH_OUT, "rw");
            outRaf = raf;
            while (alive(gen)) {
                int n;
                try {
                    n = raf.read(buf);
                } catch (Throwable t) {
                    break;
                }
                if (n < 0) {
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        return;
                    }
                    continue;
                }
                if (n == 0) continue;
                feed(new String(buf, 0, n, StandardCharsets.UTF_8));
            }
            return;
        } catch (Throwable ignored) {
            // 回退到只读 + EOF 自动重开
        }

        while (alive(gen)) {
            try (FileInputStream in = new FileInputStream(PATH_OUT)) {
                while (alive(gen)) {
                    int n = in.read(buf);
                    if (n < 0) break;
                    if (n == 0) continue;
                    feed(new String(buf, 0, n, StandardCharsets.UTF_8));
                }
            } catch (Throwable t) {
                if (!alive(gen)) break;
                try {
                    Thread.sleep(400);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
    }

    private void feed(String chunk) {
        while (true) {
            String completed = null;
            synchronized (buffer) {
                if (chunk != null) {
                    buffer.append(chunk);
                    chunk = null;
                }
                int idx = buffer.indexOf(TERMINATOR);
                if (idx >= 0) {
                    completed = buffer.substring(0, idx);
                    buffer.delete(0, idx + TERMINATOR.length());
                    if (completed.endsWith("\n")) {
                        completed = completed.substring(0, completed.length() - 1);
                    }
                }
            }
            if (completed == null) break;
            Pending p = activePending;
            if (p != null && !p.done) {
                p.done = true;
                activePending = null;
                initReady = true;
                // 任何一条命令拿到 __D__ 终止符，都说明通道端到端可用
                deliver(p.cb, completed, true);
            }
        }
    }

    // ------------------------------------------------------------------ 本机 Shell

    private void runLocal(String command, Callback cb) {
        Thread t = new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            boolean ok = false;
            try {
                ProcessBuilder pb = new ProcessBuilder("/system/bin/sh", "-c", command);
                pb.redirectErrorStream(true);
                Process proc = pb.start();
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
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
