package com.fntv.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * 手机扫码输入：电视端起一个极小的 HTTP 服务，手机扫码打开网页，
 * 在手机上把「服务器地址 / 账号 / 密码」打完提交，电视端自动回填并登录。
 *
 * 只用 ServerSocket 手写 HTTP，不引入任何服务端框架，保证 API 19 也能跑。
 */
public class RemoteInputServer {

    private static final String TAG = "RemoteInput";
    public static final int BASE_PORT = 8971;
    private static final int PORT_TRIES = 8;

    public interface Callback {
        void onCredentialsSubmitted(String host, String user, String pass);
    }

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running;
    private String token;
    private int port;
    private Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long startedAt;
    private String defaultHost = "";

    /** 启动服务，返回实际监听端口；失败返回 -1 */
    public int start(Context ctx, String defaultHost, Callback cb) {
        this.callback = cb;
        this.defaultHost = defaultHost == null ? "" : defaultHost;
        this.token = randomToken();
        this.startedAt = System.currentTimeMillis();
        for (int i = 0; i < PORT_TRIES; i++) {
            int p = BASE_PORT + i;
            try {
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(p));
                serverSocket = ss;
                port = p;
                running = true;
                acceptThread = new Thread(this::acceptLoop, "remote-input");
                acceptThread.setDaemon(true);
                acceptThread.start();
                AppLog.d(TAG, "手机输入服务已启动，端口 " + p);
                return p;
            } catch (IOException e) {
                AppLog.d(TAG, "端口 " + p + " 被占用，换一个");
            }
        }
        return -1;
    }

    public int getPort() {
        return port;
    }

    public boolean isRunning() {
        return running;
    }

    /** 二维码里放的地址（尽量短，扫起来更快） */
    public String buildUrl() {
        String ip = pickLanIp();
        if (ip == null) return null;
        return "http://" + ip + ":" + port + "/t/" + token;
    }

    public static String pickLanIp() {
        java.util.List<String> ips = LanScanner.localIpv4Addresses();
        if (ips.isEmpty()) return null;
        // 优先 192.168 / 10 段，避免扫到 docker / 虚拟网卡
        for (String ip : ips) if (ip.startsWith("192.168.")) return ip;
        for (String ip : ips) if (ip.startsWith("10.")) return ip;
        return ips.get(0);
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {
        }
        serverSocket = null;
        if (acceptThread != null) acceptThread.interrupt();
        acceptThread = null;
        AppLog.d(TAG, "手机输入服务已停止");
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket socket = serverSocket.accept();
                Thread t = new Thread(() -> handle(socket), "remote-input-conn");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (running) AppLog.e(TAG, "accept 失败: " + e);
                return;
            }
        }
    }

    private void handle(Socket socket) {
        try {
            socket.setSoTimeout(6000);
            InputStream in = socket.getInputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));

            String requestLine = reader.readLine();
            if (requestLine == null) {
                close(socket);
                return;
            }
            String[] parts = requestLine.split(" ");
            String method = parts.length > 0 ? parts[0] : "GET";
            String path = parts.length > 1 ? parts[1] : "/";

            Map<String, String> headers = new HashMap<>();
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                int idx = line.indexOf(':');
                if (idx > 0) headers.put(line.substring(0, idx).trim().toLowerCase(),
                        line.substring(idx + 1).trim());
            }

            String body = "";
            if ("POST".equalsIgnoreCase(method)) {
                int len = 0;
                try {
                    len = Integer.parseInt(headers.getOrDefault("content-length", "0"));
                } catch (Throwable ignored) {
                }
                if (len > 0 && len < 8192) {
                    char[] buf = new char[len];
                    int read = 0;
                    while (read < len) {
                        int r = reader.read(buf, read, len - read);
                        if (r <= 0) break;
                        read += r;
                    }
                    body = new String(buf, 0, read);
                }
            }

            String tokenInPath = extractToken(path);
            if (tokenInPath == null || !tokenInPath.equals(token) || expired()) {
                respond(socket, 403, pageError("二维码已失效", "请在电视上重新打开「手机扫码输入」，再扫一次。"));
                return;
            }

            if ("POST".equalsIgnoreCase(method)) {
                Map<String, String> form = parseForm(body);
                String host = trim(form.get("host"));
                String user = trim(form.get("user"));
                String pass = form.get("pass") == null ? "" : form.get("pass");
                if (host.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                    respond(socket, 200, pageForm("请把三项都填完", host, user, true));
                    return;
                }
                if (!host.startsWith("http://") && !host.startsWith("https://")) host = "http://" + host;
                final String fh = host, fu = user, fp = pass;
                main.post(() -> {
                    if (callback != null) callback.onCredentialsSubmitted(fh, fu, fp);
                });
                AppLog.d(TAG, "手机提交了账号信息: " + host + " / " + user);
                respond(socket, 200, pageDone(host, user));
            } else {
                String hostFromQuery = queryParam(path, "host");
                respond(socket, 200, pageForm(null,
                        hostFromQuery != null ? hostFromQuery : defaultHost, "", true));
            }
        } catch (Throwable e) {
            AppLog.e(TAG, "处理请求失败: " + e);
        } finally {
            close(socket);
        }
    }

    private boolean expired() {
        return System.currentTimeMillis() - startedAt > 30 * 60 * 1000L;
    }

    private static String extractToken(String path) {
        int idx = path.indexOf("/t/");
        if (idx < 0) return null;
        String rest = path.substring(idx + 3);
        int q = rest.indexOf('?');
        if (q >= 0) rest = rest.substring(0, q);
        int slash = rest.indexOf('/');
        if (slash >= 0) rest = rest.substring(0, slash);
        return rest;
    }

    private static String queryParam(String path, String key) {
        int q = path.indexOf('?');
        if (q < 0) return null;
        return parseForm(path.substring(q + 1)).get(key);
    }

    private static Map<String, String> parseForm(String s) {
        Map<String, String> out = new HashMap<>();
        if (s == null || s.isEmpty()) return out;
        for (String pair : s.split("&")) {
            int idx = pair.indexOf('=');
            if (idx <= 0) continue;
            try {
                String k = URLDecoder.decode(pair.substring(0, idx), "UTF-8");
                String v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8");
                out.put(k, v);
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String randomToken() {
        String chars = "abcdefghjkmnpqrstuvwxyz23456789";
        Random r = new Random();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(chars.charAt(r.nextInt(chars.length())));
        return sb.toString();
    }

    private void respond(Socket socket, int code, String html) {
        try {
            byte[] bytes = html.getBytes("UTF-8");
            OutputStream os = socket.getOutputStream();
            String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Forbidden") + "\r\n"
                    + "Content-Type: text/html; charset=utf-8\r\n"
                    + "Content-Length: " + bytes.length + "\r\n"
                    + "Cache-Control: no-store\r\n"
                    + "Connection: close\r\n\r\n";
            os.write(head.getBytes("UTF-8"));
            os.write(bytes);
            os.flush();
        } catch (IOException ignored) {
        }
    }

    private void close(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }

    // ===================== 手机端页面 =====================

    private static final String CSS = ""
            + "*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}"
            + "body{margin:0;min-height:100vh;background:radial-gradient(120% 80% at 50% 0%,#1b2740 0%,#0b0e14 60%,#07090c 100%);"
            + "font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei',sans-serif;color:#e9eef8;"
            + "display:flex;align-items:center;justify-content:center;padding:20px}"
            + ".card{width:100%;max-width:420px;background:rgba(255,255,255,.045);border:1px solid rgba(255,255,255,.09);"
            + "border-radius:20px;padding:26px 22px 22px;box-shadow:0 20px 60px rgba(0,0,0,.55);backdrop-filter:blur(8px)}"
            + ".logo{font-size:13px;letter-spacing:3px;color:#7f8ea8;text-transform:uppercase;margin-bottom:6px}"
            + "h1{font-size:21px;margin:0 0 6px;font-weight:650}"
            + ".sub{font-size:13px;color:#8b97ab;line-height:1.6;margin-bottom:20px}"
            + "label{display:block;font-size:12px;color:#93a0b4;margin:14px 0 7px}"
            + "input{width:100%;height:50px;border-radius:13px;border:1px solid rgba(255,255,255,.12);"
            + "background:rgba(255,255,255,.06);color:#fff;font-size:16px;padding:0 15px;outline:none;transition:.15s}"
            + "input:focus{border-color:#4b8cff;background:rgba(75,140,255,.12);box-shadow:0 0 0 3px rgba(75,140,255,.16)}"
            + "button{width:100%;height:52px;margin-top:24px;border:0;border-radius:14px;font-size:16px;font-weight:600;"
            + "color:#fff;background:linear-gradient(135deg,#4b8cff,#2f6ff0);box-shadow:0 10px 24px rgba(47,111,240,.35)}"
            + "button:active{transform:scale(.985)}"
            + ".tip{margin-top:16px;font-size:12px;color:#6f7c92;line-height:1.7}"
            + ".ok{width:64px;height:64px;border-radius:50%;margin:8px auto 18px;display:flex;align-items:center;"
            + "justify-content:center;font-size:32px;background:rgba(64,200,140,.15);color:#3fd08a;border:1px solid rgba(64,200,140,.35)}"
            + ".kv{font-size:13px;color:#9aa7bb;background:rgba(255,255,255,.05);border-radius:12px;padding:12px 14px;margin-top:14px;line-height:1.9}"
            + ".kv b{color:#dbe5f5;font-weight:600}"
            + ".err{color:#ff8f8f;font-size:13px;margin-top:14px}";

    private static String shell(String title, String inner) {
        return "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1\">"
                + "<title>" + title + "</title><style>" + CSS + "</style></head><body>"
                + "<div class=\"card\">" + inner + "</div></body></html>";
    }

    private static String pageForm(String error, String host, String user, boolean showTip) {
        String inner = "<div class=\"logo\">" + com.fntv.app.AppConfig.APP_NAME + "</div>"
                + "<h1>手机输入登录信息</h1>"
                + "<div class=\"sub\">填完点下面的按钮，电视端会自动填好并登录。</div>"
                + "<form method=\"post\" action=\"\">"
                + "<label>服务器地址</label>"
                + "<input name=\"host\" value=\"" + esc(host) + "\" placeholder=\"192.168.1.10:5666\" autocapitalize=\"off\" autocorrect=\"off\">"
                + "<label>用户名</label>"
                + "<input name=\"user\" value=\"" + esc(user) + "\" placeholder=\"飞牛影视账号\" autocapitalize=\"off\">"
                + "<label>密码</label>"
                + "<input name=\"pass\" type=\"password\" placeholder=\"飞牛影视密码\">"
                + (error != null ? "<div class=\"err\">" + esc(error) + "</div>" : "")
                + "<button type=\"submit\">发送到电视</button></form>"
                + (showTip ? "<div class=\"tip\">服务器地址形如 192.168.1.10:5666，端口默认 5666；<br>如果电视和手机不在同一网络，把 NAS 地址填完整即可。</div>" : "");
        return shell("FN TV 登录", inner);
    }

    private static String pageDone(String host, String user) {
        String inner = "<div class=\"ok\">✓</div>"
                + "<h1 style=\"text-align:center\">已发送到电视</h1>"
                + "<div class=\"sub\" style=\"text-align:center\">电视端正在自动登录，可以放下手机了。</div>"
                + "<div class=\"kv\">服务器：<b>" + esc(host) + "</b><br>账号：<b>" + esc(user) + "</b></div>"
                + "<div class=\"tip\" style=\"text-align:center\">如果电视上提示登录失败，多半是账号或密码不对，<br>在电视上重新打开扫码页面再试一次即可。</div>";
        return shell("已发送", inner);
    }

    private static String pageError(String title, String msg) {
        String inner = "<div class=\"ok\" style=\"background:rgba(255,120,120,.12);color:#ff8f8f;border-color:rgba(255,120,120,.3)\">!</div>"
                + "<h1 style=\"text-align:center\">" + esc(title) + "</h1>"
                + "<div class=\"sub\" style=\"text-align:center\">" + esc(msg) + "</div>";
        return shell(title, inner);
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
