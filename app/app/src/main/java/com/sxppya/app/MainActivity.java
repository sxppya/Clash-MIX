package com.sxppya.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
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
    static final String MODULE_DIR = "/data/adb/modules/Clash";
    static final String SERVICE = MODULE_DIR + "/Scripts/Clash.Service";
    static final String MODE_SCRIPT = MODULE_DIR + "/Scripts/Clash.Mode";
    static final String CONFIG = "/sdcard/Android/sxppya/Clash配置.yaml";
    static final String LOG_FILE = "/sdcard/Android/sxppya/内核日志.txt";
    static final String API = "http://127.0.0.1:9090";
    static final String WEBUI = "http://127.0.0.1:9090/ui";

    final ExecutorService io = Executors.newCachedThreadPool();
    final Handler ui = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;

    FrameLayout content;
    LinearLayout navBar;
    TextView[] navItems = new TextView[4];
    String[] navNames = {"首页", "面板", "工具", "设置"};
    int currentTab = 0;
    boolean dark;
    int bg, card, textMain, textSub, accent, divider;

    // home state
    TextView statusText, statusSub, speedDown, speedUp, totalTraffic, connCount;
    TextView resText, latencyText, ipText, subText;
    boolean running = false;
    String mode = "ebpf";
    long lastUp = -1, lastDown = -1, lastTime = 0;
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
        bg = dark ? 0xFF121418 : 0xFFF5F6F8;
        card = dark ? 0xFF1E2126 : 0xFFFFFFFF;
        textMain = dark ? 0xFFF2F3F5 : 0xFF1A1C1E;
        textSub = dark ? 0xFF9AA0A6 : 0xFF6B7280;
        accent = 0xFF0E9594;
        divider = dark ? 0xFF2A2E35 : 0xFFE8EAED;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(card);
        navBar.setPadding(dp(8), dp(6), dp(8), dp(10));
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(navNames[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(14);
            t.setPadding(0, dp(8), 0, dp(8));
            t.setOnClickListener(v -> showTab(idx));
            navItems[i] = t;
            navBar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(navBar, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        showTab(0);
        ui.postDelayed(poller, 500);
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override protected void onDestroy() {
        ui.removeCallbacks(poller);
        io.shutdownNow();
        super.onDestroy();
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    TextView tv(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    LinearLayout cardBox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(card, 20));
        l.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(16), dp(8), dp(16), dp(8));
        l.setLayoutParams(lp);
        return l;
    }

    Button btn(String s, boolean primary) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.WHITE : accent);
        b.setBackground(round(primary ? accent : (dark ? 0xFF26302F : 0xFFE6F4F3), 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    View rowItem(String title, String sub, View.OnClickListener click) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(4), dp(12), dp(4), dp(12));
        l.addView(tv(title, 16, textMain, false));
        if (sub != null && !sub.isEmpty()) {
            TextView s = tv(sub, 13, textSub, false);
            s.setPadding(0, dp(3), 0, 0);
            l.addView(s);
        }
        if (click != null) l.setOnClickListener(click);
        return l;
    }

    View dividerLine() {
        View v = new View(this);
        v.setBackgroundColor(divider);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2)));
        return v;
    }

    ScrollView scrollPage(LinearLayout inner) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(bg);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(0, dp(8), 0, dp(16));
        sv.addView(inner);
        return sv;
    }

    TextView pageTitle(String s) {
        TextView t = tv(s, 24, textMain, true);
        t.setPadding(dp(20), dp(14), dp(20), dp(6));
        return t;
    }

    void toast(String s) { ui.post(() -> Toast.makeText(this, s, Toast.LENGTH_SHORT).show()); }

    void showTab(int idx) {
        currentTab = idx;
        for (int i = 0; i < 4; i++) {
            navItems[i].setTextColor(i == idx ? accent : textSub);
            navItems[i].setTypeface(i == idx ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            navItems[i].setBackground(i == idx ? round(dark ? 0xFF26302F : 0xFFE6F4F3, 16) : null);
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
        bar.setPadding(dp(8), dp(10), dp(16), dp(6));
        TextView back = tv("‹ 返回", 16, accent, false);
        back.setPadding(dp(8), dp(6), dp(12), dp(6));
        back.setOnClickListener(v -> showTab(currentTab));
        bar.addView(back);
        bar.addView(tv(title, 20, textMain, true));
        root.addView(bar);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        content.removeAllViews();
        content.addView(root);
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
        toast(action.equals("start") ? "正在启动…" : action.equals("stop") ? "正在停止…" : "正在重启…");
        io.execute(() -> {
            String out;
            if (action.equals("restart")) {
                sh("sh " + SERVICE + " stop");
                out = sh("sh " + SERVICE + " start");
            } else {
                out = sh("sh " + SERVICE + " " + action);
            }
            toast(out.isEmpty() ? "操作完成" : out);
            ui.postDelayed(() -> refreshHome(true), 800);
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

        LinearLayout status = cardBox();
        statusText = tv("正在获取状态", 22, textMain, true);
        statusSub = tv("mihomo · eBPF", 14, textSub, false);
        statusSub.setPadding(0, dp(4), 0, dp(10));
        status.addView(statusText);
        status.addView(statusSub);
        LinearLayout row1 = new LinearLayout(this);
        Button bStart = btn("启动", true);
        Button bStop = btn("停止", false);
        bStart.setOnClickListener(v -> serviceAction("start"));
        bStop.setOnClickListener(v -> serviceAction("stop"));
        row1.addView(bStart); row1.addView(bStop);
        LinearLayout row2 = new LinearLayout(this);
        Button bRestart = btn("重启", false);
        Button bReload = btn("重载", false);
        bRestart.setOnClickListener(v -> serviceAction("restart"));
        bReload.setOnClickListener(v -> io.execute(() -> {
            String r = http("PUT", API + "/configs?force=true", "{}", false);
            toast(running ? "重载已发送" : "请先启动服务");
            ui.postDelayed(() -> refreshHome(true), 600);
        }));
        row2.addView(bRestart); row2.addView(bReload);
        status.addView(row1);
        status.addView(row2);
        inner.addView(status);

        LinearLayout speed = cardBox();
        speed.addView(tv("网速", 16, textMain, true));
        speedDown = tv("下行  -", 15, textMain, false);
        speedUp = tv("上行  -", 15, textMain, false);
        totalTraffic = tv("总流量  -", 14, textSub, false);
        connCount = tv("连接  -", 14, textSub, false);
        for (TextView t : new TextView[]{speedDown, speedUp, totalTraffic, connCount}) {
            t.setPadding(0, dp(6), 0, 0);
            speed.addView(t);
        }
        inner.addView(speed);

        LinearLayout res = cardBox();
        res.addView(tv("资源占用", 16, textMain, true));
        resText = tv("服务未运行", 14, textSub, false);
        resText.setPadding(0, dp(6), 0, 0);
        res.addView(resText);
        inner.addView(res);

        LinearLayout lat = cardBox();
        LinearLayout latRow = new LinearLayout(this);
        latRow.setGravity(Gravity.CENTER_VERTICAL);
        latRow.addView(tv("延迟", 16, textMain, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        TextView latRefresh = tv("刷新延迟", 14, accent, false);
        latRefresh.setOnClickListener(v -> refreshLatency());
        latRow.addView(latRefresh);
        lat.addView(latRow);
        latencyText = tv("-", 15, textMain, false);
        latencyText.setPadding(0, dp(6), 0, 0);
        lat.addView(latencyText);
        inner.addView(lat);

        LinearLayout ip = cardBox();
        ip.addView(tv("公网 IP", 16, textMain, true));
        ipText = tv("-", 15, textMain, false);
        ipText.setPadding(0, dp(6), 0, 0);
        ip.addView(ipText);
        inner.addView(ip);

        LinearLayout sub = cardBox();
        sub.addView(tv("订阅", 16, textMain, true));
        subText = tv("刷新后显示数据", 14, textSub, false);
        subText.setPadding(0, dp(6), 0, 0);
        sub.addView(subText);
        inner.addView(sub);

        LinearLayout quick = cardBox();
        quick.addView(tv("快捷入口", 16, textMain, true));
        quick.addView(rowItem("日志", "查看内核日志", v -> showLogPage()));
        quick.addView(dividerLine());
        quick.addView(rowItem("WebUI", "Web 界面", v -> showTab(1)));
        inner.addView(quick);

        refreshHome(true);
        return scrollPage(inner);
    }

    void refreshHome(boolean full) {
        io.execute(() -> {
            String ver = http("GET", API + "/version", null, false);
            boolean run = ver.contains("version");
            String m = sh("sh " + MODE_SCRIPT + " status");
            if (m.equals("tun") || m.equals("ebpf")) mode = m;
            running = run;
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
            String resInfo = "服务未运行";
            if (run) {
                String pid = sh("pgrep -f 'Clash.Core -d' | head -n 1");
                String rss = pid.isEmpty() ? "" : sh("grep VmRSS /proc/" + pid + "/status");
                String verName = "";
                Matcher vm = Pattern.compile("\"version\"\\s*:\\s*\"([^\"]+)\"").matcher(ver);
                if (vm.find()) verName = vm.group(1);
                resInfo = "核心 mihomo " + verName + "\nPID " + pid
                        + (rss.isEmpty() ? "" : " · 内存 " + rss.replace("VmRSS:", "").trim());
            }
            String subInfo = null;
            if (full && run) subInfo = subscriptionInfo();
            final String fDown = downRate, fUp = upRate, fRes = resInfo, fSub = subInfo;
            final long fDownT = down, fUpT = up;
            final int fConns = conns;
            ui.post(() -> {
                if (statusText == null) return;
                statusText.setText(run ? "运行中" : "已停止");
                statusText.setTextColor(run ? accent : textMain);
                statusSub.setText("mihomo · " + ("tun".equals(mode) ? "TUN" : "eBPF") + " 模式");
                speedDown.setText("下行  " + fDown);
                speedUp.setText("上行  " + fUp);
                totalTraffic.setText(run && fDownT >= 0
                        ? "总流量  ↓ " + fmtBytes(fDownT) + "  ↑ " + fmtBytes(fUpT) : "总流量  -");
                connCount.setText(run ? "连接  " + fConns : "连接  -");
                resText.setText(fRes);
                if (fSub != null) subText.setText(fSub);
                updateNotification();
            });
            if (full) {
                refreshLatency();
                io.execute(() -> {
                    String ip = http("GET", "https://api.ipify.org", null, true);
                    if (ip.isEmpty()) ip = http("GET", "https://api.ipify.org", null, false);
                    final String fIp = ip.isEmpty() ? "暂不可用" : ip;
                    ui.post(() -> { if (ipText != null) ipText.setText(fIp); });
                });
            }
        });
    }

    String subscriptionInfo() {
        String json = http("GET", API + "/providers/proxies", null, false);
        if (json.isEmpty()) return "订阅数据读取失败";
        StringBuilder sb = new StringBuilder();
        for (String name : new String[]{"BE", "QT"}) {
            int i = json.indexOf("\"" + name + "\"");
            if (i < 0) continue;
            String seg = json.substring(i, Math.min(json.length(), i + 4000));
            long total = jsonLong(seg, "total");
            long upload = jsonLong(seg, "upload");
            long download = jsonLong(seg, "download");
            long expire = jsonLong(seg, "expire");
            if (sb.length() > 0) sb.append('\n');
            if (total > 0) {
                long used = Math.max(0, upload) + Math.max(0, download);
                sb.append(name).append("  已用 ").append(fmtBytes(used))
                        .append(" / ").append(fmtBytes(total))
                        .append("  剩余 ").append(fmtBytes(Math.max(0, total - used)));
                if (expire > 0) {
                    sb.append("  到期 ").append(new java.text.SimpleDateFormat(
                            "yyyy-MM-dd", Locale.US).format(new java.util.Date(expire * 1000)));
                }
            } else {
                sb.append(name).append("  无流量信息");
            }
        }
        return sb.length() == 0 ? "未找到 BE/QT 订阅" : sb.toString();
    }

    void refreshLatency() {
        io.execute(() -> {
            long t0 = System.currentTimeMillis();
            String r = http("GET", "https://www.gstatic.com/generate_204", null, true);
            long ms = System.currentTimeMillis() - t0;
            final String s = (r != null && ms < 8000) ? ms + " ms（经代理）" : "超时";
            ui.post(() -> { if (latencyText != null) latencyText.setText(s); });
        });
    }

    // ---------- 面板 ----------
    View panelPage() {
        WebView wv = new WebView(this);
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
        LinearLayout box = cardBox();
        String[][] items = {
                {"订阅管理", "BE / QT 订阅链接与更新"},
                {"应用管理", "按应用放行（exclude-package）"},
                {"更新核心", "liuran001 mihomo eBPF 内核"},
                {"更新 WebUI", "重新下载 dashboard 面板"},
                {"日志查看", "内核日志"},
                {"网络测试", "连通性与延迟"},
                {"CNIP 设置", "国内 IP 绕过（bypass cnip）"},
                {"绕过规则", "当前直连规则概览"},
                {"共享网络", "热点流量捕获（shared）"},
                {"从文件安装核心", "导入 mihomo 核心文件"},
        };
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            box.addView(rowItem(items[i][0], items[i][1], v -> openTool(idx)));
            if (i < items.length - 1) box.addView(dividerLine());
        }
        inner.addView(box);
        return scrollPage(inner);
    }

    void openTool(int idx) {
        switch (idx) {
            case 0: showSubscriptionPage(); break;
            case 1: showAppManagePage(); break;
            case 2: confirmUpdateCore(); break;
            case 3: confirmUpdateWebUi(); break;
            case 4: showLogPage(); break;
            case 5: showNetTestPage(); break;
            case 6: showCnipPage(); break;
            case 7: showBypassPage(); break;
            case 8: showSharedPage(); break;
            case 9: pickCoreFile(); break;
        }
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
        hint.setPadding(dp(20), dp(8), dp(20), dp(8));
        inner.addView(hint);
        EditText search = new EditText(this);
        search.setHint("搜索应用 / 包名");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(dp(16), dp(4), dp(16), dp(4));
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
                            + "gzip -dc core.gz > " + MODULE_DIR + "/Proxy/Clash.Core.new && "
                            + "chmod 755 " + MODULE_DIR + "/Proxy/Clash.Core.new && "
                            + "mv " + MODULE_DIR + "/Proxy/Clash.Core.new " + MODULE_DIR + "/Proxy/Clash.Core && echo OK");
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
        row.setPadding(dp(16), 0, dp(16), 0);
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
        row.setPadding(dp(16), 0, dp(16), 0);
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
        row.addView(sw);
        box.addView(row);
        EditText iface = new EditText(this);
        iface.setHint("热点接口，如 wlan2");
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
                    String out = sh("cp " + tmp.getAbsolutePath() + " " + MODULE_DIR + "/Proxy/Clash.Core.new && "
                            + "chmod 755 " + MODULE_DIR + "/Proxy/Clash.Core.new && "
                            + "mv " + MODULE_DIR + "/Proxy/Clash.Core.new " + MODULE_DIR + "/Proxy/Clash.Core && echo OK");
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
        LinearLayout box = cardBox();
        box.addView(rowItem("基础代理配置", "核心选择 · 运行模式", v -> showBasicProxyPage()));
        box.addView(dividerLine());
        box.addView(rowItem("主题设置", "跟随系统 / 浅色 / 深色", v -> showThemePage()));
        box.addView(dividerLine());
        LinearLayout nrow = new LinearLayout(this);
        nrow.setGravity(Gravity.CENTER_VERTICAL);
        nrow.setPadding(dp(4), dp(12), dp(4), dp(12));
        LinearLayout ntext = new LinearLayout(this);
        ntext.setOrientation(LinearLayout.VERTICAL);
        ntext.addView(tv("通知", 16, textMain, false));
        ntext.addView(tv("运行时显示常驻通知", 13, textSub, false));
        nrow.addView(ntext, new LinearLayout.LayoutParams(0, -2, 1));
        Switch nsw = new Switch(this);
        nsw.setChecked(prefs.getBoolean("notify", true));
        nsw.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean("notify", checked).apply();
            updateNotification();
        });
        nrow.addView(nsw);
        box.addView(nrow);
        box.addView(dividerLine());
        box.addView(rowItem("备份与恢复", "备份或恢复模块配置", v -> showBackupPage()));
        box.addView(dividerLine());
        box.addView(rowItem("关于", "sxppya · Clash MIX eBPF 模块", v -> showAboutPage()));
        inner.addView(box);
        return scrollPage(inner);
    }

    void showBasicProxyPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        box.addView(tv("核心选择", 16, textMain, true));
        RadioGroup coreGroup = new RadioGroup(this);
        RadioButton mihomo = new RadioButton(this);
        mihomo.setText("mihomo（liuran001 eBPF 内核）");
        mihomo.setTextColor(textMain);
        mihomo.setChecked(true);
        coreGroup.addView(mihomo);
        box.addView(coreGroup);
        box.addView(tv("仅支持 mihomo 内核。", 13, textSub, false));
        inner.addView(box);

        LinearLayout modeBox = cardBox();
        modeBox.addView(tv("运行模式", 16, textMain, true));
        RadioGroup modeGroup = new RadioGroup(this);
        RadioButton ebpf = new RadioButton(this);
        ebpf.setText("eBPF");
        ebpf.setTextColor(textMain);
        RadioButton tun = new RadioButton(this);
        tun.setText("TUN");
        tun.setTextColor(textMain);
        modeGroup.addView(ebpf);
        modeGroup.addView(tun);
        modeBox.addView(modeGroup);
        modeBox.addView(tv("切换后自动重启核心。eBPF 与 TUN 不能同时捕获。", 13, textSub, false));
        inner.addView(modeBox);

        LinearLayout cfgBox = cardBox();
        cfgBox.addView(tv("当前配置", 16, textMain, true));
        cfgBox.addView(tv(CONFIG + "\n面板 " + WEBUI, 13, textSub, false));
        inner.addView(cfgBox);
        showSubPage("基础代理配置", scrollPage(inner));

        io.execute(() -> {
            String m = sh("sh " + MODE_SCRIPT + " status");
            ui.post(() -> {
                if (m.equals("tun")) tun.setChecked(true);
                else ebpf.setChecked(true);
                modeGroup.setOnCheckedChangeListener((g, id) -> {
                    String target = id == tun.getId() ? "tun" : "ebpf";
                    io.execute(() -> {
                        String out = sh("sh " + MODE_SCRIPT + " " + target);
                        if (out.equals(target)) {
                            mode = target;
                            if (running) sh("sh " + SERVICE + " stop; sh " + SERVICE + " start");
                            toast("已切换到 " + target.toUpperCase(Locale.US) + " 模式");
                        } else {
                            toast("切换失败: " + out);
                        }
                        ui.postDelayed(() -> refreshHome(true), 800);
                    });
                });
            });
        });
    }

    void showThemePage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        box.addView(tv("主题模式", 16, textMain, true));
        RadioGroup g = new RadioGroup(this);
        String[] names = {"跟随系统", "浅色", "深色"};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(names[i]);
            rb.setTextColor(textMain);
            rb.setId(i + 100);
            if (prefs.getInt("theme", 0) == i) rb.setChecked(true);
            g.addView(rb);
        }
        g.setOnCheckedChangeListener((group, id) -> {
            prefs.edit().putInt("theme", id - 100).apply();
            recreate();
        });
        box.addView(g);
        inner.addView(box);
        showSubPage("主题设置", scrollPage(inner));
    }

    void showBackupPage() {
        LinearLayout inner = subInner();
        LinearLayout box = cardBox();
        box.addView(tv("备份模块配置到 Download，或从文件恢复。恢复会覆盖当前配置（自动另存 .bak-app）。",
                14, textSub, false));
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
        box.addView(tv("sxppya", 20, textMain, true));
        TextView body = tv("版本 1.0\nClash MIX eBPF 模块控制 App\n核心: mihomo (liuran001)\n模块目录: " + MODULE_DIR
                + "\n配置: " + CONFIG, 14, textSub, false);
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
