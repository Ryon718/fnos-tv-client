package com.fntv.app;

import android.content.Context;
import android.util.Log;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 局域网扫描：找出同一网段里正在运行的飞牛（fnOS）影视服务。
 *
 * 思路（NAS 没有标准的 mDNS/UDP 广播可依赖，所以走端口探测 + 接口校验）：
 * 1. 枚举本机所有网卡的 IPv4 地址，推导出 /24 网段；
 * 2. 并发对 1..254 做 TCP connect 探测（超时很短，几十毫秒级）；
 * 3. 端口通的主机再请求 /v/api/v1/sys/version 校验是不是飞牛影视；
 * 4. 顺手从首页 HTML 的 <title> 里抠出设备名，列表里就能直接显示。
 */
public class LanScanner {

    private static final String TAG = "LanScanner";
    public static final int DEFAULT_PORT = 5666;
    private static final int CONNECT_TIMEOUT_MS = 350;
    private static final int HTTP_TIMEOUT_MS = 2200;

    public static class Device {
        public String ip;
        public int port;
        public String name;
        public String version;
        public long rttMs;

        public String getBaseUrl() {
            return "http://" + ip + ":" + port;
        }

        /** 列表主标题：设备名拿不到就退回 IP */
        public String getDisplayName() {
            return (name == null || name.trim().isEmpty()) ? ip : name.trim();
        }

        public String getDisplaySub() {
            StringBuilder sb = new StringBuilder(ip).append(":").append(port);
            if (version != null && !version.isEmpty()) sb.append(" · v").append(version);
            return sb.toString();
        }
    }

    public interface Listener {
        void onScanStarted(int totalHosts);

        void onDeviceFound(Device device);

        void onProgress(int done, int total);

        void onScanFinished(List<Device> devices);
    }

    private volatile ExecutorService pool;
    private volatile boolean cancelled = false;
    private okhttp3.OkHttpClient client;

    public void cancel() {
        cancelled = true;
        if (pool != null) pool.shutdownNow();
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void scan(Context ctx, final int port, final Listener listener) {
        listener.onScanStarted(0);
        Thread t = new Thread(() -> {
            try {
                List<String> localIps = localIpv4Addresses();
                if (localIps.isEmpty()) {
                    AppLog.e(TAG, "没有找到可用的局域网 IPv4 地址");
                    post(() -> listener.onScanFinished(new ArrayList<>()));
                    return;
                }
                AppLog.d(TAG, "本机地址: " + localIps + " 扫描端口 " + port);

                // 同一个 /24 网段只扫一次
                final List<String> prefixes = new ArrayList<>();
                for (String ip : localIps) {
                    String prefix = ip.substring(0, ip.lastIndexOf('.') + 1);
                    if (!prefixes.contains(prefix)) prefixes.add(prefix);
                }

                final Map<String, Device> found = Collections.synchronizedMap(new LinkedHashMap<>());
                pool = Executors.newFixedThreadPool(48);
                final int perPrefix = 254;
                final int total = prefixes.size() * perPrefix;
                final AtomicInteger done = new AtomicInteger();
                post(() -> listener.onScanStarted(total));

                client = buildClient();

                for (String prefix : prefixes) {
                    for (int i = 1; i <= 254; i++) {
                        if (cancelled) break;
                        final String ip = prefix + i;
                        try {
                            pool.execute(() -> {
                                try {
                                    probeHost(ip, port, found, listener);
                                } finally {
                                    int d = done.incrementAndGet();
                                    if (d % 16 == 0 || d == total) {
                                        final int fd = d;
                                        post(() -> listener.onProgress(fd, total));
                                    }
                                }
                            });
                        } catch (java.util.concurrent.RejectedExecutionException ignored) {
                            // 用户取消了扫描，正常退出
                            return;
                        }
                    }
                }

                pool.shutdown();
                // 最多等 12 秒把探测收干净（正常 3~5 秒扫完）
                pool.awaitTermination(12, TimeUnit.SECONDS);

                List<Device> result = new ArrayList<>(found.values());
                Collections.sort(result, (a, b) -> Long.compare(a.rttMs, b.rttMs));
                AppLog.d(TAG, "扫描结束，发现 " + result.size() + " 台设备");
                post(() -> listener.onScanFinished(result));
            } catch (Throwable e) {
                AppLog.e(TAG, "扫描异常: " + e, e);
                post(() -> listener.onScanFinished(new ArrayList<>()));
            }
        }, "lan-scan");
        t.setDaemon(true);
        t.start();
    }

    private void post(Runnable r) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }

    /** 探测单台主机：先 TCP，再 HTTP 校验 */
    private boolean probeHost(String ip, int port, Map<String, Device> found, Listener listener) {
        long t0 = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), CONNECT_TIMEOUT_MS);
            long rtt = System.currentTimeMillis() - t0;

            String version = fetchVersion(ip, port);
            if (version == null) return false;   // 端口开着但不是飞牛影视

            Device d = new Device();
            d.ip = ip;
            d.port = port;
            d.version = version;
            d.rttMs = rtt;
            d.name = fetchDeviceName(ip, port);

            String key = ip + ":" + port;
            if (found.containsKey(key)) return false;
            found.put(key, d);
            AppLog.d(TAG, "发现设备 " + d.getDisplayName() + " " + d.getDisplaySub() + " " + rtt + "ms");
            post(() -> listener.onDeviceFound(d));
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    /** GET /v/api/v1/sys/version：返回本项目的 JSON（带 code 字段）即为飞牛影视服务端 */
    private String fetchVersion(String ip, int port) {
        String path = "/v/api/v1/sys/version";
        String url = "http://" + ip + ":" + port + path;
        try (okhttp3.Response resp = client.newCall(signedGet(url, path)).execute()) {
            if (!resp.isSuccessful()) return null;
            String body = resp.body() != null ? resp.body().string() : "";
            JsonObject json = safeParse(body);
            if (json == null || !json.has("code")) return null;
            String v = "";
            if (json.has("data") && json.get("data").isJsonObject()) {
                JsonObject data = json.getAsJsonObject("data");
                for (String k : new String[]{"version", "sys_version", "system_version", "ver"}) {
                    if (data.has(k) && !data.get(k).isJsonNull()) {
                        v = data.get(k).getAsString();
                        break;
                    }
                }
            }
            return v;
        } catch (Throwable e) {
            return null;
        }
    }

    /** 与 App 内其它请求一致，带上飞牛的 Authx 签名头，避免被服务端直接拒绝 */
    private okhttp3.Request signedGet(String url, String path) {
        return new okhttp3.Request.Builder()
                .url(url)
                .header("Authx", com.fntv.app.api.FnAuthUtils.genAuthx(path, null))
                .header("Cookie", "mode=relay")
                .header("x-trim-client", "web")
                .header("x-trim-client-version", "608")
                .build();
    }

    /** 从首页 HTML 的 title 里取设备名（fnOS 面板标题一般就是设备名或 fnOS） */
    private String fetchDeviceName(String ip, int port) {
        String path = "/";
        try (okhttp3.Response resp = client.newCall(new okhttp3.Request.Builder()
                .url("http://" + ip + ":" + port + path)
                .header("Accept", "text/html")
                .build()).execute()) {
            if (resp.body() == null) return null;
            String html = resp.body().string();
            if (html.length() > 200000) html = html.substring(0, 200000);
            Matcher m = Pattern.compile("<title[^>]*>(.*?)</title>",
                    Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
            if (m.find()) {
                String title = m.group(1).trim().replaceAll("\\s+", " ");
                if (title.length() > 40) title = title.substring(0, 40);
                if (!title.isEmpty()) return title;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private JsonObject safeParse(String s) {
        try {
            com.google.gson.JsonElement e = new JsonParser().parse(s);
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private okhttp3.OkHttpClient buildClient() {
        okhttp3.OkHttpClient.Builder b = new okhttp3.OkHttpClient.Builder()
                .connectTimeout(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(false);
        try {
            javax.net.ssl.X509TrustManager trustAll = new javax.net.ssl.X509TrustManager() {
                @Override public void checkClientTrusted(java.security.cert.X509Certificate[] c, String a) {}
                @Override public void checkServerTrusted(java.security.cert.X509Certificate[] c, String a) {}
                @Override public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                    return new java.security.cert.X509Certificate[0];
                }
            };
            javax.net.ssl.SSLContext sc = javax.net.ssl.SSLContext.getInstance("TLS");
            sc.init(null, new javax.net.ssl.TrustManager[]{trustAll}, new java.security.SecureRandom());
            b.sslSocketFactory(sc.getSocketFactory(), trustAll);
            b.hostnameVerifier((h, s) -> true);
        } catch (Throwable ignored) {
        }
        return b.build();
    }

    /** 枚举本机所有网卡的 IPv4 私有地址（有线电视盒子也能覆盖到） */
    public static List<String> localIpv4Addresses() {
        List<String> out = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase();
                if (name.startsWith("rmnet") || name.startsWith("tun") || name.startsWith("ppp")) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress()) continue;
                    String ip = a.getHostAddress();
                    if (ip == null || !ip.contains(".")) continue;
                    // 只保留常见私网段
                    if (ip.startsWith("192.168.") || ip.startsWith("10.") || is172Private(ip)) {
                        if (!out.contains(ip)) out.add(ip);
                    }
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "枚举网卡失败: " + e);
        }
        return out;
    }

    private static boolean is172Private(String ip) {
        if (!ip.startsWith("172.")) return false;
        try {
            int second = Integer.parseInt(ip.split("\\.")[1]);
            return second >= 16 && second <= 31;
        } catch (Throwable t) {
            return false;
        }
    }
}
