package com.sxppya.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    static final String MODULE_DIR = "/data/adb/modules/sxppya";
    static final String SERVICE = MODULE_DIR + "/Scripts/sxppya.service";
    static final String MODE_SCRIPT = MODULE_DIR + "/Scripts/sxppya.mode";
    static final String CONFIG = "/sdcard/Android/sxppya/config.yaml";
    static final String LOG_FILE = "/sdcard/Android/sxppya/内核日志.txt";
    static final String API = "http://127.0.0.1:9090";
    static final String WEBUI = "http://127.0.0.1:9090/ui";

    final ExecutorService io = Executors.newCachedThreadPool();
    final Handler ui = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;

    FrameLayout content;
    LinearLayout navBar;
    LinearLayout[] navItems = new LinearLayout[4];
    ImageView[] navIcons = new ImageView[4];
    TextView[] navLabels = new TextView[4];
    String[] navNames = {"首页", "面板", "工具", "设置"};
    int[] navIconRes = {R.drawable.ic_nav_home, R.drawable.ic_nav_panel,
            R.drawable.ic_nav_tools, R.drawable.ic_nav_settings};
    int currentTab = 0;
    boolean dark;
    int bg, card, textMain, textSub, accent, divider, error;

    // home state
    FrameLayout statusCard;
    View statusDot;
    ImageView statusWatermark;
    TextView statusText, statusSub, statusSupport;
    LinearLayout actionBox;
    TextView speedDown, speedUp, speedFoot;
    TextView resMem, resCpu, resHeadRight;
    FrameLayout cpuProgress;
    TextView latencyText, ipText;
    TextView subRemain, subUsed, subTotal, subFoot;
    FrameLayout subProgress;
    boolean running = false;
    boolean statusError = false;
    String busyAction = null;
    String mode = "ebpf";
    String coreVersion = "";
    long lastUp = -1, lastDown = -1, lastTime = 0;
    long lastCpuTicks = -1, lastCpuAt = 0;
    final Runnable poller = new Runnable() {
        @Override public void run() {
            if (currentTab == 0) refreshHome(false);
            ui.postDelayed(this, 2000);
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("sxppya", MODE_PRIVATE);
        int theme = prefs.getInt("theme", 0);
        boolean sysDark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        dark = theme == 2 || (theme == 0 && sysDark);
        // Miuix default palette
        bg = dark ? 0xFF000000 : 0xFFF7F7F7;
        card = dark ? 0xFF242424 : 0xFFFFFFFF;
        textMain = dark ? 0xCCFFFFFF : 0xCC000000;
        textSub = dark ? 0x80FFFFFF : 0x99000000;
        accent = 0xFF3482FF;
        error = 0xFFE94634;
        divider = dark ? 0xFF393939 : 0xFFE0E0E0;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout navWrap = new LinearLayout(this);
        navWrap.setOrientation(LinearLayout.VERTICAL);
        navWrap.setBackgroundColor(bg);
        View navLine = new View(this);
        navLine.setBackgroundColor(divider);
        navWrap.addView(navLine, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(bg);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            ImageView icon = icon(navIconRes[i], 26, textMain);
            TextView label = tv(navNames[i], 12, textMain, 0);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-2, -2);
            llp.topMargin = dp(2);
            item.addView(icon);
            item.addView(label, llp);
            item.setOnClickListener(v -> showTab(idx));
            navItems[i] = item;
            navIcons[i] = icon;
            navLabels[i] = label;
            navBar.addView(item, new LinearLayout.LayoutParams(0, dp(64), 1));
        }
        navWrap.addView(navBar, new LinearLayout.LayoutParams(-1, -2));
        root.addView(navWrap, new LinearLayout.LayoutParams(-1, -2));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, 0);
            navWrap.setPadding(0, 0, 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);
        showTab(0);
        ui.postDelayed(poller, 500);
    }

    @Override protected void onDestroy() {
        ui.removeCallbacks(poller);
        io.shutdownNow();
        super.onDestroy();
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    int alpha(int color, float a) {
        return Color.argb((int) (Color.alpha(color) * a), Color.red(color),
                Color.green(color), Color.blue(color));
    }

    GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    // weight: 0 normal, 1 medium, 2 semibold (bold approx)
    TextView tv(String s, int size, int color, int weight) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (weight == 1) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        else if (weight >= 2) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    TextView tv(String s, int size, int color, boolean bold) {
        return tv(s, size, color, bold ? 2 : 0);
    }

    ImageView icon(int res, int sizeDp, int color) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(color);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    LinearLayout cardBox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(card, 18));
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(12));
        l.setLayoutParams(lp);
        return l;
    }

    Button btn(String s, boolean primary) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextColor(primary ? Color.WHITE : accent);
        b.setBackground(round(primary ? accent : alpha(accent, dark ? 0.22f : 0.12f), 14));
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.setMargins(dp(4), dp(6), dp(4), dp(2));
        b.setLayoutParams(lp);
        return b;
    }

    void styleInput(EditText e) {
        e.setTextColor(textMain);
        e.setHintTextColor(textSub);
        e.setBackground(round(bg, 12));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(6), 0, dp(6));
        e.setLayoutParams(lp);
    }

    void styleSwitch(Switch sw) {
        ColorStateList track = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{alpha(accent, 0.55f), alpha(textMain, 0.22f)});
        ColorStateList thumb = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{accent, dark ? 0xFF8A8A8A : 0xFFFFFFFF});
        sw.setTrackTintList(track);
        sw.setThumbTintList(thumb);
    }

    View rowItem(String title, String sub, View.OnClickListener click) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, dp(12), 0, dp(12));
        l.addView(tv(title, 16, textMain, 0));
        if (sub != null && !sub.isEmpty()) {
            TextView s = tv(sub, 13, textSub, 0);
            s.setPadding(0, dp(3), 0, 0);
            l.addView(s);
        }
        if (click != null) l.setOnClickListener(click);
        return l;
    }

    View dividerLine() {
        View v = new View(this);
        v.setBackgroundColor(divider);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        return v;
    }

    ScrollView scrollPage(LinearLayout inner) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(bg);
        sv.setFillViewport(true);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(12), dp(4), dp(12), dp(16));
        sv.addView(inner, new ViewGroup.LayoutParams(-1, -2));
        return sv;
    }

    TextView pageTitle(String s) {
        TextView t = tv(s, 24, textMain, 2);
        t.setPadding(dp(4), dp(14), dp(4), dp(12));
        return t;
    }

    void toast(String s) { ui.post(() -> Toast.makeText(this, s, Toast.LENGTH_SHORT).show()); }

    void showTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < 4; i++) {
            boolean sel = i == idx;
            navItems[i].setAlpha(sel ? 1f : 0.4f);
            navLabels[i].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        content.removeAllViews();
        if (idx == 0) content.addView(homePage());
        else if (idx == 1) content.addView(panelPage());
        else if (idx == 2) content.addView(toolsPage());
        else content.addView(settingsPage());
    }

    void showSubPage(String title, View body) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(16), 0);
        ImageView back = icon(R.drawable.ic_arrow_back, 24, textMain);
        back.setPadding(dp(8), dp(8), dp(8), dp(8));
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        back.setOnClickListener(v -> showTab(currentTab));
        bar.addView(back);
        TextView t = tv(title, 18, textMain, 2);
        t.setPadding(dp(4), 0, 0, 0);
        bar.addView(t);
        root.addView(bar, new LinearLayout.LayoutParams(-1, dp(56)));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        content.removeAllViews();
        content.addView(root);
    }

    // grouped menu card (tools / settings)
    LinearLayout groupCard() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(card, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(12));
        l.setLayoutParams(lp);
        return l;
    }

    View menuDivider() {
        View v = new View(this);
        v.setBackgroundColor(alpha(divider, 0.7f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        lp.leftMargin = dp(52);
        v.setLayoutParams(lp);
        return v;
    }

    View menuRow(int iconRes, String title, View right, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), 0, dp(16), 0);
        row.setMinimumHeight(dp(56));
        if (iconRes != 0) {
            row.addView(icon(iconRes, 24, textMain));
            View gap = new View(this);
            row.addView(gap, new LinearLayout.LayoutParams(dp(12), 1));
        }
        row.addView(tv(title, 16, textMain, 0), new LinearLayout.LayoutParams(0, -2, 1));
        if (right != null) row.addView(right);
        if (click != null) row.setOnClickListener(click);
        return row;
    }

    View menuRow(int iconRes, String title, View.OnClickListener click) {
        return menuRow(iconRes, title, icon(R.drawable.ic_chevron_right, 20, alpha(textMain, 0.35f)), click);
    }

    // 4dp progress bar; setProgress updates fill fraction 0..1
    FrameLayout progressBar() {
        FrameLayout track = new FrameLayout(this);
        track.setBackground(round(alpha(textMain, 0.18f), 2));
        View fill = new View(this);
        fill.setBackground(round(accent, 2));
        track.addView(fill, new FrameLayout.LayoutParams(0, -1));
        track.setTag(fill);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(4));
        lp.topMargin = dp(8);
        track.setLayoutParams(lp);
        return track;
    }

    void setProgress(FrameLayout bar, float frac, int color) {
        if (bar == null) return;
        final View fill = (View) bar.getTag();
        fill.setBackground(round(color, 2));
        final float f = Math.max(0f, Math.min(1f, frac));
        bar.post(() -> {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) fill.getLayoutParams();
            lp.width = (int) (bar.getWidth() * f);
            fill.setLayoutParams(lp);
        });
    }

    LinearLayout metricRow(String label, TextView value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(3), 0, dp(3));
        row.addView(tv(label, 12, alpha(textMain, 0.62f), 0),
                new LinearLayout.LayoutParams(0, -2, 1));
        value.setGravity(Gravity.END);
        row.addView(value);
        return row;
    }

    TextView metricValue(String s) {
        TextView t = tv(s, 14, textMain, 2);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    // ---------- shell / http helpers ----------
    String sh(String cmd) {
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            p.waitFor();
            return sb.toString().trim();
        } catch (Exception e) {
            return "";
        }
    }

    String http(String method, String url, String body, boolean viaProxy) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(url);
            if (viaProxy) {
                Proxy proxy = new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", 7890));
                c = (HttpURLConnection) u.openConnection(proxy);
            } else {
                c = (HttpURLConnection) u.openConnection();
            }
            c.setRequestMethod(method);
            c.setConnectTimeout(4000);
            c.setReadTimeout(6000);
            c.setRequestProperty("User-Agent", "sxppya-app");
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream os = c.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in == null) return "";
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return "";
        } finally {
            if (c != null) c.disconnect();
        }
    }

    String readConfig() { return sh("cat '" + CONFIG + "'"); }

    boolean writeConfig(String text) {
        String b64 = Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        String out = sh("cp -af '" + CONFIG + "' '" + CONFIG + ".bak-app' 2>/dev/null; "
                + "echo " + b64 + " | base64 -d > '" + CONFIG + "' && echo OK");
        return out.contains("OK");
    }

    String fmtBytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", b / 1048576.0);
        return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
    }

    long jsonLong(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(\\d+)").matcher(json);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }

    void serviceAction(String action) {
        busyAction = action.equals("start") ? "正在启动…"
                : action.equals("stop") ? "正在停止…" : "正在重启…";
        if (!action.equals("stop")) statusError = false;
        ui.post(this::renderStatus);
        io.execute(() -> {
            String out;
            if (action.equals("restart")) {
                sh("sh " + SERVICE + " stop");
                out = sh("sh " + SERVICE + " start");
            } else {
                out = sh("sh " + SERVICE + " " + action);
            }
            toast(out.isEmpty() ? "操作完成" : out);
            ui.postDelayed(() -> {
                busyAction = null;
                refreshHome(true);
            }, 800);
            if (!action.equals("stop")) {
                ui.postDelayed(() -> io.execute(() -> {
                    boolean run = http("GET", API + "/version", null, false).contains("version");
                    if (!run) {
                        statusError = true;
                        ui.post(this::renderStatus);
                    }
                }), 4000);
            }
        });
    }

    void reloadConfig() {
        if (!running) { toast("请先启动服务"); return; }
        busyAction = "正在重载…";
        renderStatus();
        io.execute(() -> {
            http("PUT", API + "/configs?force=true", "{}", false);
            toast("重载已发送");
            ui.postDelayed(() -> {
                busyAction = null;
                refreshHome(true);
            }, 600);
        });
    }

    void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (!prefs.getBoolean("notify", true) || !running) {
            nm.cancel(7);
            return;
        }
        nm.createNotificationChannel(new NotificationChannel(
                "svc", "服务状态", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "svc")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("sxppya 运行中")
                .setContentText("mihomo · " + ("tun".equals(mode) ? "TUN" : "eBPF") + " 模式")
                .setOngoing(true)
                .build();
        try { nm.notify(7, n); } catch (Exception ignored) {}
    }

    // ---------- 首页 ----------
    View homePage() {
        LinearLayout inner = new LinearLayout(this);
        inner.addView(pageTitle("sxppya"));

        // 服务状态卡
        statusCard = new FrameLayout(this);
        statusCard.setClipToOutline(true);
        statusCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(18));
            }
        });
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(-1, dp(132));
        scLp.setMargins(0, 0, 0, dp(12));
        statusCard.setLayoutParams(scLp);
        statusWatermark = new ImageView(this);
        statusWatermark.setAlpha(0.16f);
        FrameLayout.LayoutParams wmLp = new FrameLayout.LayoutParams(dp(126), dp(126));
        wmLp.gravity = Gravity.BOTTOM | Gravity.END;
        wmLp.rightMargin = -dp(28);
        wmLp.bottomMargin = -dp(32);
        statusCard.addView(statusWatermark, wmLp);
        LinearLayout sc = new LinearLayout(this);
        sc.setOrientation(LinearLayout.VERTICAL);
        sc.setGravity(Gravity.CENTER_VERTICAL);
        sc.setPadding(dp(18), dp(10), dp(18), dp(10));
        LinearLayout stateRow = new LinearLayout(this);
        stateRow.setOrientation(LinearLayout.HORIZONTAL);
        stateRow.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        stateRow.addView(statusDot, new LinearLayout.LayoutParams(dp(10), dp(10)));
        View dotGap = new View(this);
        stateRow.addView(dotGap, new LinearLayout.LayoutParams(dp(8), 1));
        statusText = tv("正在获取状态", 22, textMain, 2);
        stateRow.addView(statusText);
        sc.addView(stateRow);
        statusSub = tv("mihomo · eBPF 模式", 15, textMain, 1);
        statusSub.setPadding(0, dp(6), 0, 0);
        sc.addView(statusSub);
        statusSupport = tv(CONFIG, 15, alpha(textMain, 0.62f), 0);
        statusSupport.setSingleLine(true);
        statusSupport.setEllipsize(TextUtils.TruncateAt.END);
        statusSupport.setPadding(0, dp(3), 0, 0);
        sc.addView(statusSupport);
        statusCard.addView(sc, new FrameLayout.LayoutParams(-1, -1));
        inner.addView(statusCard);

        // 操作按钮卡
        actionBox = new LinearLayout(this);
        actionBox.setOrientation(LinearLayout.HORIZONTAL);
        actionBox.setBackground(round(card, 18));
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(-1, dp(52));
        abLp.setMargins(0, 0, 0, dp(12));
        actionBox.setLayoutParams(abLp);
        inner.addView(actionBox);

        // 快捷入口
        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.addView(quickCard("WebUI", "Web 界面", v -> showTab(1)),
                new LinearLayout.LayoutParams(0, dp(64), 1));
        View qGap = new View(this);
        quick.addView(qGap, new LinearLayout.LayoutParams(dp(12), 1));
        quick.addView(quickCard("日志", "查看", v -> showLogPage()),
                new LinearLayout.LayoutParams(0, dp(64), 1));
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(-1, -2);
        qLp.setMargins(0, 0, 0, dp(12));
        quick.setLayoutParams(qLp);
        inner.addView(quick);

        // 延迟卡
        LinearLayout lat = new LinearLayout(this);
        lat.setOrientation(LinearLayout.VERTICAL);
        lat.setBackground(round(card, 18));
        lat.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams latLp = new LinearLayout.LayoutParams(-1, -2);
        latLp.setMargins(0, 0, 0, dp(12));
        lat.setLayoutParams(latLp);
        LinearLayout latHead = new LinearLayout(this);
        latHead.setOrientation(LinearLayout.HORIZONTAL);
        latHead.setGravity(Gravity.CENTER_VERTICAL);
        latHead.addView(tv("延迟", 16, textMain, 2), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView latRefresh = icon(R.drawable.ic_refresh, 20, textMain);
        latRefresh.setPadding(dp(4), dp(4), dp(4), dp(4));
        latRefresh.setLayoutParams(new LinearLayout.LayoutParams(dp(28), dp(28)));
        latRefresh.setOnClickListener(v -> refreshLatency());
        latHead.addView(latRefresh);
        lat.addView(latHead);
        LinearLayout latMetric = new LinearLayout(this);
        latMetric.setOrientation(LinearLayout.VERTICAL);
        latMetric.setPadding(0, dp(6), 0, dp(2));
        latMetric.addView(tv("代理延迟", 11, alpha(textMain, 0.62f), 0));
        latencyText = tv("-", 15, textMain, 2);
        latencyText.setPadding(0, dp(2), 0, 0);
        latMetric.addView(latencyText);
        lat.addView(latMetric);
        inner.addView(lat);

        // 2x2 网格 [IP | 网速] / [订阅 | 资源占用]
        LinearLayout rowA = gridRow();
        LinearLayout ipCard = gridCard("WAN");
        TextView chip = tv("详情", 10, accent, 2);
        chip.setBackground(round(alpha(accent, 0.14f), 8));
        chip.setPadding(dp(9), dp(3), dp(9), dp(3));
        chip.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("WAN")
                .setMessage("公网 IP: " + (ipText == null ? "-" : ipText.getText())
                        + "\n模式: " + ("tun".equals(mode) ? "TUN" : "eBPF")
                        + "\n状态: " + (running ? "运行中" : "已停止"))
                .setPositiveButton("确定", null).show());
        ((LinearLayout) ipCard.getChildAt(0)).addView(chip);
        ipText = metricValue("-");
        ipCard.addView(metricRow("公网 IP", ipText));
        TextView ipFoot = tv("经代理优先获取", 11, alpha(textMain, 0.62f), 0);
        ipFoot.setPadding(0, dp(4), 0, 0);
        ipCard.addView(ipFoot);
        rowA.addView(ipCard, new LinearLayout.LayoutParams(0, -2, 1));
        View gapA = new View(this);
        rowA.addView(gapA, new LinearLayout.LayoutParams(dp(12), 1));
        LinearLayout speedCard = gridCard("网速");
        speedUp = metricValue("-");
        speedDown = metricValue("-");
        speedCard.addView(metricRow("上行", speedUp));
        speedCard.addView(metricRow("下行", speedDown));
        speedFoot = tv("启动后显示数据", 11, alpha(textMain, 0.62f), 0);
        speedFoot.setSingleLine(true);
        speedFoot.setEllipsize(TextUtils.TruncateAt.END);
        speedFoot.setPadding(0, dp(4), 0, 0);
        speedCard.addView(speedFoot);
        rowA.addView(speedCard, new LinearLayout.LayoutParams(0, -2, 1));
        inner.addView(rowA);

        LinearLayout rowB = gridRow();
        LinearLayout subCard = gridCard("订阅");
        subRemain = tv("剩余 --", 12, accent, 2);
        ((LinearLayout) subCard.getChildAt(0)).addView(subRemain);
        subUsed = metricValue("-");
        subTotal = metricValue("-");
        subCard.addView(metricRow("已用", subUsed));
        subCard.addView(metricRow("总量", subTotal));
        subProgress = progressBar();
        subCard.addView(subProgress);
        subFoot = tv("刷新后显示数据", 11, alpha(textMain, 0.62f), 0);
        subFoot.setSingleLine(true);
        subFoot.setEllipsize(TextUtils.TruncateAt.END);
        subFoot.setPadding(0, dp(5), 0, 0);
        subCard.addView(subFoot);
        rowB.addView(subCard, new LinearLayout.LayoutParams(0, -2, 1));
        View gapB = new View(this);
        rowB.addView(gapB, new LinearLayout.LayoutParams(dp(12), 1));
        LinearLayout resCard = gridCard("资源占用");
        resHeadRight = tv("", 11, alpha(textMain, 0.62f), 0);
        ((LinearLayout) resCard.getChildAt(0)).addView(resHeadRight);
        resMem = metricValue("-");
        resCpu = metricValue("-");
        resCard.addView(metricRow("内存", resMem));
        resCard.addView(metricRow("CPU", resCpu));
        cpuProgress = progressBar();
        resCard.addView(cpuProgress);
        rowB.addView(resCard, new LinearLayout.LayoutParams(0, -2, 1));
        inner.addView(rowB);

        renderStatus();
        refreshHome(true);
        return scrollPage(inner);
    }

    LinearLayout quickCard(String title, String sub, View.OnClickListener click) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBackground(round(card, 18));
        l.setPadding(dp(12), dp(8), dp(12), dp(8));
        l.addView(tv(title, 15, textMain, 2));
        TextView s = tv(sub, 12, alpha(textMain, 0.62f), 0);
        s.setPadding(0, dp(2), 0, 0);
        l.addView(s);
        l.setOnClickListener(click);
        return l;
    }

    LinearLayout gridRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(12));
        row.setLayoutParams(lp);
        return row;
    }

    LinearLayout gridCard(String title) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(card, 18));
        l.setPadding(dp(14), dp(10), dp(14), dp(10));
        l.setMinimumHeight(dp(104));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, 0, 0, dp(4));
        head.addView(tv(title, 13, textMain, 1), new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(head);
        return l;
    }

    void renderStatus() {
        if (statusCard == null || currentTab != 0) return;
        int bgColor, accentColor, wmRes;
        String state;
        if (statusError && !running) {
            bgColor = dark ? 0xFF310808 : 0xFFFDE7E9;
            accentColor = 0xFFE5484D;
            wmRes = R.drawable.ic_status_error;
            state = busyAction != null ? busyAction : "启动失败";
        } else if (running) {
            bgColor = dark ? 0xFF1A3825 : 0xFFDFFAE4;
            accentColor = 0xFF36D167;
            wmRes = R.drawable.ic_status_ok;
            state = busyAction != null ? busyAction : "运行中";
        } else {
            bgColor = dark ? 0xFF3B2B13 : 0xFFF4E3BF;
            accentColor = dark ? 0xFFE0A93E : 0xFFB97E10;
            wmRes = R.drawable.ic_status_stop;
            state = busyAction != null ? busyAction : "已停止";
        }
        statusCard.setBackground(round(bgColor, 18));
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(accentColor);
        statusDot.setBackground(dot);
        statusText.setText(state);
        statusWatermark.setImageResource(wmRes);
        statusWatermark.setColorFilter(accentColor);
        statusSub.setText("mihomo" + (coreVersion.isEmpty() ? "" : " " + coreVersion)
                + " · " + ("tun".equals(mode) ? "TUN" : "eBPF") + " 模式");
        renderActions();
    }

    TextView actionButton(String label, int color, View.OnClickListener click) {
        TextView t = tv(label, 15, color, 2);
        t.setGravity(Gravity.CENTER);
        t.setAlpha(busyAction != null ? 0.46f : 1f);
        if (busyAction == null) t.setOnClickListener(click);
        return t;
    }

    void renderActions() {
        if (actionBox == null) return;
        actionBox.removeAllViews();
        if (!running) {
            actionBox.addView(actionButton("启动", accent, v -> serviceAction("start")),
                    new LinearLayout.LayoutParams(0, -1, 1));
        } else {
            actionBox.addView(actionButton("重载", textMain, v -> reloadConfig()),
                    new LinearLayout.LayoutParams(0, -1, 1));
            actionBox.addView(actionDivider());
            actionBox.addView(actionButton("停止", error, v -> serviceAction("stop")),
                    new LinearLayout.LayoutParams(0, -1, 1));
            actionBox.addView(actionDivider());
            actionBox.addView(actionButton("重启", textMain, v -> serviceAction("restart")),
                    new LinearLayout.LayoutParams(0, -1, 1));
        }
    }

    View actionDivider() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setGravity(Gravity.CENTER);
        View v = new View(this);
        v.setBackgroundColor(alpha(textMain, 0.24f));
        wrap.addView(v, new LinearLayout.LayoutParams(Math.max(1, dp(1)), dp(22)));
        return wrap;
    }

    void refreshHome(boolean full) {
        io.execute(() -> {
            String ver = http("GET", API + "/version", null, false);
            boolean run = ver.contains("version");
            String m = sh("sh " + MODE_SCRIPT + " status");
            if (m.equals("tun") || m.equals("ebpf")) mode = m;
            running = run;
            if (run) statusError = false;
            Matcher vm = Pattern.compile("\"version\"\\s*:\\s*\"([^\"]+)\"").matcher(ver);
            coreVersion = vm.find() ? vm.group(1) : "";
            String conn = run ? http("GET", API + "/connections", null, false) : "";
            long down = jsonLong(conn, "downloadTotal");
            long up = jsonLong(conn, "uploadTotal");
            int conns = 0;
            Matcher cm = Pattern.compile("\"id\"\\s*:").matcher(conn);
            while (cm.find()) conns++;
            long now = System.currentTimeMillis();
            String downRate = "-", upRate = "-";
            if (run && lastDown >= 0 && down >= lastDown && now > lastTime) {
                double sec = (now - lastTime) / 1000.0;
                downRate = fmtBytes((long) ((down - lastDown) / sec)) + "/s";
                upRate = fmtBytes((long) ((up - lastUp) / sec)) + "/s";
            }
            if (run && down >= 0) { lastDown = down; lastUp = up; lastTime = now; }
            if (!run) { lastDown = -1; lastUp = -1; }
            String mem = "-", cpu = "-", headRight = "", support = CONFIG;
            float cpuFrac = 0f;
            if (run) {
                String pid = sh("pgrep -f 'sxppya.core -d' | head -n 1").trim();
                headRight = pid.isEmpty() ? "" : "PID " + pid;
                if (!pid.isEmpty()) {
                    String rss = sh("grep VmRSS /proc/" + pid + "/status");
                    Matcher rm = Pattern.compile("(\\d+)\\s*kB").matcher(rss);
                    if (rm.find()) mem = fmtBytes(Long.parseLong(rm.group(1)) * 1024);
                    String stat = sh("cat /proc/" + pid + "/stat");
                    String[] parts = stat.split(" ");
                    if (parts.length > 14) {
                        try {
                            long ticks = Long.parseLong(parts[13]) + Long.parseLong(parts[14]);
                            if (lastCpuTicks >= 0 && now > lastCpuAt) {
                                double pct = (ticks - lastCpuTicks) * 1000.0
                                        / ((now - lastCpuAt) * 100.0) * 100.0;
                                pct = Math.max(0, Math.min(100, pct));
                                cpu = String.format(Locale.US, "%.1f%%", pct);
                                cpuFrac = (float) (pct / 100.0);
                            }
                            lastCpuTicks = ticks;
                            lastCpuAt = now;
                        } catch (Exception ignored) {}
                    }
                    String startSec = sh("stat -c %Y /proc/" + pid).trim();
                    try {
                        long secs = now / 1000 - Long.parseLong(startSec);
                        if (secs >= 0) {
                            support = "已运行 " + (secs / 3600) + " 小时 "
                                    + ((secs % 3600) / 60) + " 分 · 连接 " + conns;
                        }
                    } catch (Exception ignored) {}
                }
                if (support.equals(CONFIG)) support = "连接 " + conns + " · " + CONFIG;
            } else {
                lastCpuTicks = -1;
            }
            final String fDown = downRate, fUp = upRate, fMem = mem, fCpu = cpu;
            final String fHead = headRight, fSupport = support;
            final float fCpuFrac = cpuFrac;
            final long fDownT = down, fUpT = up;
            final int fConns = conns;
            ui.post(() -> {
                if (currentTab != 0 || statusText == null) { updateNotification(); return; }
                renderStatus();
                statusSupport.setText(fSupport);
                speedDown.setText(run ? fDown : "-");
                speedUp.setText(run ? fUp : "-");
                speedFoot.setText(run && fDownT >= 0
                        ? "总流量 ↓" + fmtBytes(fDownT) + " ↑" + fmtBytes(fUpT) + " · 连接 " + fConns
                        : "启动后显示数据");
                resMem.setText(fMem);
                resCpu.setText(fCpu);
                resHeadRight.setText(fHead);
                setProgress(cpuProgress, fCpuFrac, accent);
                updateNotification();
            });
            if (full) {
                refreshLatency();
                if (run) updateSubscription();
                io.execute(() -> {
                    String ip = http("GET", "https://api.ipify.org", null, true);
                    if (ip.isEmpty()) ip = http("GET", "https://api.ipify.org", null, false);
                    final String fIp = ip.isEmpty() ? "暂不可用" : ip;
                    ui.post(() -> { if (currentTab == 0 && ipText != null) ipText.setText(fIp); });
                });
            }
        });
    }

    void updateSubscription() {
        io.execute(() -> {
            String json = http("GET", API + "/providers/proxies", null, false);
            long totalAll = 0, usedAll = 0, expireMin = 0;
            StringBuilder names = new StringBuilder();
            for (String name : new String[]{"BE", "QT"}) {
                int i = json.indexOf("\"" + name + "\"");
                if (i < 0) continue;
                String seg = json.substring(i, Math.min(json.length(), i + 4000));
                long total = jsonLong(seg, "total");
                long upload = jsonLong(seg, "upload");
                long download = jsonLong(seg, "download");
                long expire = jsonLong(seg, "expire");
                if (total > 0) {
                    totalAll += total;
                    usedAll += Math.max(0, upload) + Math.max(0, download);
                    if (expire > 0 && (expireMin == 0 || expire < expireMin)) expireMin = expire;
                    if (names.length() > 0) names.append(" + ");
                    names.append(name);
                }
            }
            final long fTotal = totalAll, fUsed = usedAll, fExpire = expireMin;
            final String fNames = names.toString();
            ui.post(() -> {
                if (currentTab != 0 || subRemain == null) return;
                if (fTotal > 0) {
                    double usedPct = fUsed * 100.0 / fTotal;
                    subRemain.setText(String.format(Locale.US, "剩余 %.0f%%",
                            Math.max(0, 100 - usedPct)));
                    subUsed.setText(fmtBytes(fUsed));
                    subTotal.setText(fmtBytes(fTotal));
                    int color = usedPct >= 95 ? error
                            : usedPct >= 80 ? 0xFFF5A623 : accent;
                    setProgress(subProgress, (float) (usedPct / 100.0), color);
                    String foot = fNames;
                    if (fExpire > 0) {
                        foot += " · 到期 " + new java.text.SimpleDateFormat(
                                "yyyy-MM-dd", Locale.US).format(new java.util.Date(fExpire * 1000));
                    }
                    subFoot.setText(foot);
                } else {
                    subRemain.setText("剩余 --");
                    subUsed.setText("-");
                    subTotal.setText("-");
                    setProgress(subProgress, 0f, accent);
                    subFoot.setText(json.isEmpty() ? "订阅数据读取失败" : "未找到 BE/QT 流量信息");
                }
            });
        });
    }

    void refreshLatency() {
        io.execute(() -> {
            long t0 = System.currentTimeMillis();
            String r = http("GET", "https://www.gstatic.com/generate_204", null, true);
            long ms = System.currentTimeMillis() - t0;
            final String s = (r != null && ms < 8000) ? ms + " ms" : "超时";
            ui.post(() -> { if (currentTab == 0 && latencyText != null) latencyText.setText(s); });
        });
    }

    // ---------- 面板 ----------
    View panelPage() {
        WebView wv = new WebView(this);
        wv.setBackgroundColor(bg);
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        wv.setWebViewClient(new WebViewClient());
        wv.loadUrl(WEBUI);
        return wv;
    }

    // ---------- 工具 ----------
    View toolsPage() {
        LinearLayout inner = new LinearLayout(this);
        inner.addView(pageTitle("工具"));

        LinearLayout g1 = groupCard();
        g1.addView(menuRow(R.drawable.ic_tool_speed, "网络测试", v -> showNetTestPage()));
        inner.addView(g1);

        LinearLayout g2 = groupCard();
        g2.addView(menuRow(R.drawable.ic_tool_log, "日志查看", v -> showLogPage()));
        inner.addView(g2);

        LinearLayout g3 = groupCard();
        g3.addView(menuRow(R.drawable.ic_tool_apps, "应用管理", v -> showAppManagePage()));
        inner.addView(g3);

        LinearLayout g4 = groupCard();
        g4.addView(menuRow(R.drawable.ic_tool_shared, "共享网络", v -> showSharedPage()));
        g4.addView(menuDivider());
        g4.addView(menuRow(R.drawable.ic_tool_bypass, "绕过规则", v -> showBypassPage()));
        inner.addView(g4);

        LinearLayout g5 = groupCard();
        g5.addView(menuRow(R.drawable.ic_tool_subscription, "订阅管理", v -> showSubscriptionPage()));
        g5.addView(menuDivider());
        g5.addView(menuRow(R.drawable.ic_tool_cnip, "CNIP 设置", v -> showCnipPage()));
        inner.addView(g5);

        LinearLayout g6 = groupCard();
        g6.addView(menuRow(R.drawable.ic_tool_webui, "更新 WebUI", v -> confirmUpdateWebUi()));
        g6.addView(menuDivider());
        g6.addView(menuRow(R.drawable.ic_tool_core, "更新核心", v -> confirmUpdateCore()));
        g6.addView(menuDivider());
        g6.addView(menuRow(R.drawable.ic_tool_install, "从文件安装核心", v -> pickCoreFile()));
        inner.addView(g6);

        return scrollPage(inner);
    }

    LinearLayout subInner() {
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        return inner;
    }

    void showSubscriptionPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        box.addView(tv("订阅链接保存在模块配置中，保存后重启核心生效。", 13, textSub, false));
        EditText be = new EditText(this);
        be.setHint("BE 订阅链接");
        EditText qt = new EditText(this);
        qt.setHint("QT 订阅链接");
        be.setTextSize(13); qt.setTextSize(13);
        styleInput(be);
        styleInput(qt);
        box.addView(be);
        box.addView(qt);
        LinearLayout row = new LinearLayout(this);
        Button save = btn("保存", true);
        Button update = btn("立即更新订阅", false);
        row.addView(save); row.addView(update);
        box.addView(row);
        inner.addView(box);
        showSubPage("订阅管理", scrollPage(inner));
        io.execute(() -> {
            String cfg = readConfig();
            String beUrl = extractProviderUrl(cfg, "BE");
            String qtUrl = extractProviderUrl(cfg, "QT");
            ui.post(() -> { be.setText(beUrl); qt.setText(qtUrl); });
        });
        save.setOnClickListener(v -> io.execute(() -> {
            String cfg = readConfig();
            cfg = replaceProviderUrl(cfg, "BE", be.getText().toString().trim());
            cfg = replaceProviderUrl(cfg, "QT", qt.getText().toString().trim());
            toast(writeConfig(cfg) ? "已保存，重启核心生效" : "保存失败");
        }));
        update.setOnClickListener(v -> io.execute(() -> {
            http("PUT", API + "/providers/proxies/BE", null, false);
            http("PUT", API + "/providers/proxies/QT", null, false);
            toast(running ? "订阅更新已发送" : "请先启动服务");
        }));
    }

    String extractProviderUrl(String cfg, String name) {
        Matcher m = Pattern.compile("(?m)^\\s*" + name + ":.*url:\\s*'([^']*)'").matcher(cfg);
        if (m.find()) return m.group(1);
        m = Pattern.compile("(?m)^\\s*" + name + ":.*url:\\s*\"([^\"]*)\"").matcher(cfg);
        return m.find() ? m.group(1) : "";
    }

    String replaceProviderUrl(String cfg, String name, String url) {
        Pattern p = Pattern.compile("(?m)^(\\s*" + name + ":.*url:\\s*)'[^']*'");
        Matcher m = p.matcher(cfg);
        if (m.find()) return m.replaceFirst("$1'" + Matcher.quoteReplacement(url) + "'");
        p = Pattern.compile("(?m)^(\\s*" + name + ":.*url:\\s*)\"[^\"]*\"");
        m = p.matcher(cfg);
        if (m.find()) return m.replaceFirst("$1\"" + Matcher.quoteReplacement(url) + "\"");
        return cfg;
    }

    void showAppManagePage() {
        LinearLayout inner = subInner();
        TextView hint = tv("点按应用切换放行：被放行的应用不进代理（exclude-package）。保存后重启核心生效。",
                13, textSub, false);
        hint.setPadding(dp(4), dp(8), dp(4), dp(8));
        inner.addView(hint);
        EditText search = new EditText(this);
        search.setHint("搜索应用 / 包名");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(0, dp(4), 0, dp(12));
        search.setLayoutParams(slp);
        styleInput(search);
        search.setLayoutParams(slp);
        inner.addView(search);
        LinearLayout box = cardBox();
        inner.addView(box);
        showSubPage("应用管理", scrollPage(inner));
        io.execute(() -> {
            String cfg = readConfig();
            List<ApplicationInfo> apps = getPackageManager().getInstalledApplications(0);
            List<String[]> rows = new ArrayList<>();
            for (ApplicationInfo a : apps) {
                if ((a.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        && getPackageManager().getLaunchIntentForPackage(a.packageName) == null) continue;
                String label = String.valueOf(getPackageManager().getApplicationLabel(a));
                rows.add(new String[]{label, a.packageName,
                        cfg.contains("- " + a.packageName) ? "1" : "0"});
            }
            rows.sort((x, y) -> x[0].compareToIgnoreCase(y[0]));
            ui.post(() -> renderAppRows(box, rows, ""));
            search.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                    renderAppRows(box, rows, s.toString().toLowerCase(Locale.US));
                }
                public void afterTextChanged(android.text.Editable s) {}
            });
        });
    }

    void renderAppRows(LinearLayout box, List<String[]> rows, String filter) {
        box.removeAllViews();
        int shown = 0;
        for (String[] r : rows) {
            if (!filter.isEmpty() && !r[0].toLowerCase(Locale.US).contains(filter)
                    && !r[1].toLowerCase(Locale.US).contains(filter)) continue;
            if (++shown > 200) break;
            boolean excluded = r[2].equals("1");
            View item = rowItem(r[0], r[1] + (excluded ? "  ·  已放行" : ""), v -> {
                io.execute(() -> {
                    String cfg = readConfig();
                    if (cfg.contains("- " + r[1])) {
                        cfg = cfg.replaceAll("(?m)^\\s*- " + Pattern.quote(r[1]) + "\\s*\\n", "");
                        r[2] = "0";
                    } else if (cfg.contains("exclude-package:")) {
                        cfg = cfg.replaceFirst("exclude-package:\\n",
                                "exclude-package:\n        - " + r[1] + "\n");
                        r[2] = "1";
                    } else {
                        cfg = cfg.replaceFirst("(?m)^(    local:\\n)",
                                "$1      exclude-package:\n        - " + r[1] + "\n");
                        r[2] = "1";
                    }
                    boolean ok = writeConfig(cfg);
                    toast(ok ? (r[2].equals("1") ? "已放行，重启核心生效" : "已取消放行，重启核心生效")
                            : "保存失败");
                    ui.post(() -> renderAppRows(box, rows, filter));
                });
            });
            box.addView(item);
            box.addView(dividerLine());
        }
        if (shown == 0) box.addView(tv("没有匹配的应用", 14, textSub, false));
    }

    void confirmUpdateCore() {
        new AlertDialog.Builder(this)
                .setTitle("更新核心")
                .setMessage("从 liuran001/mihomo 下载最新 alpha-smart eBPF 内核（android-arm64），替换模块核心并重启。")
                .setPositiveButton("更新", (d, w) -> io.execute(() -> {
                    toast("正在下载核心…");
                    String out = sh("cd /data/local/tmp && "
                            + "curl -fL -o core.gz https://github.com/liuran001/mihomo/releases/download/Prerelease-Alpha/mihomo-android-arm64-v8-alpha-smart-574c6db-ebpf.gz && "
                            + "gzip -dc core.gz > " + MODULE_DIR + "/Proxy/sxppya.core.new && "
                            + "chmod 755 " + MODULE_DIR + "/Proxy/sxppya.core.new && "
                            + "mv " + MODULE_DIR + "/Proxy/sxppya.core.new " + MODULE_DIR + "/Proxy/sxppya.core && echo OK");
                    if (out.contains("OK")) {
                        sh("sh " + SERVICE + " stop; sh " + SERVICE + " start");
                        toast("核心已更新并重启");
                    } else {
                        toast("更新失败，请检查网络/root");
                    }
                }))
                .setNegativeButton("取消", null)
                .show();
    }

    void confirmUpdateWebUi() {
        new AlertDialog.Builder(this)
                .setTitle("更新 WebUI")
                .setMessage("删除现有 dashboard，重启核心后按配置重新下载。")
                .setPositiveButton("更新", (d, w) -> io.execute(() -> {
                    sh("rm -rf " + MODULE_DIR + "/Proxy/dashboard/*; "
                            + "sh " + SERVICE + " stop; sh " + SERVICE + " start");
                    toast("已触发 WebUI 重新下载");
                }))
                .setNegativeButton("取消", null)
                .show();
    }

    void showLogPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        TextView log = tv("读取中…", 12, textMain, false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        box.addView(log);
        inner.addView(box);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, 0, 0, 0);
        Button refresh = btn("刷新", true);
        Button clear = btn("清空日志", false);
        row.addView(refresh); row.addView(clear);
        inner.addView(row);
        showSubPage("日志查看", scrollPage(inner));
        Runnable load = () -> io.execute(() -> {
            String out = sh("tail -n 300 '" + LOG_FILE + "'");
            ui.post(() -> log.setText(out.isEmpty() ? "暂无日志" : out));
        });
        refresh.setOnClickListener(v -> load.run());
        clear.setOnClickListener(v -> io.execute(() -> {
            sh(": > '" + LOG_FILE + "'");
            load.run();
        }));
        load.run();
    }

    void showNetTestPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        TextView out = tv("点按开始测试", 14, textMain, false);
        out.setTypeface(Typeface.MONOSPACE);
        box.addView(out);
        inner.addView(box);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, 0, 0, 0);
        Button start = btn("开始测试", true);
        row.addView(start);
        inner.addView(row);
        showSubPage("网络测试", scrollPage(inner));
        start.setOnClickListener(v -> {
            out.setText("测试中…");
            io.execute(() -> {
                StringBuilder sb = new StringBuilder();
                long t0 = System.currentTimeMillis();
                http("GET", "https://www.gstatic.com/generate_204", null, true);
                sb.append("代理延迟: ").append(System.currentTimeMillis() - t0).append(" ms\n");
                t0 = System.currentTimeMillis();
                http("GET", "https://www.gstatic.com/generate_204", null, false);
                sb.append("直连延迟: ").append(System.currentTimeMillis() - t0).append(" ms\n");
                String ip = http("GET", "https://api.ipify.org", null, true);
                sb.append("出口 IP: ").append(ip.isEmpty() ? "获取失败" : ip).append('\n');
                String ping = sh("ping -c 3 -W 2 223.5.5.5 | tail -n 2");
                sb.append("Ping 223.5.5.5:\n").append(ping);
                ui.post(() -> out.setText(sb.toString()));
            });
        });
    }

    void showCnipPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        box.addView(tv("绕过 CNIP：国内 IP 流量不进核心、直接直连（eBPF bypass-rule-set）。", 14, textSub, false));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(tv("启用绕过", 16, textMain, false), new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this);
        styleSwitch(sw);
        row.addView(sw);
        box.addView(row);
        inner.addView(box);
        showSubPage("CNIP 设置", scrollPage(inner));
        io.execute(() -> {
            String cfg = readConfig();
            boolean on = cfg.contains("bypass-rule-set: [cnip]");
            ui.post(() -> sw.setChecked(on));
        });
        sw.setOnCheckedChangeListener((b, checked) -> io.execute(() -> {
            String cfg = readConfig();
            cfg = checked
                    ? cfg.replaceFirst("bypass-rule-set: \\[\\]", "bypass-rule-set: [cnip]")
                    : cfg.replaceFirst("bypass-rule-set: \\[cnip\\]", "bypass-rule-set: []");
            toast(writeConfig(cfg) ? "已保存，重启核心生效" : "保存失败");
        }));
    }

    void showBypassPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        TextView body = tv("读取中…", 14, textMain, false);
        box.addView(body);
        inner.addView(box);
        showSubPage("绕过规则", scrollPage(inner));
        io.execute(() -> {
            String cfg = readConfig();
            StringBuilder sb = new StringBuilder();
            sb.append("eBPF bypass: ").append(cfg.contains("bypass-rule-set: [cnip]") ? "cnip" : "无").append("\n\n");
            sb.append("直连规则:\n");
            for (String line : cfg.split("\n")) {
                String s = line.trim();
                if (s.startsWith("- ") && (s.contains("DIRECT") || s.contains("🌎 直连"))) {
                    sb.append(s.substring(2)).append('\n');
                }
            }
            ui.post(() -> body.setText(sb.toString()));
        });
    }

    void showSharedPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        box.addView(tv("共享网络：热点设备流量经 eBPF shared 捕获走代理。", 14, textSub, false));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(tv("启用热点捕获", 16, textMain, false), new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this);
        styleSwitch(sw);
        row.addView(sw);
        box.addView(row);
        EditText iface = new EditText(this);
        iface.setHint("热点接口，如 wlan2");
        styleInput(iface);
        box.addView(iface);
        LinearLayout btnRow = new LinearLayout(this);
        Button save = btn("保存", true);
        btnRow.addView(save);
        box.addView(btnRow);
        inner.addView(box);
        showSubPage("共享网络", scrollPage(inner));
        io.execute(() -> {
            String cfg = readConfig();
            Matcher m = Pattern.compile("(?s)shared:\\s*\\n\\s*enable:\\s*(\\w+).*?interface:\\s*\\[([^\\]]*)\\]")
                    .matcher(cfg);
            ui.post(() -> {
                if (m.find()) {
                    sw.setChecked(m.group(1).equals("true"));
                    iface.setText(m.group(2).trim());
                }
            });
        });
        save.setOnClickListener(v -> io.execute(() -> {
            String cfg = readConfig();
            cfg = cfg.replaceFirst("(?s)(shared:\\s*\\n\\s*enable:\\s*)\\w+",
                    "$1" + sw.isChecked());
            cfg = cfg.replaceFirst("(?s)(shared:.*?interface:\\s*)\\[[^\\]]*\\]",
                    "$1[" + Matcher.quoteReplacement(iface.getText().toString().trim()) + "]");
            toast(writeConfig(cfg) ? "已保存，重启核心生效" : "保存失败");
        }));
    }

    static final int REQ_CORE = 41;
    static final int REQ_RESTORE = 42;

    void pickCoreFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        startActivityForResult(i, REQ_CORE);
    }

    @Override protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_CORE) {
            io.execute(() -> {
                try {
                    File tmp = new File(getCacheDir(), "core-import");
                    try (InputStream in = getContentResolver().openInputStream(uri);
                         FileOutputStream fos = new FileOutputStream(tmp)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while (in != null && (n = in.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                    String magic = sh("head -c 4 " + tmp.getAbsolutePath() + " | od -An -tx1");
                    if (!magic.contains("7f 45 4c 46")) {
                        toast("不是 ELF 核心文件");
                        return;
                    }
                    String out = sh("cp " + tmp.getAbsolutePath() + " " + MODULE_DIR + "/Proxy/sxppya.core.new && "
                            + "chmod 755 " + MODULE_DIR + "/Proxy/sxppya.core.new && "
                            + "mv " + MODULE_DIR + "/Proxy/sxppya.core.new " + MODULE_DIR + "/Proxy/sxppya.core && echo OK");
                    if (out.contains("OK")) {
                        sh("sh " + SERVICE + " stop; sh " + SERVICE + " start");
                        toast("核心已安装并重启");
                    } else toast("安装失败");
                } catch (Exception e) {
                    toast("导入失败: " + e.getMessage());
                }
            });
        } else if (req == REQ_RESTORE) {
            io.execute(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader r = new BufferedReader(
                            new InputStreamReader(in, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line).append('\n');
                    }
                    toast(writeConfig(sb.toString()) ? "配置已恢复，重启核心生效" : "恢复失败");
                } catch (Exception e) {
                    toast("恢复失败: " + e.getMessage());
                }
            });
        }
    }

    // ---------- 设置 ----------
    View settingsPage() {
        LinearLayout inner = new LinearLayout(this);
        inner.addView(pageTitle("设置"));

        LinearLayout g1 = groupCard();
        g1.addView(menuRow(R.drawable.ic_set_basic, "基础代理配置", v -> showBasicProxyPage()));
        inner.addView(g1);

        LinearLayout g2 = groupCard();
        g2.addView(menuRow(R.drawable.ic_set_theme, "主题设置", v -> showThemePage()));
        g2.addView(menuDivider());
        g2.addView(menuRow(R.drawable.ic_set_backup, "备份与恢复", v -> showBackupPage()));
        inner.addView(g2);

        LinearLayout g3 = groupCard();
        Switch nsw = new Switch(this);
        styleSwitch(nsw);
        nsw.setChecked(prefs.getBoolean("notify", true));
        nsw.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean("notify", checked).apply();
            if (checked && android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0) {
                requestPermissions(
                        new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
            updateNotification();
        });
        g3.addView(menuRow(R.drawable.ic_set_notify, "通知", nsw, null));
        inner.addView(g3);

        LinearLayout g4 = groupCard();
        g4.addView(menuRow(R.drawable.ic_set_about, "关于", v -> showAboutPage()));
        inner.addView(g4);

        return scrollPage(inner);
    }

    View dropdownRow(String title, TextView value, View.OnClickListener click) {
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        value.setTextColor(textSub);
        value.setTextSize(15);
        right.addView(value);
        ImageView unfold = icon(R.drawable.ic_unfold_more, 18, alpha(textMain, 0.4f));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(dp(18), dp(18));
        ulp.leftMargin = dp(4);
        right.addView(unfold, ulp);
        return menuRow(0, title, right, click);
    }

    void showBasicProxyPage() {
        LinearLayout inner = subInner();

        LinearLayout g1 = groupCard();
        TextView coreValue = tv("Mihomo", 15, textSub, 0);
        g1.addView(dropdownRow("核心选择", coreValue, v -> {
            PopupMenu menu = new PopupMenu(this, v);
            menu.getMenu().add(0, 1, 0, "Mihomo");
            menu.setOnMenuItemClickListener(item -> {
                toast("仅支持 mihomo 内核");
                return true;
            });
            menu.show();
        }));
        inner.addView(g1);

        LinearLayout g2 = groupCard();
        TextView modeValue = tv("tun".equals(mode) ? "TUN" : "eBPF", 15, textSub, 0);
        g2.addView(dropdownRow("运行模式", modeValue, v -> {
            PopupMenu menu = new PopupMenu(this, v);
            menu.getMenu().add(0, 1, 0, "eBPF");
            menu.getMenu().add(0, 2, 1, "TUN");
            menu.setOnMenuItemClickListener(item -> {
                String target = item.getItemId() == 2 ? "tun" : "ebpf";
                if (target.equals(mode)) return true;
                io.execute(() -> {
                    String out = sh("sh " + MODE_SCRIPT + " " + target);
                    if (out.equals(target)) {
                        mode = target;
                        if (running) sh("sh " + SERVICE + " stop; sh " + SERVICE + " start");
                        toast("已切换到 " + target.toUpperCase(Locale.US) + " 模式");
                        ui.post(() -> modeValue.setText("tun".equals(mode) ? "TUN" : "eBPF"));
                    } else {
                        toast("切换失败: " + out);
                    }
                    ui.postDelayed(() -> refreshHome(true), 800);
                });
                return true;
            });
            menu.show();
        }));
        inner.addView(g2);

        TextView hint = tv("切换运行模式后自动重启核心。eBPF 与 TUN 不能同时捕获。",
                13, textSub, 0);
        hint.setPadding(dp(4), 0, dp(4), dp(12));
        inner.addView(hint);

        LinearLayout cfgBox = cardBox();
        cfgBox.addView(tv("当前配置", 16, textMain, 2));
        TextView cfgBody = tv(CONFIG + "\n面板 " + WEBUI, 13, textSub, 0);
        cfgBody.setPadding(0, dp(6), 0, 0);
        cfgBox.addView(cfgBody);
        inner.addView(cfgBox);
        showSubPage("基础代理配置", scrollPage(inner));

        io.execute(() -> {
            String m = sh("sh " + MODE_SCRIPT + " status");
            if (m.equals("tun") || m.equals("ebpf")) mode = m;
            ui.post(() -> modeValue.setText("tun".equals(mode) ? "TUN" : "eBPF"));
        });
    }

    void showThemePage() {
        LinearLayout inner = subInner();
        LinearLayout g = groupCard();
        String[] names = {"跟随系统", "浅色", "深色"};
        RadioGroup rg = new RadioGroup(this);
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(names[i]);
            rb.setTextSize(16);
            rb.setTextColor(textMain);
            rb.setButtonTintList(ColorStateList.valueOf(accent));
            rb.setPadding(dp(16), dp(14), dp(16), dp(14));
            rb.setId(i + 100);
            if (prefs.getInt("theme", 0) == i) rb.setChecked(true);
            rg.addView(rb, new LinearLayout.LayoutParams(-1, -2));
            if (i < 2) rg.addView(menuDivider());
        }
        rg.setOnCheckedChangeListener((group, id) -> {
            prefs.edit().putInt("theme", id - 100).apply();
            recreate();
        });
        g.addView(rg);
        inner.addView(g);
        showSubPage("主题设置", scrollPage(inner));
    }

    void showBackupPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        box.addView(tv("备份模块配置到 Download，或从文件恢复。恢复会覆盖当前配置（自动另存 .bak-app）。",
                14, textSub, 0));
        LinearLayout row = new LinearLayout(this);
        Button backup = btn("备份", true);
        Button restore = btn("恢复", false);
        row.addView(backup); row.addView(restore);
        box.addView(row);
        inner.addView(box);
        showSubPage("备份与恢复", scrollPage(inner));
        backup.setOnClickListener(v -> io.execute(() -> {
            String out = sh("cp '" + CONFIG + "' /sdcard/Download/sxppya-config-backup.yaml && echo OK");
            toast(out.contains("OK") ? "已备份到 Download/sxppya-config-backup.yaml" : "备份失败");
        }));
        restore.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("*/*");
            startActivityForResult(i, REQ_RESTORE);
        });
    }

    void showAboutPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        box.addView(tv("sxppya", 20, textMain, 2));
        TextView body = tv("版本 1.0\neBPF 模块控制 App\n核心: mihomo (liuran001)\n模块目录: " + MODULE_DIR
                + "\n配置: " + CONFIG, 14, textSub, 0);
        body.setPadding(0, dp(8), 0, dp(8));
        box.addView(body);
        box.addView(rowItem("GitHub 项目", "sxppya/Clash-MIX", v -> {
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/sxppya/Clash-MIX"));
            startActivity(i);
        }));
        inner.addView(box);
        showSubPage("关于", scrollPage(inner));
    }
}
