package com.dirty.init.initkit;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class ToolboxPage extends ScrollView {
    public interface Actions {
        void onHwAction(String action, String label);
        void onDeployThermalOff();
        void onDeployThermalOn();
        void onDeployCpuMax();
        void onDeployCpuCustom(int[] cpuVals);
    }

    private final Theme t;
    private final Actions actions;

    private final int[][] freqTables = new int[3][];
    private final int[] minIdx = new int[3];
    private final int[] maxIdx = new int[3];
    private final TextView[] minBtns = new TextView[3];
    private final TextView[] maxBtns = new TextView[3];

    private TextView outView;
    private final StringBuilder outBuf = new StringBuilder();

    public ToolboxPage(Context ctx, Theme theme, Actions actions) {
        super(ctx);
        this.t = theme;
        this.actions = actions;
        setVerticalScrollBarEnabled(false);
        setClipToPadding(false);

        for (int i = 0; i < 3; i++) {
            freqTables[i] = StatsCollector.readAvailableFreqs(i);
            minIdx[i] = 0;
            maxIdx[i] = Math.max(0, freqTables[i].length - 1);
        }

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(96));
        addView(root);

        // Header
        TextView title = new TextView(ctx);
        title.setText("工具箱与硬件调优");
        title.setTextColor(t.textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(t.sansBold);
        root.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText("整合 dirtyinit-hw.sh 全部调优分支、三簇 CPU 锁频与温控模块");
        sub.setTextColor(t.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setPadding(0, t.dp(2), 0, t.dp(12));
        root.addView(sub);

        // 1. One-tap Presets
        root.addView(UiKit.sectionTitle(ctx, t, "一键场景预设（需 Init 通道已激活）"));
        LinearLayout presetCard = UiKit.card(ctx, t);
        LinearLayout presetRow = new LinearLayout(ctx);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView beastBtn = UiKit.button(ctx, t, "狂暴模式", t.redSoft, t.red, t.red,
                v -> actions.onHwAction("beast", "狂暴模式 (Beast)"));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = t.dp(8);
        beastBtn.setLayoutParams(lp1);

        TextView turboBtn = UiKit.button(ctx, t, "调度加速", t.amberSoft, t.amber, t.amber,
                v -> actions.onHwAction("cpu_turbo", "调度加速 (Turbo)"));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.rightMargin = t.dp(8);
        turboBtn.setLayoutParams(lp2);

        TextView restoreBtn = UiKit.button(ctx, t, "全部还原", t.greenSoft, t.green, t.green,
                v -> actions.onHwAction("restore", "一键全部还原"));
        restoreBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        presetRow.addView(beastBtn);
        presetRow.addView(turboBtn);
        presetRow.addView(restoreBtn);
        presetCard.addView(presetRow);

        TextView presetNote = new TextView(ctx);
        presetNote.setText("狂暴模式 = 停温控 + 锁最高频 + 内存 VM 优化 + 触控升频；全部改动仅在运行时生效，重启自动还原。");
        presetNote.setTextColor(t.textMuted);
        presetNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        presetNote.setPadding(0, t.dp(8), 0, 0);
        presetCard.addView(presetNote);
        root.addView(presetCard);

        // 2. Direct Payload Thermal & Max CPU
        root.addView(UiKit.sectionTitle(ctx, t, "底层模块直写（无需 Shell 通道）"));
        LinearLayout directCard = UiKit.card(ctx, t);
        LinearLayout dRow = new LinearLayout(ctx);
        dRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView thOffBtn = UiKit.button(ctx, t, "关闭温控", t.redSoft, t.red, t.red,
                v -> actions.onDeployThermalOff());
        LinearLayout.LayoutParams dlp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        dlp1.rightMargin = t.dp(8);
        thOffBtn.setLayoutParams(dlp1);

        TextView thOnBtn = UiKit.button(ctx, t, "恢复温控", t.greenSoft, t.green, t.green,
                v -> actions.onDeployThermalOn());
        LinearLayout.LayoutParams dlp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        dlp2.rightMargin = t.dp(8);
        thOnBtn.setLayoutParams(dlp2);

        TextView maxBtn = UiKit.button(ctx, t, "锁全核满频", t.accentSoft, t.accent, t.accent,
                v -> actions.onDeployCpuMax());
        maxBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        dRow.addView(thOffBtn);
        dRow.addView(thOnBtn);
        dRow.addView(maxBtn);
        directCard.addView(dRow);
        root.addView(directCard);

        // 3. 3-Cluster CPU Frequency Locker (from tools3)
        root.addView(UiKit.sectionTitle(ctx, t, "CPU 三簇自定义锁频器（Tools3 融合）"));
        LinearLayout cpuCard = UiKit.card(ctx, t);
        String[] clusterNames = {"小核集群 (Policy 0)", "中核集群 (Policy 1)", "大核集群 (Policy 2)"};
        for (int i = 0; i < 3; i++) {
            final int cluster = i;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, t.dp(6), 0, t.dp(6));

            TextView lbl = new TextView(ctx);
            lbl.setText(clusterNames[i]);
            lbl.setTextColor(t.textPrimary);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            lbl.setTypeface(t.sansBold);
            lbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f));

            TextView bMin = UiKit.chip(ctx, t, fmtShort(freqTables[i][minIdx[i]]), t.surfaceAlt, t.textPrimary, v -> {
                minIdx[cluster] = (minIdx[cluster] + 1) % freqTables[cluster].length;
                if (minIdx[cluster] > maxIdx[cluster]) maxIdx[cluster] = minIdx[cluster];
                refreshCpuLabels();
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f);
            blp.rightMargin = t.dp(6);
            bMin.setLayoutParams(blp);

            TextView bMax = UiKit.chip(ctx, t, fmtShort(freqTables[i][maxIdx[i]]), t.accentSoft, t.accent, v -> {
                maxIdx[cluster] = (maxIdx[cluster] + 1) % freqTables[cluster].length;
                if (maxIdx[cluster] < minIdx[cluster]) minIdx[cluster] = maxIdx[cluster];
                refreshCpuLabels();
            });
            bMax.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f));

            minBtns[i] = bMin;
            maxBtns[i] = bMax;

            row.addView(lbl);
            row.addView(bMin);
            row.addView(bMax);
            cpuCard.addView(row);
        }

        TextView applyCpuBtn = UiKit.button(ctx, t, "下发自定义三簇频率（最小 / 最大）",
                t.accent, t.accentText, 0, v -> {
                    int[] vals = new int[6];
                    for (int i = 0; i < 3; i++) {
                        vals[i * 2] = freqTables[i][minIdx[i]];
                        vals[i * 2 + 1] = freqTables[i][maxIdx[i]];
                    }
                    actions.onDeployCpuCustom(vals);
                });
        LinearLayout.LayoutParams aclp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        aclp.topMargin = t.dp(8);
        applyCpuBtn.setLayoutParams(aclp);
        cpuCard.addView(applyCpuBtn);
        root.addView(cpuCard);

        // 4. Hardware Tuning Toolbox (dirtyinit-hw.sh)
        root.addView(UiKit.sectionTitle(ctx, t, "Kirin 990 硬件调优工具集"));
        LinearLayout hwCard = UiKit.card(ctx, t);

        hwCard.addView(UiKit.actionRow(ctx, t, "综合硬件体检", "查看 CPU / 温控 / 内存 / 触控 / SELinux 完整状态",
                "体检", t.accentSoft, t.accent, v -> actions.onHwAction("status", "综合硬件体检")));
        hwCard.addView(UiKit.divider(ctx, t));

        hwCard.addView(toolGroupRow(ctx, "温控深度管理", "hwpged / thermal-daemon / thermal_zone",
                new String[]{"状态", "停温控", "恢复"},
                new String[]{"thermal_status", "thermal_stop", "thermal_restore"},
                new int[]{t.surfaceAlt, t.redSoft, t.greenSoft},
                new int[]{t.textPrimary, t.red, t.green}));
        hwCard.addView(UiKit.divider(ctx, t));

        hwCard.addView(toolGroupRow(ctx, "内存与 VM 优化", "swappiness / min_free_kbytes / 清理缓存",
                new String[]{"状态", "优化", "恢复"},
                new String[]{"mem_status", "mem_opt", "mem_restore"},
                new int[]{t.surfaceAlt, t.purpleSoft, t.greenSoft},
                new int[]{t.textPrimary, t.purple, t.green}));
        hwCard.addView(UiKit.divider(ctx, t));

        hwCard.addView(toolGroupRow(ctx, "触控与升频响应", "schedutil 升频曲线与快速响应调优",
                new String[]{"状态", "加速", "恢复"},
                new String[]{"touch_status", "touch_tune", "touch_restore"},
                new int[]{t.surfaceAlt, t.amberSoft, t.greenSoft},
                new int[]{t.textPrimary, t.amber, t.green}));
        hwCard.addView(UiKit.divider(ctx, t));

        hwCard.addView(toolGroupRow(ctx, "CPU 调度器切换", "performance / schedutil / powersave",
                new String[]{"性能", "均衡", "省电", "恢复"},
                new String[]{"cpu_gov performance", "cpu_gov schedutil", "cpu_gov powersave", "cpu_restore"},
                new int[]{t.redSoft, t.accentSoft, t.greenSoft, t.surfaceAlt},
                new int[]{t.red, t.accent, t.green, t.textPrimary}));
        hwCard.addView(UiKit.divider(ctx, t));

        hwCard.addView(toolGroupRow(ctx, "SELinux 运行时状态", "仅临时切换，重启自动恢复 Enforcing",
                new String[]{"查询", "宽容", "强制"},
                new String[]{"selinux", "selinux off", "selinux on"},
                new int[]{t.surfaceAlt, t.amberSoft, t.greenSoft},
                new int[]{t.textPrimary, t.amber, t.green}));
        root.addView(hwCard);

        // 5. Output panel
        root.addView(UiKit.sectionTitle(ctx, t, "工具执行输出"));
        LinearLayout outCard = UiKit.card(ctx, t);
        LinearLayout oh = new LinearLayout(ctx);
        oh.setOrientation(LinearLayout.HORIZONTAL);
        oh.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ohlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ohlp.bottomMargin = t.dp(8);
        oh.setLayoutParams(ohlp);

        TextView ohTitle = new TextView(ctx);
        ohTitle.setText("最近执行结果");
        ohTitle.setTextColor(t.textSecondary);
        ohTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        ohTitle.setTypeface(t.sansBold);
        ohTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView copyBtn = UiKit.chip(ctx, t, "复制", t.surfaceAlt, t.textPrimary,
                v -> UiKit.copyToClipboard(ctx, "工具输出", outBuf.toString(), "已复制输出结果"));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.rightMargin = t.dp(6);
        copyBtn.setLayoutParams(clp);

        TextView clearBtn = UiKit.chip(ctx, t, "清空", t.surfaceAlt, t.textSecondary, v -> {
            outBuf.setLength(0);
            outView.setText("等待执行工具操作...");
        });

        oh.addView(ohTitle);
        oh.addView(copyBtn);
        oh.addView(clearBtn);
        outCard.addView(oh);

        outView = new TextView(ctx);
        outView.setText("点击上方任意调优工具即可执行，结果将显示在此处。");
        outView.setTextColor(t.termText);
        outView.setBackground(UiKit.roundRect(t.termBg, t.cardBorder, t.dp(1), t.dp(12)));
        outView.setPadding(t.dp(12), t.dp(10), t.dp(12), t.dp(10));
        outView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        outView.setTypeface(t.mono);
        outView.setMinLines(5);
        outCard.addView(outView);
        root.addView(outCard);
    }

    private LinearLayout toolGroupRow(Context ctx, String title, String subtitle,
                                      String[] labels, String[] cmds, int[] bgs, int[] fgs) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, t.dp(6), 0, t.dp(6));

        TextView t1 = new TextView(ctx);
        t1.setText(title);
        t1.setTextColor(t.textPrimary);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t1.setTypeface(t.sansBold);

        TextView t2 = new TextView(ctx);
        t2.setText(subtitle);
        t2.setTextColor(t.textSecondary);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t2.setPadding(0, t.dp(2), 0, t.dp(8));

        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final String cmd = cmds[i];
            final String lbl = title + " · " + labels[i];
            TextView b = UiKit.button(ctx, t, labels[i], bgs[i], fgs[i], 0,
                    v -> actions.onHwAction(cmd, lbl));
            b.setMinHeight(t.dp(34));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            b.setPadding(t.dp(8), t.dp(6), t.dp(8), t.dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i < labels.length - 1) lp.rightMargin = t.dp(6);
            b.setLayoutParams(lp);
            btnRow.addView(b);
        }

        box.addView(t1);
        box.addView(t2);
        box.addView(btnRow);
        return box;
    }

    private void refreshCpuLabels() {
        for (int i = 0; i < 3; i++) {
            minBtns[i].setText("最小 " + fmtShort(freqTables[i][minIdx[i]]));
            maxBtns[i].setText("最大 " + fmtShort(freqTables[i][maxIdx[i]]));
        }
    }

    private static String fmtShort(int khz) {
        return String.format("%.2fG", khz / 1_000_000.0);
    }

    public void appendOutput(String text) {
        if (text == null) return;
        outBuf.append(text);
        if (!text.endsWith("\n")) outBuf.append('\n');
        if (outBuf.length() > 20000) {
            outBuf.delete(0, outBuf.length() - 15000);
        }
        outView.setText(outBuf.toString());
    }
}
