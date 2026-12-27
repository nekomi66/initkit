package com.dirty.init.initkit;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

public final class DashboardPage extends ScrollView {
    public interface Actions {
        void onActivateChannel();
        void onEnableAdb();
        void onExtractCli();
        void onDeployRelay();
        void onDeployBt();
        void onOpenToolbox();
        void onReconnectChannel();
    }

    private final Theme t;
    private final Actions actions;

    private TextView stateBadge;
    private TextView stateTitle;
    private TextView stateDetail;
    private ProgressBar progressBar;
    private TextView deviceMeta;

    private TextView metricCpuVal;
    private TextView metricCpuSub;
    private TextView metricTempVal;
    private TextView metricTempSub;
    private TextView metricMemVal;
    private TextView metricMemSub;
    private TextView metricAdbVal;
    private TextView metricAdbSub;

    private TextView logView;
    private final StringBuilder logBuf = new StringBuilder();

    public DashboardPage(Context ctx, Theme theme, Actions actions) {
        super(ctx);
        this.t = theme;
        this.actions = actions;
        setVerticalScrollBarEnabled(false);
        setClipToPadding(false);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(96));
        addView(root);

        // Header
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = t.dp(14);
        header.setLayoutParams(hlp);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView appTitle = new TextView(ctx);
        appTitle.setText("InitKit");
        appTitle.setTextColor(t.textPrimary);
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        appTitle.setTypeface(t.sansBold);

        TextView appSub = new TextView(ctx);
        appSub.setText("统一调试 · 硬件调优 · 本地终端");
        appSub.setTextColor(t.textSecondary);
        appSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        appSub.setPadding(0, t.dp(2), 0, 0);

        titleCol.addView(appTitle);
        titleCol.addView(appSub);
        header.addView(titleCol);
        header.addView(UiKit.pillBadge(ctx, t, "v2.2 中文融合版", t.accent, t.accentSoft));
        root.addView(header);

        // Hero status card
        LinearLayout hero = UiKit.card(ctx, t);
        LinearLayout heroTop = new LinearLayout(ctx);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);

        stateTitle = new TextView(ctx);
        stateTitle.setText("运行通道状态");
        stateTitle.setTextColor(t.textPrimary);
        stateTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        stateTitle.setTypeface(t.sansBold);
        stateTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView retryChip = UiKit.chip(ctx, t, "重连通道", t.surfaceAlt, t.accent,
                v -> actions.onReconnectChannel());
        LinearLayout.LayoutParams rclp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rclp.rightMargin = t.dp(6);
        retryChip.setLayoutParams(rclp);

        stateBadge = UiKit.pillBadge(ctx, t, "待命", t.textSecondary, t.surfaceAlt);
        heroTop.addView(stateTitle);
        heroTop.addView(retryChip);
        heroTop.addView(stateBadge);
        hero.addView(heroTop);

        stateDetail = new TextView(ctx);
        stateDetail.setText("尚未激活会话通道，可点击下方按钮快速部署");
        stateDetail.setTextColor(t.textSecondary);
        stateDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        stateDetail.setPadding(0, t.dp(6), 0, t.dp(8));
        hero.addView(stateDetail);

        progressBar = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setVisibility(GONE);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, t.dp(6));
        pblp.bottomMargin = t.dp(8);
        progressBar.setLayoutParams(pblp);
        hero.addView(progressBar);

        deviceMeta = new TextView(ctx);
        deviceMeta.setText("正在读取设备信息...");
        deviceMeta.setTextColor(t.textMuted);
        deviceMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        deviceMeta.setTypeface(t.mono);
        hero.addView(deviceMeta);
        root.addView(hero);

        // 2x2 Telemetry grid
        root.addView(UiKit.sectionTitle(ctx, t, "实时设备遥测"));
        LinearLayout gridRow1 = new LinearLayout(ctx);
        gridRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams glp1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp1.bottomMargin = t.dp(10);
        gridRow1.setLayoutParams(glp1);

        LinearLayout cCpu = metricCard(ctx, "CPU 大核频率", "--", "小/中核 --", true);
        metricCpuVal = (TextView) cCpu.getChildAt(1);
        metricCpuSub = (TextView) cCpu.getChildAt(2);

        LinearLayout cTemp = metricCard(ctx, "设备温度", "--", "电池 --", false);
        metricTempVal = (TextView) cTemp.getChildAt(1);
        metricTempSub = (TextView) cTemp.getChildAt(2);

        gridRow1.addView(cCpu);
        gridRow1.addView(cTemp);
        root.addView(gridRow1);

        LinearLayout gridRow2 = new LinearLayout(ctx);
        gridRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams glp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp2.bottomMargin = t.dp(12);
        gridRow2.setLayoutParams(glp2);

        LinearLayout cMem = metricCard(ctx, "内存占用", "--", "可用 --", true);
        metricMemVal = (TextView) cMem.getChildAt(1);
        metricMemSub = (TextView) cMem.getChildAt(2);

        LinearLayout cAdb = metricCard(ctx, "无线 ADB / 通道", "未开启", "端口 --", false);
        metricAdbVal = (TextView) cAdb.getChildAt(1);
        metricAdbSub = (TextView) cAdb.getChildAt(2);

        gridRow2.addView(cMem);
        gridRow2.addView(cAdb);
        root.addView(gridRow2);

        // Quick Actions Card
        root.addView(UiKit.sectionTitle(ctx, t, "核心模块部署"));
        LinearLayout actCard = UiKit.card(ctx, t);

        TextView primaryBtn = UiKit.button(ctx, t, "激活 Init Shell 通道（推荐首选）",
                t.accent, t.accentText, 0, v -> actions.onActivateChannel());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.bottomMargin = t.dp(10);
        primaryBtn.setLayoutParams(plp);
        actCard.addView(primaryBtn);

        // Row of 2 secondary buttons
        LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r2lp.bottomMargin = t.dp(10);
        row2.setLayoutParams(r2lp);

        TextView adbBtn = UiKit.button(ctx, t, "开启无线 ADB 5555",
                t.greenSoft, t.green, t.green, v -> actions.onEnableAdb());
        LinearLayout.LayoutParams b1lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b1lp.rightMargin = t.dp(8);
        adbBtn.setLayoutParams(b1lp);

        TextView cliBtn = UiKit.button(ctx, t, "提取 CLI 与脚本",
                t.purpleSoft, t.purple, t.purple, v -> actions.onExtractCli());
        cliBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        row2.addView(adbBtn);
        row2.addView(cliBtn);
        actCard.addView(row2);

        // Compatibility row
        LinearLayout row3 = new LinearLayout(ctx);
        row3.setOrientation(LinearLayout.HORIZONTAL);

        TextView relayBtn = UiKit.button(ctx, t, "经典 Relay 模式",
                t.surfaceAlt, t.textPrimary, t.cardBorder, v -> actions.onDeployRelay());
        LinearLayout.LayoutParams b3lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b3lp.rightMargin = t.dp(8);
        relayBtn.setLayoutParams(b3lp);

        TextView btBtn = UiKit.button(ctx, t, "扩展模块 (BT)",
                t.surfaceAlt, t.textPrimary, t.cardBorder, v -> actions.onDeployBt());
        btBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        row3.addView(relayBtn);
        row3.addView(btBtn);
        actCard.addView(row3);

        TextView tip = new TextView(ctx);
        tip.setText("提示：单次开机建议只部署一种模式；如需切换模式请先重启设备。更多硬件调优请切换到下方「工具箱」。");
        tip.setTextColor(t.textMuted);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tip.setPadding(0, t.dp(10), 0, 0);
        actCard.addView(tip);
        root.addView(actCard);

        // Log Card
        root.addView(UiKit.sectionTitle(ctx, t, "运行日志"));
        LinearLayout logCard = UiKit.card(ctx, t);
        LinearLayout logHeader = new LinearLayout(ctx);
        logHeader.setOrientation(LinearLayout.HORIZONTAL);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lhlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lhlp.bottomMargin = t.dp(8);
        logHeader.setLayoutParams(lhlp);

        TextView lhTitle = new TextView(ctx);
        lhTitle.setText("实时输出");
        lhTitle.setTextColor(t.textSecondary);
        lhTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        lhTitle.setTypeface(t.sansBold);
        lhTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView copyBtn = UiKit.chip(ctx, t, "复制", t.surfaceAlt, t.textPrimary,
                v -> UiKit.copyToClipboard(ctx, "InitKit日志", logBuf.toString(), "已复制日志"));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.rightMargin = t.dp(6);
        copyBtn.setLayoutParams(clp);

        TextView clearBtn = UiKit.chip(ctx, t, "清空", t.surfaceAlt, t.textSecondary, v -> {
            logBuf.setLength(0);
            logView.setText("日志已清空。");
        });

        logHeader.addView(lhTitle);
        logHeader.addView(copyBtn);
        logHeader.addView(clearBtn);
        logCard.addView(logHeader);

        logView = new TextView(ctx);
        logView.setText("InitKit v2.1 中文融合控制台已就绪。\n");
        logView.setTextColor(t.termText);
        logView.setBackground(UiKit.roundRect(t.termBg, t.cardBorder, t.dp(1), t.dp(12)));
        logView.setPadding(t.dp(12), t.dp(10), t.dp(12), t.dp(10));
        logView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        logView.setTypeface(t.mono);
        logView.setMinLines(4);
        logCard.addView(logView);
        root.addView(logCard);
    }

    private LinearLayout metricCard(Context ctx, String title, String val, String sub, boolean marginRight) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiKit.roundRect(t.surface, t.cardBorder, t.dp(1), t.dp(16)));
        box.setPadding(t.dp(14), t.dp(12), t.dp(14), t.dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (marginRight) lp.rightMargin = t.dp(10);
        box.setLayoutParams(lp);

        TextView lTitle = new TextView(ctx);
        lTitle.setText(title);
        lTitle.setTextColor(t.textSecondary);
        lTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);

        TextView lVal = new TextView(ctx);
        lVal.setText(val);
        lVal.setTextColor(t.textPrimary);
        lVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        lVal.setTypeface(t.sansBold);
        lVal.setPadding(0, t.dp(4), 0, t.dp(2));

        TextView lSub = new TextView(ctx);
        lSub.setText(sub);
        lSub.setTextColor(t.textMuted);
        lSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        lSub.setTypeface(t.mono);

        box.addView(lTitle);
        box.addView(lVal);
        box.addView(lSub);
        return box;
    }

    public void updateStats(DeviceStats s, boolean channelReady) {
        deviceMeta.setText(s.deviceModel + "  ·  " + s.androidVersion + "\n内核 " + s.kernelVersion + "  ·  SELinux: " + s.selinuxMode);

        metricCpuVal.setText(DeviceStats.fmtGhz(s.cpu2CurKhz > 0 ? s.cpu2CurKhz : s.cpu0CurKhz));
        metricCpuSub.setText("小 " + DeviceStats.fmtGhz(s.cpu0CurKhz) + " / 中 " + DeviceStats.fmtGhz(s.cpu1CurKhz));

        metricTempVal.setText(s.tempCelsius > 0 ? String.format("%.1f °C", s.tempCelsius) : "--");
        String batStr = s.batteryPct >= 0 ? (s.batteryPct + "%" + (s.batteryCharging ? " 充电中" : "")) : "--";
        metricTempSub.setText("电量 " + batStr);

        if (s.memTotalMb > 0) {
            metricMemVal.setText(s.memUsedPercent() + "%");
            metricMemSub.setText("可用 " + s.memAvailMb + " / " + s.memTotalMb + " MB");
        } else {
            metricMemVal.setText("--");
            metricMemSub.setText("无法读取内存");
        }

        if (s.isAdbTcpActive()) {
            metricAdbVal.setText("ADB :" + s.adbPort);
            metricAdbVal.setTextColor(t.green);
        } else {
            metricAdbVal.setText("ADB 未开启");
            metricAdbVal.setTextColor(t.textPrimary);
        }
        metricAdbSub.setText(channelReady ? "Init 通道已连接" : (s.channelExists ? "通道文件存在" : "Init 通道离线"));
    }

    public void updatePayloadState(String state, int progress, String detail) {
        if ("deploying".equals(state)) {
            stateBadge.setText("部署中 " + progress + "%");
            stateBadge.setTextColor(t.amber);
            stateBadge.setBackground(UiKit.roundRect(t.amberSoft, 0, 0, t.dp(999)));
            progressBar.setVisibility(VISIBLE);
            progressBar.setProgress(Math.max(0, Math.min(100, progress)));
        } else if ("armed".equals(state)) {
            // 通道 payload 已写入 page cache，但 init 还没触发/握手还没完成 —— 不能显示“已激活”
            stateBadge.setText("已部署 · 待触发");
            stateBadge.setTextColor(t.amber);
            stateBadge.setBackground(UiKit.roundRect(t.amberSoft, 0, 0, t.dp(999)));
            progressBar.setVisibility(VISIBLE);
            progressBar.setProgress(Math.max(0, Math.min(100, progress)));
        } else if ("active".equals(state)) {
            stateBadge.setText("已激活");
            stateBadge.setTextColor(t.green);
            stateBadge.setBackground(UiKit.roundRect(t.greenSoft, 0, 0, t.dp(999)));
            progressBar.setVisibility(GONE);
        } else if ("error".equals(state)) {
            stateBadge.setText("部署失败");
            stateBadge.setTextColor(t.red);
            stateBadge.setBackground(UiKit.roundRect(t.redSoft, 0, 0, t.dp(999)));
            progressBar.setVisibility(GONE);
        } else {
            stateBadge.setText("待命");
            stateBadge.setTextColor(t.textSecondary);
            stateBadge.setBackground(UiKit.roundRect(t.surfaceAlt, 0, 0, t.dp(999)));
            progressBar.setVisibility(GONE);
        }
        if (detail != null && !detail.isEmpty()) {
            stateDetail.setText(detail);
        }
    }

    public void appendLog(String line) {
        if (line == null) return;
        logBuf.append(line);
        if (!line.endsWith("\n")) logBuf.append('\n');
        if (logBuf.length() > 16000) {
            logBuf.delete(0, logBuf.length() - 12000);
        }
        logView.setText(logBuf.toString());
    }
}
