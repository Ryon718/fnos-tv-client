package com.fntv.app;

import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * 设置页「配置同步」用的极简 HTTP 服务：
 * 电视显示二维码 → 手机扫码打开网页 → 填写地址类字段 → 提交回电视。
 *
 * 只监听局域网，随机 token 写在二维码里，一次性会话，提交后自动关闭。
 * 只用 ServerSocket 手写 HTTP，Android 4.4（API 19）也能跑。
 */
public class ConfigInputServer {

    private static final String TAG = "ConfigInput";
    private static final int BASE_PORT = 8979;
    private static final int PORT_TRIES = 8;
    private static final long TTL_MS = 10 * 60 * 1000L;

    public interface Callback {
        void onSubmitted(Map<String, String> values);
    }

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running;
    private String token;
    private int port;
    private long startedAt;
    private Callback callback;
    private final Map<String, String> preset = new LinkedHashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    /** 启动服务，返回实际端口；失败返回 -1 */
    public int start(Map<String, String> defaults, Callback cb) {
        this.callback = cb;
        this.startedAt = System.currentTimeMillis();
        this.token = randomToken();
        this.preset.clear();
        if (defaults != null) preset.putAll(defaults);
        for (int i = 0; i < PORT_TRIES; i++) {
            int p = BASE_PORT + i;
            try {
                ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(p));
                serverSocket = ss;
                port = p;
                running = true;
                acceptThread = new Thread(this::acceptLoop, "config-input");
                acceptThread.setDaemon(true);
                acceptThread.start();
                AppLog.d(TAG, "配置同步服务已启动，端口 " + p);
                return p;
            } catch (IOException e) {
                AppLog.d(TAG, "端口 " + p + " 被占用");
            }
        }
        return -1;
    }

    public String buildUrl() {
        String ip = RemoteInputServer.pickLanIp();
        if (ip == null || !running) return null;
        return "http://" + ip + ":" + port + "/t/" + token;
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
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = serverSocket.accept();
                Thread t = new Thread(() -> handle(s), "config-input-conn");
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
            socket.setSoTimeout(8000);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            String requestLine = reader.readLine();
            if (requestLine == null) return;
            String[] parts = requestLine.split(" ");
            String method = parts.length > 0 ? parts[0] : "GET";
            String path = parts.length > 1 ? parts[1] : "/";

            Map<String, String> headers = new HashMap<>();
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                int i = line.indexOf(':');
                if (i > 0) headers.put(line.substring(0, i).trim().toLowerCase(),
                        line.substring(i + 1).trim());
            }

            String body = "";
            if ("POST".equalsIgnoreCase(method)) {
                int len = 0;
                try {
                    len = Integer.parseInt(headers.getOrDefault("content-length", "0"));
                } catch (Throwable ignored) {
                }
                if (len > 0 && len < 16384) {
                    char[] buf = new char[len];
                    int n = 0;
                    while (n < len) {
                        int r = reader.read(buf, n, len - n);
                        if (r <= 0) break;
                        n += r;
                    }
                    body = new String(buf, 0, n);
                }
            }

            String inPath = extractToken(path);
            if (inPath == null || !inPath.equals(token)
                    || System.currentTimeMillis() - startedAt > TTL_MS) {
                respond(socket, 403, page("二维码已失效",
                        "<p>请在电视上重新打开「配置同步」，再扫一次。</p>"));
                return;
            }

            if ("POST".equalsIgnoreCase(method)) {
                Map<String, String> form = parseForm(body);
                final Map<String, String> values = new LinkedHashMap<>();
                values.put("mp_url", form.getOrDefault("mp_url", "").trim());
                values.put("host", form.getOrDefault("host", "").trim());
                values.put("danmu", form.getOrDefault("danmu", "").trim());
                main.post(() -> {
                    if (callback != null) callback.onSubmitted(values);
                });
                respond(socket, 200, page("已发送",
                        "<p>配置已发送到电视，电视上会自动保存并刷新设置。</p>"
                                + "<p class='dim'>这个页面可以直接关闭。</p>"));
                stop();
            } else {
                respond(socket, 200, page("发送到电视",
                        "<p class='dim'>只需修改要改的地址，留空的项不会覆盖电视上的原值。</p>"
                                + formHtml()));
            }
        } catch (Throwable e) {
            AppLog.e(TAG, "处理请求失败: " + e);
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private String formHtml() {
        StringBuilder sb = new StringBuilder();
        sb.append("<form method='post'>");
        field(sb, "mp_url", "MoviePilot 地址", preset.get("mp_url"),
                "http://192.168.x.x:3000");
        field(sb, "host", "fnOS 服务器地址", preset.get("host"),
                "http://192.168.x.x:5666");
        field(sb, "danmu", "弹幕服务器地址", preset.get("danmu"),
                "http://...");
        sb.append("<button type='submit'>发送到电视</button></form>");
        return sb.toString();
    }

    private static void field(StringBuilder sb, String key, String label,
                              String value, String hint) {
        sb.append("<label>").append(esc(label)).append("</label>");
        sb.append("<input name='").append(key).append("' type='text' value='")
                .append(esc(value == null ? "" : value))
                .append("' placeholder='").append(esc(hint)).append("'>");
    }

    private static String page(String title, String content) {
        return "<!doctype html><html lang='zh-CN'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>" + esc(title) + "</title><style>"
                + "body{background:#0b0f16;color:#e8edf5;font:16px/1.6 -apple-system,system-ui,sans-serif;"
                + "max-width:520px;margin:0 auto;padding:28px 20px}"
                + "h1{font-size:22px;margin-bottom:8px}.dim{color:#8a93a6;font-size:14px}"
                + "label{display:block;margin:18px 0 6px;color:#aab4c4;font-size:14px}"
                + "input{width:100%;box-sizing:border-box;padding:12px 14px;border-radius:10px;"
                + "border:1px solid #2a3444;background:#121927;color:#fff;font-size:15px}"
                + "button{margin-top:24px;width:100%;padding:14px;border:0;border-radius:10px;"
                + "background:#2e6be6;color:#fff;font-size:16px;font-weight:600}"
                + "</style></head><body><h1>" + esc(title) + "</h1>" + content + "</body></html>";
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;");
    }

    private void respond(Socket socket, int code, String html) {
        try {
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            OutputStream out = socket.getOutputStream();
            String status = code == 200 ? "200 OK" : "403 Forbidden";
            String head = "HTTP/1.1 " + status + "\r\n"
                    + "Content-Type: text/html; charset=utf-8\r\n"
                    + "Content-Length: " + bytes.length + "\r\n"
                    + "Cache-Control: no-store\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.write(bytes);
            out.flush();
        } catch (Throwable ignored) {
        }
    }

    private static String extractToken(String path) {
        int i = path.indexOf("/t/");
        if (i < 0) return null;
        String rest = path.substring(i + 3);
        int q = rest.indexOf('?');
        if (q >= 0) rest = rest.substring(0, q);
        int slash = rest.indexOf('/');
        if (slash >= 0) rest = rest.substring(0, slash);
        return rest;
    }

    private static Map<String, String> parseForm(String s) {
        Map<String, String> out = new HashMap<>();
        if (s == null || s.isEmpty()) return out;
        String[] pairs = s.split("&");
        for (String pair : pairs) {
            int i = pair.indexOf('=');
            if (i <= 0) continue;
            try {
                String k = URLDecoder.decode(pair.substring(0, i), "UTF-8");
                String v = URLDecoder.decode(pair.substring(i + 1), "UTF-8");
                out.put(k, v);
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private static String randomToken() {
        Random r = new Random();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) sb.append((char) ('a' + r.nextInt(26)));
        return sb.toString();
    }
}
