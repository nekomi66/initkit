package com.dirty.init.initkit;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public final class TerminalPage extends LinearLayout {
    public interface Listener {
        void onRunCommand(String cmd, int mode);
    }

    private final Theme t;
    private final Config config;
    private final Listener listener;

    private int mode = InitShellClient.MODE_INIT;
    private TextView modeInitBtn;
    private TextView modeLocalBtn;
    private TextView statusBadge;
    private ScrollView outScroll;
    private TextView outView;
    private EditText inputEdit;

    private final List<String> lines = new ArrayList<>();
    private final List<String> history = new ArrayList<>();
    private int historyPos = -1;

    public TerminalPage(Context ctx, Theme theme, Config config, Listener listener) {
        super(ctx);
        this.t = theme;
        this.config = config;
        this.listener = listener;
        setOrientation(VERTICAL);
        setPadding(t.dp(16), t.dp(12), t.dp(16), t.dp(92));

        // Top bar
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams tlp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = t.dp(10);
        top.setLayoutParams(tlp);

        TextView title = new TextView(ctx);
        title.setText("内置终端");
        title.setTextColor(t.textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(t.sansBold);
        title.setLayoutParams(new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        statusBadge = UiKit.pillBadge(ctx, t, "Init 离线", t.amber, t.amberSoft);
        top.addView(title);
        top.addView(statusBadge);
        addView(top);

        // Mode switcher + utility actions
        LinearLayout modeRow = new LinearLayout(ctx);
        modeRow.setOrientation(HORIZONTAL);
        modeRow.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams mlp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        mlp.bottomMargin = t.dp(10);
        modeRow.setLayoutParams(mlp);

        modeInitBtn = UiKit.chip(ctx, t, "Init Root Shell", t.accentSoft, t.accent, v -> setMode(InitShellClient.MODE_INIT));
        LayoutParams m1 = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        m1.rightMargin = t.dp(8);
        modeInitBtn.setLayoutParams(m1);

        modeLocalBtn = UiKit.chip(ctx, t, "本机 Shell", t.surfaceAlt, t.textSecondary, v -> setMode(InitShellClient.MODE_LOCAL));
        LayoutParams m2 = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        m2.rightMargin = t.dp(8);
        modeLocalBtn.setLayoutParams(m2);

        TextView spacer = new TextView(ctx);
        spacer.setLayoutParams(new LayoutParams(0, 1, 1f));

        TextView copyBtn = UiKit.chip(ctx, t, "复制", t.surfaceAlt, t.textPrimary,
                v -> UiKit.copyToClipboard(ctx, "终端输出", getAllText(), "已复制终端输出"));
        LayoutParams c1 = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        c1.rightMargin = t.dp(6);
        copyBtn.setLayoutParams(c1);

        TextView clearBtn = UiKit.chip(ctx, t, "清屏", t.surfaceAlt, t.textSecondary, v -> clear());

        modeRow.addView(modeInitBtn);
        modeRow.addView(modeLocalBtn);
        modeRow.addView(spacer);
        modeRow.addView(copyBtn);
        modeRow.addView(clearBtn);
        addView(modeRow);

        // Quick command chips
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LayoutParams hlp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = t.dp(10);
        hsv.setLayoutParams(hlp);

        LinearLayout chipBar = new LinearLayout(ctx);
        chipBar.setOrientation(HORIZONTAL);
        String[][] quickCmds = {
                {"身份 id", "id"},
                {"SELinux", "getenforce"},
                {"ADB 端口", "getprop service.adb.tcp.port"},
                {"内核信息", "uname -a"},
                {"CPU 频率", "cat /sys/devices/system/cpu/cpufreq/policy*/scaling_cur_freq 2>/dev/null"},
                {"硬件体检", "sh /data/local/tmp/dirtyinit-hw.sh status"},
                {"通道文件", "ls -la /dev/di_in /dev/di_out 2>&1"}
        };
        for (String[] pair : quickCmds) {
            TextView ch = UiKit.chip(ctx, t, pair[0], t.surface, t.textPrimary, v -> execute(pair[1]));
            LayoutParams clp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            clp.rightMargin = t.dp(6);
            ch.setLayoutParams(clp);
            chipBar.addView(ch);
        }
        hsv.addView(chipBar);
        addView(hsv);

        // Output console
        outScroll = new ScrollView(ctx);
        outScroll.setBackground(UiKit.roundRect(t.termBg, t.cardBorder, t.dp(1), t.dp(16)));
        LayoutParams oslp = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        oslp.bottomMargin = t.dp(10);
        outScroll.setLayoutParams(oslp);

        outView = new TextView(ctx);
        outView.setTextColor(t.termText);
        outView.setTypeface(t.mono);
        outView.setTextSize(TypedValue.COMPLEX_UNIT_SP, config.getTermFontSize());
        outView.setPadding(t.dp(12), t.dp(12), t.dp(12), t.dp(12));
        outView.setTextIsSelectable(true);
        outScroll.addView(outView);
        addView(outScroll);

        // Input bar
        LinearLayout inRow = new LinearLayout(ctx);
        inRow.setOrientation(HORIZONTAL);
        inRow.setGravity(Gravity.CENTER_VERTICAL);
        inRow.setBackground(UiKit.roundRect(t.surface, t.cardBorder, t.dp(1), t.dp(14)));
        inRow.setPadding(t.dp(10), t.dp(4), t.dp(6), t.dp(4));

        TextView histBtn = UiKit.chip(ctx, t, "↑", t.surfaceAlt, t.textSecondary, v -> recallHistory());
        LayoutParams hbLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        hbLp.rightMargin = t.dp(6);
        histBtn.setLayoutParams(hbLp);

        inputEdit = new EditText(ctx);
        inputEdit.setHint("输入 Shell 命令，回车执行...");
        inputEdit.setHintTextColor(t.textMuted);
        inputEdit.setTextColor(t.textPrimary);
        inputEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        inputEdit.setTypeface(t.mono);
        inputEdit.setBackground(null);
        inputEdit.setSingleLine(true);
        inputEdit.setImeOptions(EditorInfo.IME_ACTION_SEND);
        inputEdit.setLayoutParams(new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        inputEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                submitInput();
                return true;
            }
            return false;
        });

        TextView sendBtn = UiKit.button(ctx, t, "执行", t.accent, t.accentText, 0, v -> submitInput());
        sendBtn.setMinHeight(t.dp(36));
        sendBtn.setPadding(t.dp(14), t.dp(6), t.dp(14), t.dp(6));

        inRow.addView(histBtn);
        inRow.addView(inputEdit);
        inRow.addView(sendBtn);
        addView(inRow);

        appendLine("InitKit 终端已就绪。支持 Init Root Shell 与本机 Shell 切换。");
        setMode(InitShellClient.MODE_INIT);
    }

    private void setMode(int newMode) {
        this.mode = newMode;
        boolean isInit = (mode == InitShellClient.MODE_INIT);
        modeInitBtn.setBackground(UiKit.roundRect(isInit ? t.accentSoft : t.surfaceAlt, isInit ? t.accent : t.cardBorder, t.dp(1), t.dp(999)));
        modeInitBtn.setTextColor(isInit ? t.accent : t.textSecondary);
        modeLocalBtn.setBackground(UiKit.roundRect(!isInit ? t.accentSoft : t.surfaceAlt, !isInit ? t.accent : t.cardBorder, t.dp(1), t.dp(999)));
        modeLocalBtn.setTextColor(!isInit ? t.accent : t.textSecondary);
    }

    private void submitInput() {
        String cmd = inputEdit.getText().toString().trim();
        if (cmd.isEmpty()) return;
        inputEdit.setText("");
        execute(cmd);
    }

    private void execute(String cmd) {
        history.add(cmd);
        historyPos = history.size();
        String prefix = (mode == InitShellClient.MODE_INIT) ? "init# " : "sh$ ";
        appendLine(prefix + cmd);
        if (listener != null) {
            listener.onRunCommand(cmd, mode);
        }
    }

    private void recallHistory() {
        if (history.isEmpty()) return;
        historyPos = (historyPos <= 0) ? history.size() - 1 : historyPos - 1;
        inputEdit.setText(history.get(historyPos));
        inputEdit.setSelection(inputEdit.getText().length());
    }

    public void updateChannelReady(boolean ready) {
        if (ready) {
            statusBadge.setText("Init 在线");
            statusBadge.setTextColor(t.green);
            statusBadge.setBackground(UiKit.roundRect(t.greenSoft, 0, 0, t.dp(999)));
        } else {
            statusBadge.setText("Init 离线");
            statusBadge.setTextColor(t.amber);
            statusBadge.setBackground(UiKit.roundRect(t.amberSoft, 0, 0, t.dp(999)));
        }
    }

    public void refreshFontSize() {
        outView.setTextSize(TypedValue.COMPLEX_UNIT_SP, config.getTermFontSize());
    }

    public void appendLine(String text) {
        if (text == null) return;
        for (String l : text.split("\n", -1)) {
            lines.add(l);
        }
        int max = config.getTermMaxLines();
        while (lines.size() > max) {
            lines.remove(0);
        }
        outView.setText(getAllText());
        outScroll.post(() -> outScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    public void clear() {
        lines.clear();
        outView.setText("");
    }

    private String getAllText() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }
}
