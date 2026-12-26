package com.dirty.init.initkit;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.dirty.init.service.PayloadManager;

import org.json.JSONObject;

import java.io.File;

public final class InitKitActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());

    private Config config;
    private Theme theme;
    private StatsCollector statsCollector;
    private PayloadManager payloadManager;
    private InitShellClient shellClient;
    private LocalApiServer apiServer;

    private FrameLayout rootLayout;
    private FrameLayout pageHost;
    private FloatingDock dock;
    private DashboardPage dashboardPage;
    private ToolboxPage toolboxPage;
    private TerminalPage terminalPage;
    private SettingsPage settingsPage;
    private View[] pages;
    private int currentTab = 0;

    private volatile String lastDeployedAsset = null;
    private volatile String currentPayloadState = "idle";
    private volatile int currentPayloadProgress = 0;
    private volatile String currentPayloadDetail = "待命";
    private volatile DeviceStats lastStats = new DeviceStats();
    private volatile File extractedHwScript = null;

    private final Runnable statsTicker = new Runnable() {
        @Override
        public void run() {
            refreshStatsAsync();
            main.postDelayed(this, 2500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        config = new Config(this);
        theme = new Theme(this, config.isDarkTheme());
        statsCollector = new StatsCollector(this);
        try {
            payloadManager = new PayloadManager(this);
        } catch (Throwable t) {
            payloadManager = null;
        }
        shellClient = new InitShellClient();
        shellClient.setStateListener((ready, msg) -> {
            if (terminalPage != null) terminalPage.updateChannelReady(ready);
            if (dashboardPage != null && msg != null) dashboardPage.appendLog("[通道] " + msg);
            if (ready) {
                syncHwScriptToTmp();
            }
        });

        apiServer = new LocalApiServer(config, new LocalApiServer.Bridge() {
            @Override
            public JSONObject getStatusJson() {
                JSONObject j = new JSONObject();
                try {
                    DeviceStats s = lastStats;
                    j.put("ok", true);
                    j.put("app", "InitKit");
                    j.put("version", "2.1.0");
                    j.put("device", s.deviceModel);
                    j.put("android", s.androidVersion);
                    j.put("kernel", s.kernelVersion);
                    j.put("selinux", s.selinuxMode);
                    j.put("adb_port", s.adbPort);
                    j.put("channel_ready", shellClient.isInitReady());
                    j.put("payload_state", currentPayloadState);
                    j.put("payload_progress", currentPayloadProgress);
                    j.put("payload_detail", currentPayloadDetail);
                    j.put("temp_c", s.tempCelsius);
                    j.put("battery_pct", s.batteryPct);
                    j.put("mem_avail_mb", s.memAvailMb);
                    j.put("mem_total_mb", s.memTotalMb);
                } catch (Exception ignored) {
                }
                return j;
            }

            @Override
            public void execCommand(String cmd, InitShellClient.Callback cb) {
                shellClient.run(cmd, InitShellClient.MODE_INIT, cb);
            }

            @Override
            public String triggerDeploy(String payloadKey) {
                main.post(() -> {
                    if ("adb".equals(payloadKey)) {
                        deployWithGuard("payload_adb.bin", 0x10, null, "开启无线 ADB 5555");
                    } else if ("thon".equals(payloadKey)) {
                        deployWithGuard("payload_thon.bin", 0x12, null, "关闭温控");
                    } else if ("thoff".equals(payloadKey)) {
                        deployWithGuard("payload_thoff.bin", 0x11, null, "恢复温控");
                    } else if ("cpu".equals(payloadKey)) {
                        deployWithGuard("payload_cpu.bin", 0x20, null, "锁全核满频");
                    } else {
                        deployWithGuard("payload_chan.bin", 0x40, null, "激活 Init Shell 通道");
                    }
                });
                return "已提交部署任务: " + payloadKey;
            }

            @Override
            public void runHwAction(String action, InitShellClient.Callback cb) {
                executeHwAction(action, "API · " + action, cb);
            }
        });

        buildUi();
        applyWindowStyle();
        applyKeepAwake(config.isKeepAwake());

        // Pre-extract tuning script
        new Thread(() -> {
            try {
                extractedHwScript = AssetInstaller.ensureHwScript(this);
            } catch (Throwable ignored) {
            }
        }, "initkit-prep").start();

        if (InitShellClient.channelFilesExist()) {
            shellClient.startIfNeeded();
            if (dashboardPage != null) {
                dashboardPage.updatePayloadState("active", 100, "检测到 Init 通道已存在，正在连接...");
            }
        }

        if (config.isApiEnabled()) {
            boolean ok = apiServer.start();
            if (settingsPage != null) settingsPage.updateApiRunning(ok);
        }

        main.post(statsTicker);
    }

    private void buildUi() {
        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(theme.bg);

        pageHost = new FrameLayout(this);
        rootLayout.addView(pageHost, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        dashboardPage = new DashboardPage(this, theme, new DashboardPage.Actions() {
            @Override
            public void onActivateChannel() {
                deployWithGuard("payload_chan.bin", 0x40, null, "激活 Init Shell 通道");
            }

            @Override
            public void onEnableAdb() {
                deployWithGuard("payload_adb.bin", 0x10, null, "开启无线 ADB 5555");
            }

            @Override
            public void onExtractCli() {
                extractCliAndScripts();
            }

            @Override
            public void onDeployRelay() {
                deployWithGuard("payload_576.bin", 0x01, null, "经典 Relay 模式");
            }

            @Override
            public void onDeployBt() {
                deployWithGuard("payload_bt.bin", 0x14, null, "扩展模块 (BT)");
            }

            @Override
            public void onOpenToolbox() {
                switchTab(1);
            }
        });

        toolboxPage = new ToolboxPage(this, theme, new ToolboxPage.Actions() {
            @Override
            public void onHwAction(String action, String label) {
                executeHwAction(action, label, null);
            }

            @Override
            public void onDeployThermalOff() {
                deployWithGuard("payload_thon.bin", 0x12, null, "关闭温控");
            }

            @Override
            public void onDeployThermalOn() {
                deployWithGuard("payload_thoff.bin", 0x11, null, "恢复温控");
            }

            @Override
            public void onDeployCpuMax() {
                deployWithGuard("payload_cpu.bin", 0x20, null, "锁全核满频");
            }

            @Override
            public void onDeployCpuCustom(int[] cpuVals) {
                deployWithGuard("payload_cpu_tpl.bin", 0x20, cpuVals, "自定义三簇 CPU 锁频");
            }
        });

        terminalPage = new TerminalPage(this, theme, config, (cmd, mode) ->
                shellClient.run(cmd, mode, (out, ok) -> {
                    if (out != null && !out.isEmpty()) {
                        terminalPage.appendLine(out);
                    } else if (ok) {
                        terminalPage.appendLine("[完成]");
                    }
                }));

        settingsPage = new SettingsPage(this, theme, config, new SettingsPage.Listener() {
            @Override
            public void onThemeChanged(boolean dark) {
                theme.apply(dark);
                buildUi();
                applyWindowStyle();
                switchTab(3);
                if (settingsPage != null) settingsPage.updateApiRunning(apiServer.isRunning());
                refreshStatsAsync();
            }

            @Override
            public void onKeepAwakeChanged(boolean keep) {
                applyKeepAwake(keep);
            }

            @Override
            public void onFontSizeChanged() {
                if (terminalPage != null) terminalPage.refreshFontSize();
            }

            @Override
            public void onApiToggle(boolean enabled) {
                if (enabled) {
                    boolean ok = apiServer.start();
                    if (settingsPage != null) settingsPage.updateApiRunning(ok);
                    Toast.makeText(InitKitActivity.this,
                            ok ? "本地 API 桥已启动 (127.0.0.1:" + config.getApiPort() + ")" : "端口占用，启动失败",
                            Toast.LENGTH_SHORT).show();
                } else {
                    apiServer.stop();
                    if (settingsPage != null) settingsPage.updateApiRunning(false);
                    Toast.makeText(InitKitActivity.this, "本地 API 桥已停止", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onApiPortChanged(int newPort) {
                if (apiServer.isRunning()) {
                    apiServer.stop();
                    boolean ok = apiServer.start();
                    if (settingsPage != null) settingsPage.updateApiRunning(ok);
                }
            }
        });

        pages = new View[]{dashboardPage, toolboxPage, terminalPage, settingsPage};
        for (View p : pages) {
            p.setVisibility(View.GONE);
            pageHost.addView(p, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }

        dock = new FloatingDock(this, theme, this::switchTab);
        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        dockLp.leftMargin = theme.dp(16);
        dockLp.rightMargin = theme.dp(16);
        dockLp.bottomMargin = theme.dp(14);
        rootLayout.addView(dock, dockLp);

        setContentView(rootLayout);
        setupSafeInsets();
        switchTab(currentTab);
    }

    private void switchTab(int idx) {
        if (idx < 0 || idx >= pages.length) return;
        currentTab = idx;
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == idx ? View.VISIBLE : View.GONE);
        }
        if (dock != null) dock.setSelected(idx);
    }

    private void applyWindowStyle() {
        try {
            Window w = getWindow();
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
                WindowInsetsController ctrl = w.getInsetsController();
                if (ctrl != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    ctrl.setSystemBarsAppearance(theme.dark ? 0 : mask, mask);
                }
            } else {
                int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
                if (!theme.dark) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                }
                w.getDecorView().setSystemUiVisibility(flags);
            }
        } catch (Throwable ignored) {
        }
    }

    private void setupSafeInsets() {
        if (rootLayout == null) return;
        rootLayout.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = 0;
            int bottom = 0;
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets bars = insets.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    top = bars.top;
                    bottom = bars.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
            } catch (Throwable ignored) {
            }
            pageHost.setPadding(0, top, 0, bottom);
            FrameLayout.LayoutParams dlp = (FrameLayout.LayoutParams) dock.getLayoutParams();
            dlp.bottomMargin = bottom + theme.dp(12);
            dock.setLayoutParams(dlp);
            return insets;
        });
    }

    private void applyKeepAwake(boolean keep) {
        try {
            if (keep) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        } catch (Throwable ignored) {
        }
    }

    private void deployWithGuard(String assetName, int stage, int[] cpuVals, String label) {
        if (payloadManager == null) {
            Toast.makeText(this, "底层部署引擎初始化失败", Toast.LENGTH_SHORT).show();
            return;
        }
        if (payloadManager.isBusy()) {
            Toast.makeText(this, "当前已有部署任务正在运行，请稍候", Toast.LENGTH_SHORT).show();
            return;
        }
        if (config.isConfirmPayloadSwitch() && lastDeployedAsset != null && !lastDeployedAsset.equals(assetName)) {
            new AlertDialog.Builder(this)
                    .setTitle("切换部署模块确认")
                    .setMessage("本次开机已部署过 " + lastDeployedAsset + "。\n\n混用不同模块可能触发系统异常或重启，建议先重启手机后再切换。确定仍要继续部署「" + label + "」吗？")
                    .setPositiveButton("仍要继续", (d, w) -> runDeploy(assetName, stage, cpuVals, label))
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        runDeploy(assetName, stage, cpuVals, label);
    }

    private void runDeploy(String assetName, int stage, int[] cpuVals, String label) {
        lastDeployedAsset = assetName;
        if (dashboardPage != null) {
            dashboardPage.appendLog("=== 开始部署: " + label + " (" + assetName + ") ===");
            dashboardPage.updatePayloadState("deploying", 5, "正在准备 " + label + "...");
        }
        payloadManager.deploy(assetName, stage, cpuVals, new PayloadManager.Listener() {
            @Override
            public void onLog(String line) {
                main.post(() -> {
                    if (dashboardPage != null) dashboardPage.appendLog(line);
                });
            }

            @Override
            public void onPayloadState(String state, int progress, String detail) {
                currentPayloadState = state;
                currentPayloadProgress = progress;
                currentPayloadDetail = translateStateDetail(state, detail, label);
                main.post(() -> {
                    if (dashboardPage != null) {
                        dashboardPage.updatePayloadState(state, progress, currentPayloadDetail);
                    }
                    if ("active".equals(state)) {
                        if ("payload_chan.bin".equals(assetName)) {
                            main.postDelayed(() -> shellClient.startIfNeeded(), 600);
                        }
                        refreshStatsAsync();
                    }
                });
            }
        });
    }

    private String translateStateDetail(String state, String detail, String label) {
        if ("active".equals(state)) {
            return label + " 部署完成，通道将在下一次系统日志调用时激活";
        }
        if ("error".equals(state)) {
            return label + " 部署失败：" + (detail != null ? detail : "请查看下方日志");
        }
        if ("deploying".equals(state)) {
            return "正在执行 " + label + "...";
        }
        return detail != null ? detail : "待命";
    }

    private void extractCliAndScripts() {
        new Thread(() -> {
            try {
                File cli = AssetInstaller.extractCliToAccessiblePath(this);
                File hw = AssetInstaller.ensureHwScript(this);
                extractedHwScript = hw;
                main.post(() -> {
                    String msg = "已提取 CLI: " + cli.getAbsolutePath() + "\n已提取调优脚本: " + hw.getAbsolutePath();
                    if (dashboardPage != null) dashboardPage.appendLog("[提取] " + msg);
                    Toast.makeText(this, "CLI 与调优脚本已提取", Toast.LENGTH_SHORT).show();
                });
                if (shellClient.isInitReady() || InitShellClient.channelFilesExist()) {
                    String cmd = "cp '" + cli.getAbsolutePath() + "' /data/local/tmp/dirtyinit && chmod 755 /data/local/tmp/dirtyinit"
                            + " && cp '" + hw.getAbsolutePath() + "' /data/local/tmp/dirtyinit-hw.sh && chmod 755 /data/local/tmp/dirtyinit-hw.sh"
                            + " && echo '已同步安装至 /data/local/tmp/'";
                    shellClient.run(cmd, InitShellClient.MODE_INIT, (out, ok) -> {
                        if (dashboardPage != null && out != null && !out.isEmpty()) {
                            dashboardPage.appendLog("[同步] " + out);
                        }
                    });
                }
            } catch (Throwable e) {
                main.post(() -> {
                    if (dashboardPage != null) dashboardPage.appendLog("[提取失败] " + e.getMessage());
                    Toast.makeText(this, "提取失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }, "initkit-extract").start();
    }

    private void syncHwScriptToTmp() {
        File hw = extractedHwScript;
        if (hw == null || !hw.exists()) return;
        String cmd = "cp '" + hw.getAbsolutePath() + "' /data/local/tmp/dirtyinit-hw.sh 2>/dev/null; chmod 755 /data/local/tmp/dirtyinit-hw.sh 2>/dev/null";
        shellClient.run(cmd, InitShellClient.MODE_INIT, null);
    }

    private void executeHwAction(String action, String label, InitShellClient.Callback externalCb) {
        if (toolboxPage != null) {
            toolboxPage.appendOutput("▶ 执行：" + label + " (" + action + ")");
        }
        new Thread(() -> {
            try {
                if (extractedHwScript == null || !extractedHwScript.exists()) {
                    extractedHwScript = AssetInstaller.ensureHwScript(this);
                }
                String path = extractedHwScript.getAbsolutePath();
                String cmd = "cp '" + path + "' /data/local/tmp/dirtyinit-hw.sh 2>/dev/null; "
                        + "chmod 755 /data/local/tmp/dirtyinit-hw.sh 2>/dev/null; "
                        + "sh /data/local/tmp/dirtyinit-hw.sh " + action;
                int mode = (shellClient.isInitReady() || InitShellClient.channelFilesExist())
                        ? InitShellClient.MODE_INIT
                        : InitShellClient.MODE_LOCAL;
                shellClient.run(cmd, mode, (out, ok) -> {
                    String prefix = (mode == InitShellClient.MODE_LOCAL)
                            ? "[本机受限模式 · 建议先激活 Init 通道以获得完整写入权限]\n"
                            : "";
                    if (toolboxPage != null) {
                        toolboxPage.appendOutput(prefix + (out != null ? out : ""));
                    }
                    if (externalCb != null) {
                        externalCb.onResult(out, ok);
                    }
                    refreshStatsAsync();
                });
            } catch (Throwable e) {
                String err = "[执行异常] " + e.getMessage();
                main.post(() -> {
                    if (toolboxPage != null) toolboxPage.appendOutput(err);
                    if (externalCb != null) externalCb.onResult(err, false);
                });
            }
        }, "initkit-hw").start();
    }

    private void refreshStatsAsync() {
        new Thread(() -> {
            DeviceStats s = statsCollector.collect();
            lastStats = s;
            boolean ready = shellClient.isInitReady();
            main.post(() -> {
                if (dashboardPage != null) dashboardPage.updateStats(s, ready);
                if (terminalPage != null) terminalPage.updateChannelReady(ready);
            });
        }, "initkit-stats").start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacks(statsTicker);
        if (apiServer != null) apiServer.stop();
        if (shellClient != null) shellClient.close();
    }
}
