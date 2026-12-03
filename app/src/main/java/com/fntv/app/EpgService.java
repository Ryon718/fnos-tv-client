package com.fntv.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 直播台标 + 节目单（EPG）服务。
 *
 * 数据来自 112114 的公开 EPG 接口（默认 https://epg.112114.xyz）：
 *   GET /?ch=频道名&date=yyyy-MM-dd  -> { date, channel_name, epg_data:[{start:"19:00",end:"19:32",title,desc}] }
 *   GET /logo/频道名.png             -> 台标
 *
 * 飞牛影视的直播接口只返回频道名，没有台标也没有节目单，所以这里按「频道名归一化 + 名称匹配」
 * 去外部取。取不到就静默降级成文字徽标，不影响播放。
 */
public final class EpgService {

    private static final String TAG = "Epg";
    private static final String DEFAULT_BASE = "https://epg.112114.xyz";
    private static final String PREFS = "epg_prefs";
    private static final String KEY_BASE = "base_url";

    /** 节目单内存缓存有效期：20 分钟（当天），其它日期 12 小时 */
    private static final long TTL_TODAY = 20 * 60 * 1000L;
    private static final long TTL_OTHER = 12 * 60 * 60 * 1000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** 独立客户端：不能复用 API 客户端（那个会给请求加飞牛的 Authx 签名） */
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build();

    /** 节目单请求：3 路并发，既不会打爆外部服务，也不会让 100+ 频道排队排到天荒地老 */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    /** 台标请求：独立小池，避免和节目单互相堵 */
    private static final ExecutorService LOGO_POOL = Executors.newFixedThreadPool(4);

    private static final Map<String, Day> DAY_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Long> DAY_STAMP = new ConcurrentHashMap<>();
    private static final Set<String> IN_FLIGHT = Collections.synchronizedSet(new HashSet<String>());

    /** 台标位图缓存 */
    private static final LruCache<String, Bitmap> LOGO_CACHE = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static final Set<String> LOGO_FAILED = Collections.synchronizedSet(new HashSet<String>());

    private EpgService() {
    }

    // ==================== 单条节目 ====================

    public static class Program {
        public final String start;   // "19:00"
        public final String end;     // "19:32"
        public final String title;
        public final String desc;
        public final int startMin;   // 当天第几分钟
        public final int endMin;

        Program(String start, String end, String title, String desc) {
            this.start = start;
            this.end = end;
            this.title = title == null ? "" : title;
            this.desc = desc == null ? "" : desc;
            this.startMin = toMinutes(start);
            this.endMin = toMinutes(end);
        }

        /** 跨零点时结束分钟要补一天 */
        public int endMinAbs() {
            return endMin <= startMin ? endMin + 24 * 60 : endMin;
        }

        public String range() {
            return start + " - " + end;
        }
    }

    public static class Day {
        public final String channel;
        public final String date;
        public final List<Program> programs;

        Day(String channel, String date, List<Program> programs) {
            this.channel = channel;
            this.date = date;
            this.programs = programs;
        }
    }

    public interface Callback {
        /** 必然在主线程回调；失败时 day 为 null */
        void onResult(Day day);
    }

    public interface LogoCallback {
        void onLogo(Bitmap bitmap);
    }

    // ==================== 配置 ====================

    public static String baseUrl(Context c) {
        if (c == null) return DEFAULT_BASE;
        String v = prefs(c).getString(KEY_BASE, DEFAULT_BASE);
        if (v == null || v.trim().isEmpty()) v = DEFAULT_BASE;
        v = v.trim();
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        return v;
    }

    public static void setBaseUrl(Context c, String url) {
        if (c == null) return;
        String v = url == null ? "" : url.trim();
        prefs(c).edit().putString(KEY_BASE, v.isEmpty() ? DEFAULT_BASE : v).apply();
        // 换了源，旧缓存全部作废
        DAY_CACHE.clear();
        DAY_STAMP.clear();
        LOGO_CACHE.evictAll();
        LOGO_FAILED.clear();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ==================== 频道名归一化 ====================

    private static final String[] QUALITY_PREFIX = {
            "FHD ", "FHD", "UHD ", "UHD", "HD ", "HD", "SD ", "SD", "4K ", "4K", "8K ", "8K",
            "高清 ", "超清 ", "标清 ", "蓝光 "
    };

    /**
     * fnOS / 直播源里的频道名经常带清晰度前缀和括号后缀，EPG 站点用的是干净台名。
     * 例：FHD CCTV-3 -> CCTV3；湖南卫视HD -> 湖南卫视；江苏卫视(4K) -> 江苏卫视
     */
    public static String normalize(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";

        // 去掉括号内容：(4K) （高清） [HD]
        s = s.replaceAll("[（(\\[][^)）\\]]*[)）\\]]", " ").trim();

        // 去掉清晰度前缀（可能叠加多个）
        boolean changed = true;
        while (changed) {
            changed = false;
            String up = s.toUpperCase(Locale.ROOT);
            for (String p : QUALITY_PREFIX) {
                if (up.startsWith(p.toUpperCase(Locale.ROOT))) {
                    s = s.substring(p.length()).trim();
                    changed = true;
                    break;
                }
            }
        }

        // 去掉尾部清晰度
        String up = s.toUpperCase(Locale.ROOT);
        for (String suf : new String[]{"FHD", "UHD", "HD", "4K", "8K", "高清", "超清", "标清"}) {
            if (up.endsWith(suf.toUpperCase(Locale.ROOT)) && s.length() > suf.length() + 1) {
                s = s.substring(0, s.length() - suf.length()).trim();
                break;
            }
        }

        // CCTV-1 / CCTV 1 / CCTV１ -> CCTV1
        s = s.replaceAll("(?i)CCTV[\\s\\-_]*", "CCTV");
        s = s.replace('０', '0').replace('１', '1').replace('２', '2').replace('３', '3')
                .replace('４', '4').replace('５', '5').replace('６', '6').replace('７', '7')
                .replace('８', '8').replace('９', '9');

        // 去掉多余空格
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }

    public static String logoUrl(Context c, String channel) {
        String name = normalize(channel);
        if (name.isEmpty()) return null;
        try {
            return baseUrl(c) + "/logo/" + URLEncoder.encode(name, "UTF-8").replace("+", "%20") + ".png";
        } catch (Exception e) {
            return null;
        }
    }

    // ==================== 日期 / 时间 ====================

    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static String todayLabel() {
        Calendar c = Calendar.getInstance();
        return new SimpleDateFormat("M月d日", Locale.CHINA).format(c.getTime())
                + " " + weekLabel(c.get(Calendar.DAY_OF_WEEK));
    }

    private static String weekLabel(int dow) {
        switch (dow) {
            case Calendar.MONDAY: return "周一";
            case Calendar.TUESDAY: return "周二";
            case Calendar.WEDNESDAY: return "周三";
            case Calendar.THURSDAY: return "周四";
            case Calendar.FRIDAY: return "周五";
            case Calendar.SATURDAY: return "周六";
            default: return "周日";
        }
    }

    public static int nowMinutes() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    private static int toMinutes(String hhmm) {
        if (hhmm == null) return 0;
        String s = hhmm.trim();
        int i = s.indexOf(':');
        if (i < 0) return 0;
        try {
            int h = Integer.parseInt(s.substring(0, i).trim());
            int m = Integer.parseInt(s.substring(i + 1).trim());
            if (h < 0 || h > 24 || m < 0 || m > 59) return 0;
            return h * 60 + m;
        } catch (Exception e) {
            return 0;
        }
    }

    // ==================== 节目单加载 ====================

    public static void loadToday(Context ctx, final String channel, final Callback cb) {
        loadDay(ctx, channel, today(), cb);
    }

    public static void loadDay(final Context ctx, final String channel, final String date, final Callback cb) {
        final String name = normalize(channel);
        if (name.isEmpty()) {
            post(cb, null);
            return;
        }
        final String key = name + "|" + date;

        Day cached = DAY_CACHE.get(key);
        if (cached != null && isFresh(key, date)) {
            post(cb, cached);
            return;
        }

        if (!IN_FLIGHT.add(key)) {
            // 已有同频道的请求在路上，短延迟后读缓存（简单去重，不排队）
            MAIN.postDelayed(new Runnable() {
                @Override
                public void run() {
                    Day d = DAY_CACHE.get(key);
                    if (d != null) post(cb, d);
                }
            }, 900);
            return;
        }

        POOL.execute(new Runnable() {
            @Override
            public void run() {
                Day result = null;
                try {
                    String body = fetch(ctx, name, date);
                    result = parse(name, date, body);
                    if (result != null) {
                        DAY_CACHE.put(key, result);
                        DAY_STAMP.put(key, System.currentTimeMillis());
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "EPG 获取失败 " + name + ": " + t.getMessage());
                } finally {
                    IN_FLIGHT.remove(key);
                }
                post(cb, result);
            }
        });
    }

    private static boolean isFresh(String key, String date) {
        Long ts = DAY_STAMP.get(key);
        if (ts == null) return false;
        long ttl = date.equals(today()) ? TTL_TODAY : TTL_OTHER;
        return System.currentTimeMillis() - ts < ttl;
    }

    private static void post(final Callback cb, final Day day) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onResult(day);
            }
        });
    }

    private static String fetch(Context ctx, String name, String date) throws Exception {
        String url = baseUrl(ctx) + "/?ch=" + URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                + "&date=" + date;
        Request req = new Request.Builder().url(url)
                .header("User-Agent", "fntv-android")
                .build();
        Response resp = CLIENT.newCall(req).execute();
        try {
            if (!resp.isSuccessful() || resp.body() == null) return null;
            return resp.body().string();
        } finally {
            resp.close();
        }
    }

    private static Day parse(String name, String date, String body) {
        if (body == null || body.isEmpty()) return null;
        JsonObject root;
        try {
            JsonElement el = new JsonParser().parse(body);
            if (el == null || !el.isJsonObject()) return null;
            root = el.getAsJsonObject();
        } catch (Throwable t) {
            return null;
        }
        JsonArray arr = null;
        if (root.has("epg_data") && root.get("epg_data").isJsonArray()) {
            arr = root.getAsJsonArray("epg_data");
        } else if (root.has("data") && root.get("data").isJsonArray()) {
            arr = root.getAsJsonArray("data");
        }
        if (arr == null || arr.size() == 0) return null;

        List<Program> list = new ArrayList<>();
        int lastStart = -1;
        for (JsonElement e : arr) {
            if (e == null || !e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            String st = str(o, "start");
            String en = str(o, "end");
            String title = str(o, "title");
            if (st.isEmpty() || title.isEmpty()) continue;
            int sm = toMinutes(st);
            // 数据源偶尔会把一天重复一遍（23:20 之后又回到 12:00），遇到时间回退就截断
            if (lastStart >= 0 && sm < lastStart) break;
            lastStart = sm;
            list.add(new Program(st, en, title, str(o, "desc")));
        }
        if (list.isEmpty()) return null;
        return new Day(name, date, list);
    }

    private static String str(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return "";
        try {
            return o.get(key).getAsString().trim();
        } catch (Exception e) {
            return "";
        }
    }

    /** 有缓存就直接给（用于打开节目单弹窗时先渲染） */
    public static Day cached(String channel) {
        Day d = DAY_CACHE.get(normalize(channel) + "|" + today());
        return d;
    }

    // ==================== 当前 / 下一档 ====================

    public static Program now(Day day) {
        if (day == null || day.programs.isEmpty()) return null;
        int m = nowMinutes();
        Program found = null;
        for (Program p : day.programs) {
            if (p.startMin <= m && m < p.endMinAbs()) {
                found = p;   // 取最靠后的一档，容错重叠数据
            }
        }
        return found;
    }

    public static Program next(Day day) {
        if (day == null || day.programs.isEmpty()) return null;
        int m = nowMinutes();
        for (Program p : day.programs) {
            if (p.startMin > m) return p;
        }
        return null;
    }

    public static int progressPercent(Program p) {
        if (p == null) return 0;
        int span = p.endMinAbs() - p.startMin;
        if (span <= 0) return 0;
        int done = nowMinutes() - p.startMin;
        if (done < 0) done = 0;
        return Math.min(100, done * 100 / span);
    }

    // ==================== 台标 ====================

    public static void loadLogo(final Context ctx, final String channel, final LogoCallback cb) {
        final String name = normalize(channel);
        if (name.isEmpty()) {
            postLogo(cb, null);
            return;
        }
        Bitmap hit = LOGO_CACHE.get(name);
        if (hit != null) {
            postLogo(cb, hit);
            return;
        }
        if (LOGO_FAILED.contains(name)) {
            postLogo(cb, null);
            return;
        }
        final String url = logoUrl(ctx, name);
        if (url == null) {
            postLogo(cb, null);
            return;
        }
        LOGO_POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                try {
                    Request req = new Request.Builder().url(url).build();
                    Response resp = CLIENT.newCall(req).execute();
                    try {
                        if (resp.isSuccessful() && resp.body() != null) {
                            byte[] data = readAll(resp.body().byteStream());
                            if (data != null && data.length > 64) {
                                bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
                            }
                        }
                    } finally {
                        resp.close();
                    }
                } catch (Throwable t) {
                    Log.d(TAG, "台标失败 " + name + ": " + t.getMessage());
                }
                if (bmp != null) {
                    LOGO_CACHE.put(name, bmp);
                } else {
                    LOGO_FAILED.add(name);
                }
                postLogo(cb, bmp);
            }
        });
    }

    private static void postLogo(final LogoCallback cb, final Bitmap bmp) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                cb.onLogo(bmp);
            }
        });
    }

    private static byte[] readAll(InputStream in) throws Exception {
        if (in == null) return null;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    public static void clear() {
        DAY_CACHE.clear();
        DAY_STAMP.clear();
        LOGO_CACHE.evictAll();
        LOGO_FAILED.clear();
    }
}
