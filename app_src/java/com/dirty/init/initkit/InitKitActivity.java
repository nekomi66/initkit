package com.dirty.init.initkit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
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
    public static final String APP_VERSION = "2.2.1";
    public static final String APP_BUILD = "20261227";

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
    private volatile boolean waitingForChannel = false;
    private int channelRetryCount = 0;

    private final Runnable statsTicker = new Runnable() {
        @Override
        public void run() {
            refreshStatsAsync();
            main.postDelayed(this, 2500);
        }
    };

    // v2.2.1: 轮询不再 2 分钟后放弃，且每轮都会重新握手（旧版 startIfNeeded() 在第一次之后就是空操作，
    // 探针一旦超时就永远 initReady=false，界面停在“已激活”但通道永远不通）。
    private final Runnable channelRetry = new Runnable() {
        @Override
        public void run() {
            if (!waitingForChannel) return;
            if (shellClient.isInitReady()) {
                waitingForChannel = false;
                return;
            }
            channelRetryCount++;
            if (InitShellClient.channelFilesExist()) {
                shellClient.ensureReady();   // 幂等 + 内部节流，会重新发 echo __DI_READY__ 探针
                if (dashboardPage != null) {
                    dashboardPage.updatePayloadState("armed", 100,
                            "已检测到通道文件，正在握手验证…（第 " + channelRetryCount + " 次探测）");
                }
            } else {
                if (channelRetryCount == 10 && dashboardPage != null) {   // 约 20 秒
                    dashboardPage.appendLog("[提示] 部署已约 20 秒，仍未看到 /dev/di_in 与 /dev/di_out。\n"
                            + "  · 请锁屏亮屏 / 开关飞行模式，让 init 打一条日志来触发 payload；\n"
                            + "  · payload_chan 运行时会先写 0 到 /sys/fs/selinux/enforce；若内核/策略锁定 setenforce，\n"
                            + "    它会直接返回而不建通道 —— 可在终端里 getenforce 看是否仍为 Enforcing。");
                }
            }
            // 前 60 秒 2 秒一轮，之后 5 秒一轮，直到通道就绪（不再超时放弃）
            long delay = channelRetryCount <= 30 ? 2000L : 5000L;
            main.postDelayed(this, delay);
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
            if (dashboardPage != null) {
                if (msg != null) dashboardPage.appendLog("[通道] " + msg);
                if (ready) {
                    waitingForChannel = false;
                    dashboardPage.updatePayloadState("active", 100, "Init Root Shell 通道已在线就绪");
                }
            }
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
                    j.put("version", APP_VERSION);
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
            waitingForChannel = true;
            channelRetryCount = 0;
            shellClient.startIfNeeded();
            main.postDelayed(channelRetry, 1500);
            if (dashboardPage != null) {
                dashboardPage.updatePayloadState("active", 100, "检测到 Init 通道已存在，正在连接...");
            }
        }

        if (config.isApiEnabled()) {
            boolean ok = apiServer.start();
            if (settingsPage != null) settingsPage.updateApiRunning(ok);
        }

        main.post(statsTicker);

        // Sequential startup flow: 1) Risk Warning -> 2) Remote Notice (txt/notice.txt) -> 3) GitHub Update Check
        main.postDelayed(this::showStartupWarningDialog, 180);
    }

    private void showStartupWarningDialog() {
        if (isFinishing() || isDestroyed()) return;
        // v2.2.1：支持「不再提示」——直接进入后续流程（远程公告 → 检查更新）
        if (!config.isStartupTipEnabled()) {
            fetchAndShowNotice(false, () -> checkGithubUpdate(false));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("使用前提示")
                .setMessage("欢迎使用 InitKit v" + APP_VERSION + "。\n\n"
                        + "1. 本软件仅供【自有已授权设备】的本地研究、调试与性能调优使用，请勿用于未授权设备。\n"
                        + "2. 同一次开机建议只部署一种底层模块；混用不同模块可能引起内核异常重启。\n"
                        + "3. 关闭温控或长期满频运行会带来发热与电池损耗风险，请自行评估并承担使用风险。\n"
                        + "4. 所有调优改动均为运行时生效，重启设备后自动还原。\n\n"
                        + "点「不再提示」后，下次启动将直接进入主界面（可在 设置 → 安全与关于 → 启动时显示使用提示 重新打开）。")
                .setCancelable(false)
                .setPositiveButton("我已知晓并继续", (d, w) -> {
                    fetchAndShowNotice(false, () -> checkGithubUpdate(false));
                })
                .setNeutralButton("不再提示", (d, w) -> {
                    config.setStartupTipEnabled(false);
                    Toast.makeText(InitKitActivity.this, "已关闭启动提示，可在 设置 → 安全与关于 重新开启",
                            Toast.LENGTH_SHORT).show();
                    fetchAndShowNotice(false, () -> checkGithubUpdate(false));
                })
                .setNegativeButton("退出应用", (d, w) -> finish())
                .show();
    }

    private void fetchAndShowNotice(boolean manual, Runnable onDone) {
        if (manual) {
            Toast.makeText(this, "正在拉取仓库最新公告...", Toast.LENGTH_SHORT).show();
        }
        RemoteService.fetchNoticeAsync((notice, error) -> main.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (notice != null && notice.enabled) {
                final String noticeId = notice.id == null ? "" : notice.id.trim();
                // 非手动查看时，已被「不再提示」屏蔽的同一条公告（同 id）直接跳过
                if (!manual && !noticeId.isEmpty() && noticeId.equals(config.getDismissedNoticeId())) {
                    if (onDone != null) onDone.run();
                    return;
                }
                String title = notice.title;
                if (notice.date != null && !notice.date.isEmpty()) {
                    title = title + " (" + notice.date + ")";
                }
                AlertDialog.Builder b = new AlertDialog.Builder(this)
                        .setTitle(title)
                        .setMessage(notice.body)
                        .setPositiveButton("我知道了", (d, w) -> {
                            if (onDone != null) onDone.run();
                        })
                        .setNeutralButton("不再提示", (d, w) -> {
                            if (!noticeId.isEmpty()) {
                                config.setDismissedNoticeId(noticeId);
                            }
                            Toast.makeText(InitKitActivity.this,
                                    "已不再提示本条公告（公告更新后会重新提示）", Toast.LENGTH_SHORT).show();
                            if (onDone != null) onDone.run();
                        });
                b.setOnCancelListener(d -> {
                    if (onDone != null) onDone.run();
                });
                b.show();
            } else {
                if (manual) {
                    String msg = (error != null) ? ("拉取公告失败：" + error) : "当前仓库暂无启用公告";
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                }
                if (onDone != null) onDone.run();
            }
        }));
    }

    private void checkGithubUpdate(boolean manual) {
        if (manual) {
            Toast.makeText(this, "正在检查 GitHub 最新版本...", Toast.LENGTH_SHORT).show();
        }
        RemoteService.checkUpdateAsync(APP_VERSION, (info, error) -> main.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (info == null) {
                if (manual) {
                    Toast.makeText(this, "检查更新失败：" + (error != null ? error : "网络异常"), Toast.LENGTH_SHORT).show();
                }
                return;
            }
            if (info.hasUpdate) {
                String notes = info.notes.isEmpty() ? "发现新版本，建议更新以获取最新修复与功能。" : info.notes;
                if (notes.length() > 700) {
                    notes = notes.substring(0, 700) + "\n...";
                }
                AlertDialog.Builder b = new AlertDialog.Builder(this)
                        .setTitle("发现新版本 " + info.latestVersion)
                        .setMessage("当前版本：v" + APP_VERSION + "\n最新版本：" + info.latestVersion + "\n\n" + notes)
                        .setPositiveButton(info.apkUrl.isEmpty() ? "前往下载" : "直接下载 APK", (d, w) -> {
                            openExternalUrl(info.apkUrl.isEmpty() ? info.releaseUrl : info.apkUrl);
                        })
                        .setNeutralButton("查看 Release", (d, w) -> openExternalUrl(info.releaseUrl))
                        .setNegativeButton("稍后再说", null);
                b.show();
            } else if (manual) {
                Toast.makeText(this, "当前已是最新版本 (v" + APP_VERSION + ")", Toast.LENGTH_SHORT).show();
            }
        }));
    }

    private void openExternalUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(i);
        } catch (Throwable e) {
            UiKit.copyToClipboard(this, "链接", url, "无法打开浏览器，已复制链接");
        }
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

            @Override
            public void onReconnectChannel() {
                waitingForChannel = true;
                channelRetryCount = 0;
                shellClient.reconnect();
                main.removeCallbacks(channelRetry);
                main.postDelayed(channelRetry, 1500);
                Toast.makeText(InitKitActivity.this, "正在重新探测并连接 Init 通道...", Toast.LENGTH_SHORT).show();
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

            @Override
            public void onCheckUpdate() {
                checkGithubUpdate(true);
            }

            @Override
            public void onViewNotice() {
                fetchAndShowNotice(true, null);
            }

            @Override
            public void onOpenUrl(String url) {
                openExternalUrl(url);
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
                // 通道 payload 只是“装好了”，此时握手还没做，不能显示成绿色“已激活”
                final String uiState = ("active".equals(state) && "payload_chan.bin".equals(assetName))
                        ? "armed" : state;
                main.post(() -> {
                    if (dashboardPage != null) {
                        dashboardPage.updatePayloadState(uiState, progress, currentPayloadDetail);
                    }
                    if ("active".equals(state)) {
                        if ("payload_chan.bin".equals(assetName)) {
                            waitingForChannel = true;
                            channelRetryCount = 0;
                            main.removeCallbacks(channelRetry);
                            main.postDelayed(channelRetry, 800);
                        }
                        refreshStatsAsync();
                    }
                });
            }
        });
    }

    private String translateStateDetail(String state, String detail, String label) {
        if ("active".equals(state)) {
            return label + " 部署完成，正在等待 init 触发并自动连接通道（可锁屏亮屏加速触发）";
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
                boolean useInit = shellClient.isInitReady() || InitShellClient.channelFilesExist();
                String cmd;
                if (useInit) {
                    cmd = "(cp '" + path + "' /data/local/tmp/dirtyinit-hw.sh 2>/dev/null && chmod 755 /data/local/tmp/dirtyinit-hw.sh 2>/dev/null && sh /data/local/tmp/dirtyinit-hw.sh " + action + ")"
                            + " || sh '" + path + "' " + action;
                } else {
                    cmd = "sh '" + path + "' " + action;
                }
                int mode = useInit ? InitShellClient.MODE_INIT : InitShellClient.MODE_LOCAL;
                shellClient.run(cmd, mode, (out, ok) -> {
                    String prefix = !useInit
                            ? "[本机受限模式 · 仅可读部分状态，完整写入请先激活 Init 通道]\n"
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
        waitingForChannel = false;
        main.removeCallbacks(statsTicker);
        main.removeCallbacks(channelRetry);
        if (apiServer != null) apiServer.stop();
        if (shellClient != null) shellClient.close();
    }
}
