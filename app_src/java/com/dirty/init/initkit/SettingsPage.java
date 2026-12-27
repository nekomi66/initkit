package com.dirty.init.initkit;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class SettingsPage extends ScrollView {
    public interface Listener {
        void onThemeChanged(boolean dark);
        void onKeepAwakeChanged(boolean keep);
        void onFontSizeChanged();
        void onApiToggle(boolean enabled);
        void onApiPortChanged(int newPort);
        void onCheckUpdate();
        void onViewNotice();
        void onOpenUrl(String url);
    }

    private final Theme t;
    private final Config config;
    private final Listener listener;

    private TextView apiBadge;
    private TextView tokenValue;
    private TextView portValue;
    private TextView fontValue;

    public SettingsPage(Context ctx, Theme theme, Config config, Listener listener) {
        super(ctx);
        this.t = theme;
        this.config = config;
        this.listener = listener;
        setVerticalScrollBarEnabled(false);
        setClipToPadding(false);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(96));
        addView(root);

        TextView title = new TextView(ctx);
        title.setText("设置与偏好");
        title.setTextColor(t.textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(t.sansBold);
        root.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText("外观主题、终端显示、本地 API 桥与安全选项");
        sub.setTextColor(t.textSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setPadding(0, t.dp(2), 0, t.dp(12));
        root.addView(sub);

        // 1. Appearance & Terminal
        root.addView(UiKit.sectionTitle(ctx, t, "界面与终端"));
        LinearLayout uiCard = UiKit.card(ctx, t);

        uiCard.addView(switchRow(ctx, "深色模式", "切换夜间深色与日间浅色外观（立即生效）",
                config.isDarkTheme(), (btn, checked) -> {
                    config.setDarkTheme(checked);
                    listener.onThemeChanged(checked);
                }));
        uiCard.addView(UiKit.divider(ctx, t));

        uiCard.addView(switchRow(ctx, "保持屏幕常亮", "运行时防止屏幕自动熄灭",
                config.isKeepAwake(), (btn, checked) -> {
                    config.setKeepAwake(checked);
                    listener.onKeepAwakeChanged(checked);
                }));
        uiCard.addView(UiKit.divider(ctx, t));

        LinearLayout fontRow = new LinearLayout(ctx);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);
        fontRow.setGravity(Gravity.CENTER_VERTICAL);
        fontRow.setPadding(0, t.dp(8), 0, t.dp(4));

        LinearLayout fl = new LinearLayout(ctx);
        fl.setOrientation(LinearLayout.VERTICAL);
        fl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView ft1 = new TextView(ctx);
        ft1.setText("终端字号");
        ft1.setTextColor(t.textPrimary);
        ft1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        ft1.setTypeface(t.sansBold);
        fontValue = new TextView(ctx);
        fontValue.setText("当前 " + config.getTermFontSize() + " sp");
        fontValue.setTextColor(t.textSecondary);
        fontValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        fl.addView(ft1);
        fl.addView(fontValue);

        TextView minusBtn = UiKit.chip(ctx, t, " － ", t.surfaceAlt, t.textPrimary, v -> {
            config.setTermFontSize(config.getTermFontSize() - 1);
            fontValue.setText("当前 " + config.getTermFontSize() + " sp");
            listener.onFontSizeChanged();
        });
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ml.rightMargin = t.dp(6);
        minusBtn.setLayoutParams(ml);

        TextView plusBtn = UiKit.chip(ctx, t, " ＋ ", t.surfaceAlt, t.textPrimary, v -> {
            config.setTermFontSize(config.getTermFontSize() + 1);
            fontValue.setText("当前 " + config.getTermFontSize() + " sp");
            listener.onFontSizeChanged();
        });

        fontRow.addView(fl);
        fontRow.addView(minusBtn);
        fontRow.addView(plusBtn);
        uiCard.addView(fontRow);
        root.addView(uiCard);

        // 2. Local API Bridge
        root.addView(UiKit.sectionTitle(ctx, t, "本地 API 桥（仅监听 127.0.0.1）"));
        LinearLayout apiCard = UiKit.card(ctx, t);

        LinearLayout apiTop = new LinearLayout(ctx);
        apiTop.setOrientation(LinearLayout.HORIZONTAL);
        apiTop.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        atlp.bottomMargin = t.dp(6);
        apiTop.setLayoutParams(atlp);

        TextView apiT = new TextView(ctx);
        apiT.setText("HTTP API 服务状态");
        apiT.setTextColor(t.textPrimary);
        apiT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        apiT.setTypeface(t.sansBold);
        apiT.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        apiBadge = UiKit.pillBadge(ctx, t, "未启动", t.textSecondary, t.surfaceAlt);
        apiTop.addView(apiT);
        apiTop.addView(apiBadge);
        apiCard.addView(apiTop);

        apiCard.addView(switchRow(ctx, "启用本地 API 桥", "支持 /ping /status /exec /deploy /hw 接口",
                config.isApiEnabled(), (btn, checked) -> {
                    config.setApiEnabled(checked);
                    listener.onApiToggle(checked);
                }));
        apiCard.addView(UiKit.divider(ctx, t));

        LinearLayout portRow = new LinearLayout(ctx);
        portRow.setOrientation(LinearLayout.HORIZONTAL);
        portRow.setGravity(Gravity.CENTER_VERTICAL);
        portRow.setPadding(0, t.dp(8), 0, t.dp(8));

        LinearLayout pl = new LinearLayout(ctx);
        pl.setOrientation(LinearLayout.VERTICAL);
        pl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView pt1 = new TextView(ctx);
        pt1.setText("监听端口");
        pt1.setTextColor(t.textPrimary);
        pt1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        pt1.setTypeface(t.sansBold);
        portValue = new TextView(ctx);
        portValue.setText("127.0.0.1:" + config.getApiPort());
        portValue.setTextColor(t.textSecondary);
        portValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        portValue.setTypeface(t.mono);
        pl.addView(pt1);
        pl.addView(portValue);

        TextView editPortBtn = UiKit.chip(ctx, t, "修改端口", t.surfaceAlt, t.textPrimary, v -> showPortDialog(ctx));
        portRow.addView(pl);
        portRow.addView(editPortBtn);
        apiCard.addView(portRow);
        apiCard.addView(UiKit.divider(ctx, t));

        TextView tkLbl = new TextView(ctx);
        tkLbl.setText("Bearer 鉴权令牌 (Token)");
        tkLbl.setTextColor(t.textPrimary);
        tkLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tkLbl.setTypeface(t.sansBold);
        tkLbl.setPadding(0, t.dp(6), 0, t.dp(4));
        apiCard.addView(tkLbl);

        tokenValue = new TextView(ctx);
        tokenValue.setText(config.getApiToken());
        tokenValue.setTextColor(t.accent);
        tokenValue.setTypeface(t.mono);
        tokenValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tokenValue.setBackground(UiKit.roundRect(t.surfaceAlt, t.cardBorder, t.dp(1), t.dp(10)));
        tokenValue.setPadding(t.dp(10), t.dp(8), t.dp(10), t.dp(8));
        apiCard.addView(tokenValue);

        LinearLayout tkBtns = new LinearLayout(ctx);
        tkBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tblp.topMargin = t.dp(8);
        tkBtns.setLayoutParams(tblp);

        TextView cpToken = UiKit.button(ctx, t, "复制令牌", t.accentSoft, t.accent, 0,
                v -> UiKit.copyToClipboard(ctx, "InitKit Token", config.getApiToken(), "已复制 Token"));
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b1.rightMargin = t.dp(6);
        cpToken.setLayoutParams(b1);

        TextView rotToken = UiKit.button(ctx, t, "轮换令牌", t.surfaceAlt, t.textPrimary, t.cardBorder, v -> {
            String nt = config.rotateApiToken();
            tokenValue.setText(nt);
            Toast.makeText(ctx, "已生成新 Token", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b2.rightMargin = t.dp(6);
        rotToken.setLayoutParams(b2);

        TextView cpCurl = UiKit.button(ctx, t, "复制 curl", t.greenSoft, t.green, 0, v -> {
            String cmd = "curl -s -H \"Authorization: Bearer " + config.getApiToken()
                    + "\" http://127.0.0.1:" + config.getApiPort() + "/status";
            UiKit.copyToClipboard(ctx, "InitKit curl", cmd, "已复制 curl 测试命令");
        });
        cpCurl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        tkBtns.addView(cpToken);
        tkBtns.addView(rotToken);
        tkBtns.addView(cpCurl);
        apiCard.addView(tkBtns);
        root.addView(apiCard);

        // 3. Safety & About
        root.addView(UiKit.sectionTitle(ctx, t, "安全与关于"));
        LinearLayout safeCard = UiKit.card(ctx, t);
        safeCard.addView(switchRow(ctx, "切换模块前二次确认", "防止单次开机混用不同模块导致异常",
                config.isConfirmPayloadSwitch(), (btn, checked) -> config.setConfirmPayloadSwitch(checked)));
        safeCard.addView(UiKit.divider(ctx, t));

        // Update & Notice buttons
        LinearLayout remoteBtns = new LinearLayout(ctx);
        remoteBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rblp.topMargin = t.dp(8);
        rblp.bottomMargin = t.dp(8);
        remoteBtns.setLayoutParams(rblp);

        TextView checkUpdBtn = UiKit.button(ctx, t, "检查 GitHub 更新", t.accentSoft, t.accent, 0,
                v -> listener.onCheckUpdate());
        LinearLayout.LayoutParams u1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        u1.rightMargin = t.dp(8);
        checkUpdBtn.setLayoutParams(u1);

        TextView noticeBtn = UiKit.button(ctx, t, "查看最新公告", t.purpleSoft, t.purple, 0,
                v -> listener.onViewNotice());
        noticeBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        remoteBtns.addView(checkUpdBtn);
        remoteBtns.addView(noticeBtn);
        safeCard.addView(remoteBtns);
        safeCard.addView(UiKit.divider(ctx, t));

        TextView about = new TextView(ctx);
        about.setText("InitKit v2.2.0 (中文融合版)\n"
                + "包名：com.dirty.init  ·  架构：arm64-v8a\n\n"
                + "作者：Nekomi (@nekomi66)\n"
                + "项目仓库：github.com/nekomi66/initkit\n\n"
                + "特别鸣谢：\n"
                + "感谢上游开源项目 OxfordP (@chenwentao123456) 的 dirtyinit 与 dirtyinit-tool 提供的底层原语、payload 工具链及调优脚本基础。\n\n"
                + "声明：本软件仅供自有已授权设备的本地研究、测试与性能调优使用，全部修改均为运行时生效，重启自动还原。");
        about.setTextColor(t.textSecondary);
        about.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        about.setPadding(0, t.dp(8), 0, t.dp(8));
        safeCard.addView(about);

        LinearLayout linkBtns = new LinearLayout(ctx);
        linkBtns.setOrientation(LinearLayout.HORIZONTAL);

        TextView repoBtn = UiKit.button(ctx, t, "本项目仓库", t.surfaceAlt, t.textPrimary, t.cardBorder,
                v -> listener.onOpenUrl(RemoteService.REPO_URL));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l1.rightMargin = t.dp(8);
        repoBtn.setLayoutParams(l1);

        TextView upBtn = UiKit.button(ctx, t, "鸣谢上游仓库", t.surfaceAlt, t.textPrimary, t.cardBorder,
                v -> listener.onOpenUrl(RemoteService.UPSTREAM_URL));
        upBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        linkBtns.addView(repoBtn);
        linkBtns.addView(upBtn);
        safeCard.addView(linkBtns);
        root.addView(safeCard);
    }

    private LinearLayout switchRow(Context ctx, String title, String subtitle, boolean checked,
                                   android.widget.CompoundButton.OnCheckedChangeListener l) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, t.dp(8), 0, t.dp(8));

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        llp.rightMargin = t.dp(10);
        left.setLayoutParams(llp);

        TextView t1 = new TextView(ctx);
        t1.setText(title);
        t1.setTextColor(t.textPrimary);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t1.setTypeface(t.sansBold);

        TextView t2 = new TextView(ctx);
        t2.setText(subtitle);
        t2.setTextColor(t.textSecondary);
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t2.setPadding(0, t.dp(2), 0, 0);

        left.addView(t1);
        left.addView(t2);

        Switch sw = UiKit.styledSwitch(ctx, t, checked);
        sw.setOnCheckedChangeListener(l);

        row.addView(left);
        row.addView(sw);
        return row;
    }

    private void showPortDialog(Context ctx) {
        EditText input = new EditText(ctx);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(config.getApiPort()));
        input.setPadding(t.dp(18), t.dp(12), t.dp(18), t.dp(12));
        new AlertDialog.Builder(ctx)
                .setTitle("修改本地 API 端口")
                .setMessage("请输入 1024 ~ 65535 之间的端口号：")
                .setView(input)
                .setPositiveButton("确定", (d, w) -> {
                    try {
                        int p = Integer.parseInt(input.getText().toString().trim());
                        if (p >= 1024 && p <= 65535) {
                            config.setApiPort(p);
                            portValue.setText("127.0.0.1:" + p);
                            listener.onApiPortChanged(p);
                        } else {
                            Toast.makeText(ctx, "端口范围需在 1024 ~ 65535", Toast.LENGTH_SHORT).show();
                        }
                    } catch (Exception e) {
                        Toast.makeText(ctx, "端口格式无效", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    public void updateApiRunning(boolean running) {
        if (running) {
            apiBadge.setText("运行中 :" + config.getApiPort());
            apiBadge.setTextColor(t.green);
            apiBadge.setBackground(UiKit.roundRect(t.greenSoft, 0, 0, t.dp(999)));
        } else {
            apiBadge.setText("未启动");
            apiBadge.setTextColor(t.textSecondary);
            apiBadge.setBackground(UiKit.roundRect(t.surfaceAlt, 0, 0, t.dp(999)));
        }
    }
}
